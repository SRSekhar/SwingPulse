package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.data.local.AppDatabase
import com.example.data.local.FnoStrategy
import com.example.data.local.OrderPlacementGate
import com.example.data.local.PreferencesRepository
import com.example.data.model.MarketUniverse
import com.example.data.model.SignalOutcome
import com.example.data.model.SignalReasonCode
import com.example.data.model.TrackedSignalEntity
import com.example.data.model.TrackedSignalSource
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val GRADER_TAG = "LiveSignalGrader"
private const val MAX_BAR_GAP_DAYS = 8L // >8 calendar days between consecutive daily bars signals missing/stale feed
private const val MILLIS_PER_DAY = OrderPlacementGate.MILLIS_PER_DAY

data class DatedCandle(
    val timestampMillis: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
)

data class GradingReport(
    val pendingChecked: Int,
    val newlyGraded: Int,
    val targetHits: Int,
    val stopHits: Int,
    val trailExits: Int,
    val timeExits: Int,
    val dataGaps: Int,
    val stillPending: Int,
    val fetchErrorNote: String? = null
)

/**
 * Logs every generated/parsed signal into the append-only `tracked_signals` ledger
 * and automatically grades open PENDING signals against real timestamped daily OHLCV
 * bars from Yahoo Finance (`query1.finance.yahoo.com/v8/finance/chart`).
 *
 * Honesty rules:
 * - Zero silent drops: PENDING signals remain PENDING until an exit condition or max hold elapses.
 * - Zero silent gap-skipping: missing/stale history or option premiums lacking historical feeds
 *   are explicitly recorded as `DATA_GAP` rather than guessed from spot prices.
 * - Stop-loss is checked before target on the same bar (conservative, matches HistoricalBacktestEngine).
 */
object LiveSignalGrader {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val moshi: Moshi by lazy {
        Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    }

    private val dateFmt: SimpleDateFormat
        get() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

    /** Maps a generated stock setup to the canonical HistoricalBacktestEngine strategy label. */
    fun inferStockStrategy(patterns: List<String>, archetype: String): String {
        val joined = (patterns + archetype).joinToString(" | ").lowercase(Locale.US)
        return when {
            joined.contains("vcp") -> "VCP Breakout"
            joined.contains("darvas") -> "Darvas Box"
            joined.contains("pocket pivot") -> "Pocket Pivot"
            joined.contains("50 ema") || joined.contains("pullback") -> "50 EMA Pullback"
            joined.contains("golden cross") -> "Golden Cross"
            joined.contains("stage 2") || joined.contains("rs") || joined.contains("momentum") -> "Stage 2 + RS ≥ 85"
            else -> "Stage 2 + RS ≥ 85"
        }
    }

    fun maxHoldDaysForStrategy(strategy: String): Int = when {
        strategy == "Pocket Pivot" || strategy == "50 EMA Pullback" -> 30
        strategy == "Golden Cross" -> 90
        strategy.startsWith("F&O") && strategy.contains("Spread") -> 10
        strategy.startsWith("F&O") -> 15
        else -> 45
    }

    fun usesEma50Trail(strategy: String): Boolean =
        strategy == "Golden Cross" || strategy == "Stage 2 + RS ≥ 85"

    fun yahooSymbolFor(underlying: String, market: MarketUniverse): String {
        val clean = underlying.trim().uppercase(Locale.US)
        return when {
            clean == "NIFTY" || clean == "NIFTY50" || clean == "NIFTY 50" -> "^NSEI"
            clean == "BANKNIFTY" || clean == "BANK NIFTY" -> "^NSEBANK"
            clean == "FINNIFTY" -> "^CNXFIN"
            clean == "MIDCPNIFTY" -> "^NSEMDCP50"
            clean == "SPX" -> "^GSPC"
            clean == "NDX" -> "^NDX"
            clean.startsWith("^") -> clean
            market == MarketUniverse.NSE && !clean.endsWith(".NS") && !clean.endsWith(".BO") -> "$clean.NS"
            else -> clean
        }
    }

    suspend fun recordStockSignal(
        context: Context,
        candidate: GeneratedSignalCandidate,
        market: MarketUniverse,
        generatedAtMillis: Long,
        telegramSignalId: Long? = null
    ) = withContext(Dispatchers.IO) {
        val strategy = inferStockStrategy(candidate.stock.patterns, candidate.archetype)
        val indicators = buildString {
            append("Archetype=${candidate.archetype}; ")
            append("Patterns=${candidate.stock.patterns.joinToString(",")}; ")
            append("TradeScore=${candidate.tradeScore}; InvestScore=${candidate.investScore}; ")
            append("RS=${candidate.stock.rsRating}; Stage=${candidate.stock.stage.code}; ")
            append("EMA20=${"%.2f".format(candidate.stock.ema20)}; ")
            append("EMA50=${"%.2f".format(candidate.stock.ema50)}; ")
            append("EMA200=${"%.2f".format(candidate.stock.ema200)}; ")
            append("RSI14=${"%.1f".format(candidate.stock.rsi14)}; ")
            append("MFI14=${"%.1f".format(candidate.stock.mfi14)}; ")
            append("VolRatio=${"%.2f".format(candidate.stock.volumeRatio)}; ")
            append("NetRR=${"%.2f".format(candidate.netRiskReward)}; ")
            append(candidate.alignment)
        }
        val entity = TrackedSignalEntity(
            signalKey = "STOCK:${candidate.stock.symbol}:$generatedAtMillis",
            sourceType = TrackedSignalSource.STOCK_GEN.name,
            sourceLabel = candidate.sourceLabel,
            market = market.name,
            symbol = candidate.stock.symbol,
            underlyingSymbol = candidate.stock.symbol,
            isOptionContract = false,
            strategy = strategy,
            direction = "LONG",
            entryPrice = candidate.entryPrice,
            stopLoss = candidate.stopLoss,
            target1 = candidate.target1,
            target2 = candidate.target2,
            verdict = candidate.verdict.name,
            auditScore = candidate.tradeScore,
            generatedAtMillis = generatedAtMillis,
            indicatorSnapshot = indicators,
            maxHoldDays = maxHoldDaysForStrategy(strategy),
            useEma50Trail = usesEma50Trail(strategy),
            telegramSignalId = telegramSignalId
        )
        insertAndStampStart(context, entity)
    }

    suspend fun recordFnoSignal(
        context: Context,
        candidate: GeneratedFnoCandidate,
        market: MarketUniverse,
        generatedAtMillis: Long,
        telegramSignalId: Long? = null
    ) = withContext(Dispatchers.IO) {
        val isOption = candidate.strategy != FnoStrategy.FUTURES_LONG &&
            candidate.strategy != FnoStrategy.FUTURES_SHORT
        val strategyName = "F&O • ${candidate.strategy.label}"
        val indicators = buildString {
            append("Contract=${candidate.contractSymbol}; Expiry=${candidate.expiryLabel}; ")
            append("Underlying=${candidate.underlying}; Bias=${candidate.biasLabel}; ")
            append("Lots=${candidate.lots}x${candidate.lotSize}; ")
            append("NetRR=${"%.2f".format(candidate.netRiskReward)}; ")
            append(candidate.alignment)
        }
        val maxHold = if (candidate.expiryLabel.contains("WEEKLY", ignoreCase = true)) 5 else 15
        val entity = TrackedSignalEntity(
            signalKey = "FNO:${candidate.contractSymbol}:$generatedAtMillis",
            sourceType = TrackedSignalSource.FNO_GEN.name,
            sourceLabel = candidate.sourceLabel,
            market = market.name,
            symbol = candidate.contractSymbol,
            underlyingSymbol = candidate.underlying,
            isOptionContract = isOption,
            strategy = strategyName,
            direction = candidate.direction,
            entryPrice = candidate.entryPrice,
            stopLoss = candidate.stopLoss,
            target1 = candidate.target1,
            target2 = candidate.target2,
            verdict = candidate.verdict.name,
            auditScore = candidate.score,
            generatedAtMillis = generatedAtMillis,
            indicatorSnapshot = indicators,
            maxHoldDays = maxHold,
            useEma50Trail = false,
            telegramSignalId = telegramSignalId
        )
        insertAndStampStart(context, entity)
    }

    suspend fun recordTelegramSignal(
        context: Context,
        symbol: String,
        direction: String,
        entryPrice: Double,
        stopLoss: Double,
        target1: Double,
        target2: Double,
        verdict: String,
        auditScore: Int,
        sourceChat: String,
        market: MarketUniverse,
        reasoning: String,
        generatedAtMillis: Long,
        telegramUpdateId: Long,
        telegramSignalId: Long? = null
    ) = withContext(Dispatchers.IO) {
        val cleanSym = symbol.trim().uppercase(Locale.US)
        if (cleanSym.isBlank() || cleanSym == "UNKNOWN") return@withContext
        val isOption = cleanSym.contains(" CE") || cleanSym.contains(" PE") ||
            cleanSym.contains(" CALL") || cleanSym.contains(" PUT") || cleanSym.contains(" SPD")
        val underlying = cleanSym.substringBefore(' ').trim()
        val key = if (telegramUpdateId > 0L) {
            "TG:$telegramUpdateId:$cleanSym"
        } else {
            "TG:$cleanSym:$generatedAtMillis"
        }
        val dir = if (direction.equals("SHORT", ignoreCase = true)) "SHORT" else "LONG"
        val entity = TrackedSignalEntity(
            signalKey = key,
            sourceType = TrackedSignalSource.TELEGRAM.name,
            sourceLabel = sourceChat,
            market = market.name,
            symbol = cleanSym,
            underlyingSymbol = underlying,
            isOptionContract = isOption,
            strategy = "Telegram Audited",
            direction = dir,
            entryPrice = entryPrice,
            stopLoss = stopLoss,
            target1 = target1,
            target2 = target2,
            verdict = verdict,
            auditScore = auditScore,
            generatedAtMillis = generatedAtMillis,
            indicatorSnapshot = reasoning.take(1500),
            maxHoldDays = 45,
            useEma50Trail = false,
            telegramSignalId = telegramSignalId
        )
        insertAndStampStart(context, entity)
    }

    private suspend fun insertAndStampStart(context: Context, entity: TrackedSignalEntity) {
        try {
            val db = AppDatabase.getInstance(context)
            db.trackedSignalDao().insertTrackedSignal(entity)
            PreferencesRepository(context).ensureTrackingStarted(entity.generatedAtMillis)
        } catch (e: Exception) {
            Log.w(GRADER_TAG, "Failed to log tracked signal: ${e.javaClass.simpleName}")
        }
    }

    /**
     * Pure deterministic grading logic operating on timestamped daily OHLCV candles.
     * Exposed internally for unit testing without network calls.
     */
    fun gradeSignal(
        signal: TrackedSignalEntity,
        candles: List<DatedCandle>?,
        nowMillis: Long = System.currentTimeMillis()
    ): TrackedSignalEntity {
        if (!signal.isPending) return signal

        // 1. Validate geometry
        val invalidGeometry = signal.entryPrice <= 0.0 ||
            signal.stopLoss <= 0.0 ||
            signal.target1 <= 0.0 ||
            abs(signal.entryPrice - signal.stopLoss) <= 1e-4 ||
            (signal.direction == "LONG" && (signal.stopLoss >= signal.entryPrice || signal.target1 <= signal.entryPrice)) ||
            (signal.direction == "SHORT" && (signal.stopLoss <= signal.entryPrice || signal.target1 >= signal.entryPrice))

        if (invalidGeometry) {
            return signal.copy(
                outcome = SignalOutcome.DATA_GAP.name,
                reasonCode = SignalReasonCode.DATA_GAP.name,
                gradedAtMillis = nowMillis,
                gradeNote = "Invalid entry/stop/target geometry — cannot auto-grade."
            )
        }

        // 2. Option contracts require live option-premium history (Yahoo only has underlying spot).
        if (signal.isOptionContract) {
            return signal.copy(
                outcome = SignalOutcome.DATA_GAP.name,
                reasonCode = SignalReasonCode.DATA_GAP.name,
                gradedAtMillis = nowMillis,
                gradeNote = "Option premium history unavailable via Yahoo Finance — connect Fyers API v3 for option grading."
            )
        }

        val elapsedCalDays = ((nowMillis - signal.generatedAtMillis).coerceAtLeast(0L) / MILLIS_PER_DAY).toInt()
        val sorted = candles.orEmpty().sortedBy { it.timestampMillis }

        if (sorted.isEmpty()) {
            return if (elapsedCalDays >= max(7, signal.maxHoldDays)) {
                signal.copy(
                    outcome = SignalOutcome.DATA_GAP.name,
                    reasonCode = SignalReasonCode.DATA_GAP.name,
                    gradedAtMillis = nowMillis,
                    gradeNote = "Price history unavailable from NSE MCP & Yahoo Finance after ${elapsedCalDays}d."
                )
            } else {
                signal.copy(
                    gradeNote = "Feed unavailable on last check (${elapsedCalDays}d elapsed) — keeping PENDING for retry."
                )
            }
        }

        // Only consider completed/subsequent daily bars strictly after the signal's UTC day start.
        val signalDayStart = signal.generatedAtMillis
        val firstPostIdx = sorted.indexOfFirst { it.timestampMillis >= signalDayStart }
        if (firstPostIdx < 0) {
            val latestBarDate = dateFmt.format(Date(sorted.last().timestampMillis))
            return if (elapsedCalDays >= 5) {
                signal.copy(
                    outcome = SignalOutcome.DATA_GAP.name,
                    reasonCode = SignalReasonCode.DATA_GAP.name,
                    gradedAtMillis = nowMillis,
                    gradeNote = "No candles after signal date; latest available bar is $latestBarDate."
                )
            } else {
                signal.copy(
                    gradeNote = "Awaiting first post-signal daily bar (latest bar: $latestBarDate)."
                )
            }
        }

        val closes = sorted.map { it.close }
        val ema20 = TechnicalIndicators.ema(closes, 20)
        val ema50 = TechnicalIndicators.ema(closes, 50)
        val isShort = signal.direction.equals("SHORT", ignoreCase = true)
        val initialRisk = abs(signal.entryPrice - signal.stopLoss)

        val lastBarIdx = min(sorted.lastIndex, firstPostIdx + signal.maxHoldDays - 1)

        // Check for missing/stale data gap before first post-signal bar
        val entryLagDays = (sorted[firstPostIdx].timestampMillis - signal.generatedAtMillis) / MILLIS_PER_DAY
        if (entryLagDays > MAX_BAR_GAP_DAYS) {
            return signal.copy(
                outcome = SignalOutcome.DATA_GAP.name,
                reasonCode = SignalReasonCode.DATA_GAP.name,
                gradedAtMillis = nowMillis,
                gradeNote = "Missing ${entryLagDays}d of price history after signal generation."
            )
        }

        for (idx in firstPostIdx..lastBarIdx) {
            val bar = sorted[idx]
            val daysHeld = (idx - firstPostIdx + 1)
            val barDate = dateFmt.format(Date(bar.timestampMillis))

            // Detect mid-window missing/stale trading bars honestly
            if (idx > firstPostIdx) {
                val gapDays = (bar.timestampMillis - sorted[idx - 1].timestampMillis) / MILLIS_PER_DAY
                if (gapDays > MAX_BAR_GAP_DAYS) {
                    return signal.copy(
                        outcome = SignalOutcome.DATA_GAP.name,
                        reasonCode = SignalReasonCode.DATA_GAP.name,
                        daysHeld = daysHeld,
                        gradedAtMillis = nowMillis,
                        gradeNote = "Data gap of ${gapDays}d detected before $barDate — refused to guess exit."
                    )
                }
            }

            // Conservative intrabar ordering: stop checked BEFORE target (matches HistoricalBacktestEngine)
            if (!isShort && bar.low <= signal.stopLoss) {
                val exitPx = min(bar.open, signal.stopLoss).coerceAtLeast(0.01)
                val r = (exitPx - signal.entryPrice) / initialRisk
                return signal.copy(
                    outcome = SignalOutcome.FAIL.name,
                    reasonCode = SignalReasonCode.STOP_HIT.name,
                    exitPrice = exitPx,
                    rMultiple = r,
                    daysHeld = daysHeld,
                    gradedAtMillis = nowMillis,
                    gradeNote = "Stop-loss hit on $barDate at ${"%.2f".format(exitPx)} (${"%+.2f".format(r)}R)."
                )
            }
            if (isShort && bar.high >= signal.stopLoss) {
                val exitPx = max(bar.open, signal.stopLoss)
                val r = (signal.entryPrice - exitPx) / initialRisk
                return signal.copy(
                    outcome = SignalOutcome.FAIL.name,
                    reasonCode = SignalReasonCode.STOP_HIT.name,
                    exitPrice = exitPx,
                    rMultiple = r,
                    daysHeld = daysHeld,
                    gradedAtMillis = nowMillis,
                    gradeNote = "Stop-loss hit on $barDate at ${"%.2f".format(exitPx)} (${"%+.2f".format(r)}R)."
                )
            }

            if (!isShort && bar.high >= signal.target1) {
                val exitPx = max(bar.open, signal.target1)
                val r = (exitPx - signal.entryPrice) / initialRisk
                return signal.copy(
                    outcome = SignalOutcome.PASS.name,
                    reasonCode = SignalReasonCode.TARGET_HIT.name,
                    exitPrice = exitPx,
                    rMultiple = r,
                    daysHeld = daysHeld,
                    gradedAtMillis = nowMillis,
                    gradeNote = "Target hit on $barDate at ${"%.2f".format(exitPx)} (${"%+.2f".format(r)}R)."
                )
            }
            if (isShort && bar.low <= signal.target1) {
                val exitPx = min(bar.open, signal.target1).coerceAtLeast(0.01)
                val r = (signal.entryPrice - exitPx) / initialRisk
                return signal.copy(
                    outcome = SignalOutcome.PASS.name,
                    reasonCode = SignalReasonCode.TARGET_HIT.name,
                    exitPrice = exitPx,
                    rMultiple = r,
                    daysHeld = daysHeld,
                    gradedAtMillis = nowMillis,
                    gradeNote = "Target hit on $barDate at ${"%.2f".format(exitPx)} (${"%+.2f".format(r)}R)."
                )
            }

            // Moving-average trailing exit (matches HistoricalBacktestEngine: evaluated after 3rd bar)
            if (idx > firstPostIdx + 2 && sorted.size >= 25) {
                val trailMa = if (signal.useEma50Trail) ema50[idx] else ema20[idx]
                val trailBreak = if (isShort) bar.close > trailMa else bar.close < trailMa
                if (trailBreak) {
                    val exitPx = bar.close
                    val r = if (isShort) (signal.entryPrice - exitPx) / initialRisk else (exitPx - signal.entryPrice) / initialRisk
                    val reason = if (signal.useEma50Trail) SignalReasonCode.TRAIL_EXIT_EMA50 else SignalReasonCode.TRAIL_EXIT_EMA20
                    return signal.copy(
                        outcome = SignalOutcome.TRAIL_EXIT.name,
                        reasonCode = reason.name,
                        exitPrice = exitPx,
                        rMultiple = r,
                        daysHeld = daysHeld,
                        gradedAtMillis = nowMillis,
                        gradeNote = "${reason.label} on $barDate at ${"%.2f".format(exitPx)} (${"%+.2f".format(r)}R)."
                    )
                }
            }
        }

        val barsElapsed = lastBarIdx - firstPostIdx + 1
        if (barsElapsed >= signal.maxHoldDays) {
            val exitBar = sorted[lastBarIdx]
            val exitPx = exitBar.close
            val r = if (isShort) (signal.entryPrice - exitPx) / initialRisk else (exitPx - signal.entryPrice) / initialRisk
            val barDate = dateFmt.format(Date(exitBar.timestampMillis))
            return signal.copy(
                outcome = SignalOutcome.TIME_EXIT.name,
                reasonCode = SignalReasonCode.TIME_EXIT.name,
                exitPrice = exitPx,
                rMultiple = r,
                daysHeld = barsElapsed,
                gradedAtMillis = nowMillis,
                gradeNote = "Max hold (${signal.maxHoldDays} bars) reached on $barDate at ${"%.2f".format(exitPx)} (${"%+.2f".format(r)}R)."
            )
        }

        // Still open inside holding window — record daily EOD mark-to-market progress
        val latestBar = sorted.last()
        val lastDate = dateFmt.format(Date(latestBar.timestampMillis))
        val staleDays = (nowMillis - latestBar.timestampMillis) / MILLIS_PER_DAY
        return if (staleDays > MAX_BAR_GAP_DAYS) {
            signal.copy(
                outcome = SignalOutcome.DATA_GAP.name,
                reasonCode = SignalReasonCode.DATA_GAP.name,
                daysHeld = barsElapsed,
                gradedAtMillis = nowMillis,
                gradeNote = "Quote feed stale for ${staleDays}d (last bar $lastDate)."
            )
        } else {
            val latestClose = latestBar.close
            val unrealizedR = if (isShort) {
                (signal.entryPrice - latestClose) / initialRisk
            } else {
                (latestClose - signal.entryPrice) / initialRisk
            }
            signal.copy(
                daysHeld = barsElapsed,
                gradedAtMillis = nowMillis,
                gradeNote = "Open • $barsElapsed/${signal.maxHoldDays}d • EOD ${"%.2f".format(latestClose)} (${"%+.2f".format(unrealizedR)}R) • as of $lastDate"
            )
        }
    }

    /**
     * Fetches real timestamped daily OHLCV candles from Yahoo Finance for all unique
     * pending equity/futures symbols and persists updated grades to Room.
     */
    suspend fun gradePendingSignals(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        historyFetcher: suspend (String) -> List<DatedCandle>? = { yahooSym ->
            fetchDatedCandlesWithNseMcpPrimary(yahooSym)
        }
    ): GradingReport = withContext(Dispatchers.IO) {
        val db = AppDatabase.getInstance(context)
        val dao = db.trackedSignalDao()
        val pending = dao.getPendingSignals()
        if (pending.isEmpty()) {
            return@withContext GradingReport(0, 0, 0, 0, 0, 0, 0, 0)
        }

        // Ensure tracking start timestamp is anchored to the earliest tracked signal
        dao.getEarliestTrackedTimestamp()?.let {
            PreferencesRepository(context).ensureTrackingStarted(it)
        }

        val uniqueSymbols = pending
            .filterNot { it.isOptionContract }
            .map {
                val mkt = runCatching { MarketUniverse.valueOf(it.market) }.getOrDefault(MarketUniverse.NSE)
                yahooSymbolFor(it.underlyingSymbol, mkt)
            }
            .distinct()

        val candlesMap: Map<String, List<DatedCandle>?> = coroutineScope {
            uniqueSymbols.map { sym ->
                async { sym to historyFetcher(sym) }
            }.awaitAll().toMap()
        }

        var newlyGraded = 0
        var targetHits = 0
        var stopHits = 0
        var trailExits = 0
        var timeExits = 0
        var dataGaps = 0
        var stillPending = 0
        var fetchMisses = 0

        for (sig in pending) {
            val mkt = runCatching { MarketUniverse.valueOf(sig.market) }.getOrDefault(MarketUniverse.NSE)
            val ySym = yahooSymbolFor(sig.underlyingSymbol, mkt)
            val bars = if (sig.isOptionContract) null else candlesMap[ySym]
            if (!sig.isOptionContract && bars.isNullOrEmpty()) fetchMisses++

            val updated = gradeSignal(sig, bars, nowMillis)
            if (updated != sig) {
                dao.updateTrackedSignal(updated)
            }
            if (!updated.isPending) {
                newlyGraded++
                when (updated.reasonEnum) {
                    SignalReasonCode.TARGET_HIT -> targetHits++
                    SignalReasonCode.STOP_HIT -> stopHits++
                    SignalReasonCode.TRAIL_EXIT_EMA20, SignalReasonCode.TRAIL_EXIT_EMA50 -> trailExits++
                    SignalReasonCode.TIME_EXIT -> timeExits++
                    SignalReasonCode.DATA_GAP -> dataGaps++
                    SignalReasonCode.PENDING -> Unit
                }
            } else {
                stillPending++
            }
        }

        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMillis))
        val errNote = if (fetchMisses > 0) "$fetchMisses symbol(s) lacked live history" else null
        val summaryLabel = buildString {
            append("Graded $timeStr • $newlyGraded closed, $stillPending pending")
            if (dataGaps > 0) append(" ($dataGaps gap)")
            if (errNote != null) append(" • $errNote")
        }
        PreferencesRepository(context).setLastGradedSyncLabel(summaryLabel)

        GradingReport(
            pendingChecked = pending.size,
            newlyGraded = newlyGraded,
            targetHits = targetHits,
            stopHits = stopHits,
            trailExits = trailExits,
            timeExits = timeExits,
            dataGaps = dataGaps,
            stillPending = stillPending,
            fetchErrorNote = errNote
        )
    }

    private suspend fun fetchDatedCandlesWithNseMcpPrimary(yahooSymbol: String): List<DatedCandle>? {
        // NSE equities (e.g. HAL.NS): prefer official NSE MCP bhavcopy, then fall back to Yahoo.
        if (yahooSymbol.endsWith(".NS", ignoreCase = true)) {
            val nseSymbol = yahooSymbol.removeSuffix(".NS").removeSuffix(".ns")
            val mcpBars = runCatching { NseMcpClient.fetchDatedCandles(nseSymbol, lookbackDays = 365) }.getOrNull()
            if (!mcpBars.isNullOrEmpty()) return mcpBars
        }
        return fetchDatedCandles(yahooSymbol)
    }

    private fun fetchDatedCandles(yahooSymbol: String, range: String = "1y"): List<DatedCandle>? {
        return try {
            val encoded = URLEncoder.encode(yahooSymbol, "UTF-8")
            val url = "https://query1.finance.yahoo.com/v8/finance/chart/$encoded?range=$range&interval=1d"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                parseYahooDatedCandles(body)
            }
        } catch (e: Exception) {
            Log.w(GRADER_TAG, "History fetch failed for $yahooSymbol: ${e.javaClass.simpleName}")
            null
        }
    }

    @Suppress("UNCHECKED_CAST")
    internal fun parseYahooDatedCandles(jsonText: String): List<DatedCandle>? {
        return try {
            val adapter = moshi.adapter(Map::class.java)
            val root = adapter.fromJson(jsonText) ?: return null
            val chart = root["chart"] as? Map<*, *> ?: return null
            val results = chart["result"] as? List<*> ?: return null
            val result = results.firstOrNull() as? Map<*, *> ?: return null
            val timestamps = result["timestamp"] as? List<*> ?: return null
            val indicators = result["indicators"] as? Map<*, *>
            val quotes = indicators?.get("quote") as? List<*>
            val quote = quotes?.firstOrNull() as? Map<*, *> ?: return null

            val opens = quote["open"] as? List<*> ?: return null
            val highs = quote["high"] as? List<*> ?: return null
            val lows = quote["low"] as? List<*> ?: return null
            val closes = quote["close"] as? List<*> ?: return null
            val volumes = quote["volume"] as? List<*>

            val out = mutableListOf<DatedCandle>()
            val len = minOf(timestamps.size, closes.size)
            for (i in 0 until len) {
                val tsSec = (timestamps.getOrNull(i) as? Number)?.toLong() ?: continue
                val c = (closes.getOrNull(i) as? Number)?.toDouble() ?: continue
                val o = (opens.getOrNull(i) as? Number)?.toDouble() ?: continue
                val h = (highs.getOrNull(i) as? Number)?.toDouble() ?: continue
                val l = (lows.getOrNull(i) as? Number)?.toDouble() ?: continue
                val v = (volumes?.getOrNull(i) as? Number)?.toDouble() ?: 0.0
                if (c <= 0.0 || tsSec <= 0L) continue
                out.add(
                    DatedCandle(
                        timestampMillis = tsSec * 1000L,
                        open = o,
                        high = h,
                        low = l,
                        close = c,
                        volume = v
                    )
                )
            }
            out.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }
}
