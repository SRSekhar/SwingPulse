package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.data.local.AppDatabase
import com.example.data.local.AppPreferences
import com.example.data.local.EventRiskLevel
import com.example.data.local.MarketCatalog
import com.example.data.local.ProTradeDesk
import com.example.data.local.SignalDeduper
import com.example.data.local.TradeCostMode
import com.example.data.local.TradeCostsAndEvents
import com.example.data.model.AuditVerdict
import com.example.data.model.MarketRegime
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.data.model.StockItem
import com.example.data.model.StockStage
import com.example.data.model.TelegramSignalEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.floor

private const val GEN_TAG = "AppSignalGen"
private const val DEDUPE_WINDOW_MS = 18L * 60L * 60L * 1000L // avoid duplicate same-day generated alerts
const val APP_SIGNAL_PREFIX = "SwingPulse Desk"

data class GeneratedSignalCandidate(
    val stock: StockItem,
    val entryPrice: Double,
    val stopLoss: Double,
    val target1: Double,
    val target2: Double,
    val riskReward: Double,
    val netRiskReward: Double,
    val estCharges: Double,
    val recommendedQty: Int,
    val riskAmount: Double,
    val riskPctOfCapital: Double,
    val tradeScore: Int,
    val investScore: Int,
    val archetype: String,
    val actionLabel: String,
    val verdict: AuditVerdict,
    val redFlags: List<String>,
    val summary: String,
    val alignment: String,
    val planChecklist: String,
    val sourceLabel: String
)

object AppSignalGenerator {
    private val genMutex = Mutex()

    /**
     * Pure deterministic generator producing complete institutional swing setups
     * from SwingPulse's real indicators, Dual Score, Event Risk, and statutory charge engine.
     */
    fun buildCompleteCandidates(
        stocks: List<StockItem>,
        market: MarketUniverse,
        riskProfile: RiskProfile,
        maxCount: Int = 5,
        breadthOverride: com.example.data.model.MarketBreadthSnapshot? = null,
        highConvictionOnly: Boolean = false
    ): List<GeneratedSignalCandidate> {
        val breadth = breadthOverride ?: MarketCatalog.breadthSnapshot(market)
        val regimeScale = when (breadth.regime) {
            MarketRegime.RISK_ON -> 1.0
            MarketRegime.CAUTION -> 0.65
            MarketRegime.RISK_OFF -> 0.4
        }
        val costMode = if (market == MarketUniverse.NSE) {
            TradeCostMode.EQUITY_DELIVERY
        } else {
            TradeCostMode.US_EQUITY
        }
        val cur = market.currencySymbol

        return stocks
            .filter { it.market == market && it.stage != StockStage.STAGE_4 }
            .mapNotNull { stock ->
                val entry = if (stock.pivotPrice > 0.0) stock.pivotPrice else stock.price
                val stop = stock.stopLossSuggestion
                if (entry <= 0.0 || stop <= 0.0 || stop >= entry) return@mapNotNull null

                val riskPerShare = entry - stop
                val stopDistPct = (riskPerShare / entry) * 100.0
                if (stopDistPct <= 0.4 || stopDistPct > 12.0) return@mapNotNull null

                val tp1 = maxOf(stock.targetSuggestion, entry + 2.0 * riskPerShare)
                val tp2 = entry + 3.0 * riskPerShare
                val grossRr = (tp1 - entry) / riskPerShare
                if (grossRr < riskProfile.minRewardRiskRatio * 0.9) return@mapNotNull null

                // Strict live-price drift & chase guards: skip broken setups, missed TP1, or chased breakouts.
                val extensionPct = if (stock.price > 0.0) ((stock.price - entry) / entry) * 100.0 else 0.0
                if (stock.price > 0.0) {
                    if (stock.price <= stop || stock.price >= tp1) return@mapNotNull null
                    if (extensionPct > 6.0 || extensionPct < -10.0) return@mapNotNull null
                }

                val dual = ProTradeDesk.evaluateDualScores(stock, breadth, riskProfile)
                val minScore = if (highConvictionOnly) 74 else 58
                if (dual.tradeScore < minScore) return@mapNotNull null

                val maxRiskBudget = riskProfile.accountCapital * (riskProfile.maxRiskPctPerTrade / 100.0) * regimeScale
                val rawQty = floor(maxRiskBudget / riskPerShare).toInt()
                val maxPosCap = riskProfile.accountCapital * (riskProfile.maxSinglePositionPct / 100.0)
                val qty = minOf(rawQty, floor(maxPosCap / entry).toInt()).coerceAtLeast(0)
                val actualRiskAmt = qty * riskPerShare
                val actualRiskPct = if (riskProfile.accountCapital > 0) {
                    (actualRiskAmt / riskProfile.accountCapital) * 100.0
                } else 0.0

                val costEst = TradeCostsAndEvents.estimateRoundTripCosts(
                    entryPrice = entry,
                    targetPrice = tp1,
                    stopPrice = stop,
                    qty = qty.coerceAtLeast(1),
                    mode = costMode
                )
                val eventGuard = TradeCostsAndEvents.eventRiskForStock(stock)
                val isExtended = extensionPct > 3.5
                val isLightVolume = stock.volumeRatio in 0.01..0.89
                val isRsiHealthy = stock.rsi14 <= 0.0 || stock.rsi14 in 40.0..76.0

                val flags = buildList {
                    if (breadth.regime == MarketRegime.RISK_OFF) {
                        add("Counter-regime LONG during Risk-Off breadth (reduced sizing).")
                    } else if (breadth.regime == MarketRegime.CAUTION) {
                        add("Choppy regime: consider half size (${dual.tradeAction.badge}).")
                    }
                    if (isExtended) {
                        add("Extended +${"%.1f".format(extensionPct)}% above pivot — avoid chasing green candle.")
                    }
                    if (isLightVolume) {
                        add("Light volume (${"%.1f".format(stock.volumeRatio)}x avg) — wait for volume expansion.")
                    }
                    if (!isRsiHealthy) {
                        add("RSI ${stock.rsi14.toInt()} outside ideal momentum band (40–76).")
                    }
                    if (stopDistPct > 8.5) {
                        add("Wider stop (${"%.1f".format(stopDistPct)}%): confirm tight pullback before entry.")
                    }
                    if (eventGuard.level == EventRiskLevel.HIGH || eventGuard.level == EventRiskLevel.CAUTION) {
                        add("Event Guard: ${eventGuard.title}")
                    }
                    if (stock.distanceFrom52wHighPct < -18.0) {
                        add("${"%.1f".format(abs(stock.distanceFrom52wHighPct))}% below 52W high — overhead supply possible.")
                    }
                    if (costEst.netRiskReward < riskProfile.minRewardRiskRatio) {
                        add("Net R:R after charges (${"%.2f".format(costEst.netRiskReward)}:1) below ${"%.1f".format(riskProfile.minRewardRiskRatio)}:1 target.")
                    }
                }

                val verdict = when {
                    dual.tradeScore >= 74 &&
                        breadth.regime != MarketRegime.RISK_OFF &&
                        eventGuard.level != EventRiskLevel.HIGH &&
                        !isExtended &&
                        !isLightVolume &&
                        isRsiHealthy &&
                        costEst.netRiskReward >= riskProfile.minRewardRiskRatio -> AuditVerdict.PASS
                    else -> AuditVerdict.CAUTION
                }
                if (highConvictionOnly && verdict != AuditVerdict.PASS) return@mapNotNull null

                val freshness = if (stock.isLiveData) "LIVE" else "EOD"
                val patternText = stock.patterns.take(3).joinToString(", ").ifBlank { "Trend Leader" }
                val summary = "${dual.archetypeTag} • $patternText. Buy near $cur${"%.2f".format(entry)}, " +
                    "SL $cur${"%.2f".format(stop)} (-${"%.1f".format(stopDistPct)}%), " +
                    "TP1 $cur${"%.2f".format(tp1)} (Net ${"%.2f".format(costEst.netRiskReward)}:1 R:R), " +
                    "TP2 $cur${"%.2f".format(tp2)}. Action: ${dual.tradeAction.badge}."

                val trace = "A1 Reader(Desk Scan $freshness) -> A2 Analyst(T:${dual.tradeScore} I:${dual.investScore}) -> " +
                    "A3 Risk(Net ${"%.2f".format(costEst.netRiskReward)}:1) -> A4 Cmd(${verdict.name})"
                val alignment = "${breadth.market.label} ${breadth.regime.label} • ${stock.sector} • " +
                    "RS ${stock.rsRating} • ${stock.stage.label} | $trace"

                val checklist = buildString {
                    appendLine("[APP-GENERATED • $freshness SNAPSHOT • Educational Research]")
                    appendLine("Setup: ${stock.symbol} (${stock.name}) — ${stock.sector}")
                    appendLine("LTP: $cur${"%.2f".format(stock.price)} • Feed: ${stock.lastUpdatedLabel}")
                    appendLine("Patterns: $patternText")
                    appendLine("Scores: Trade ${dual.tradeScore}/100 (${dual.tradeAction.badge}) | Invest ${dual.investScore}/100 (${dual.investAction.badge}) | ${dual.archetypeTag}")
                    appendLine("Levels: Entry $cur${"%.2f".format(entry)} | SL $cur${"%.2f".format(stop)} (-${"%.1f".format(stopDistPct)}%) | TP1 $cur${"%.2f".format(tp1)} | TP2 $cur${"%.2f".format(tp2)}")
                    appendLine("Position Sizing: $qty sh • Max Risk $cur${"%.0f".format(actualRiskAmt)} (${"%.2f".format(actualRiskPct)}% cap)")
                    appendLine("Charges & Net R:R: Est. Charges $cur${"%.0f".format(costEst.totalCharges)} • Breakeven +${"%.2f".format(costEst.breakevenMovePct)}% • Net R:R ${"%.2f".format(costEst.netRiskReward)}:1")
                    appendLine("Trend & Flow: EMA20=$cur${"%.2f".format(stock.ema20)}, EMA50=$cur${"%.2f".format(stock.ema50)}, EMA200=$cur${"%.2f".format(stock.ema200)}, Vol=${"%.1f".format(stock.volumeRatio)}x, RSI=${stock.rsi14.toInt()}")
                    appendLine("Fundamentals: EPS YoY ${"%.1f".format(stock.epsGrowthYoY)}% • Sales YoY ${"%.1f".format(stock.salesGrowthYoY)}%")
                    appendLine("Invalidation: Daily close below $cur${"%.2f".format(stop)} or high-volume breakdown under EMA50.")
                }.trim()

                GeneratedSignalCandidate(
                    stock = stock,
                    entryPrice = entry,
                    stopLoss = stop,
                    target1 = tp1,
                    target2 = tp2,
                    riskReward = grossRr,
                    netRiskReward = costEst.netRiskReward,
                    estCharges = costEst.totalCharges,
                    recommendedQty = qty,
                    riskAmount = actualRiskAmt,
                    riskPctOfCapital = actualRiskPct,
                    tradeScore = dual.tradeScore,
                    investScore = dual.investScore,
                    archetype = dual.archetypeTag,
                    actionLabel = dual.tradeAction.badge,
                    verdict = verdict,
                    redFlags = flags,
                    summary = summary,
                    alignment = alignment,
                    planChecklist = checklist,
                    sourceLabel = "$APP_SIGNAL_PREFIX • $freshness"
                )
            }
            .sortedWith(
                compareByDescending<GeneratedSignalCandidate> { it.verdict == AuditVerdict.PASS }
                    .thenByDescending { it.tradeScore }
                    .thenByDescending { it.netRiskReward }
            )
            .take(maxCount)
    }

    /** Generates, deduplicates, optionally enriches with AI summary, persists, and alerts. */
    suspend fun generateAndPersistSignals(
        context: Context,
        market: MarketUniverse,
        prefs: AppPreferences,
        maxCount: Int = 5,
        aiRepo: AiRepository? = null,
        useAiEnrichment: Boolean = false,
        stocksOverride: List<StockItem>? = null,
        highConvictionOnly: Boolean = false
    ): Pair<Int, String?> = withContext(Dispatchers.IO) {
        genMutex.withLock {
            val db = AppDatabase.getInstance(context)
            val signalDao = db.signalDao()
            val nowMs = System.currentTimeMillis()
            val existing = signalDao.getAllSignalsSnapshot()
            val cutoff = nowMs - DEDUPE_WINDOW_MS

            val pool = (stocksOverride ?: MarketCatalog.allStocks).filter { it.market == market }
            val livePool = pool.filter { it.isLiveData }
            if (livePool.isEmpty()) {
                return@withLock 0 to "Live ${market.label} prices not loaded yet — refresh market data before generating stock signals."
            }

            val recentGeneratedSymbols = existing
                .filter {
                    it.sourceChat.startsWith(APP_SIGNAL_PREFIX) &&
                        (it.receivedAtMillis >= cutoff || SignalDeduper.isSignalFromToday(it.receivedAtMillis, nowMs))
                }
                .map { it.symbol.uppercase() }
                .toMutableSet()

            val breadth = MarketCatalog.computeLiveBreadth(market, livePool)
            val candidates = buildCompleteCandidates(
                stocks = livePool,
                market = market,
                riskProfile = prefs.riskProfile,
                maxCount = maxCount + recentGeneratedSymbols.size,
                breadthOverride = breadth,
                highConvictionOnly = highConvictionOnly
            ).filterNot { it.stock.symbol.uppercase() in recentGeneratedSymbols }
                .take(maxCount)

            if (candidates.isEmpty()) {
                val note = if (highConvictionOnly) {
                    "No new high-conviction PASS ${market.label} setups right now."
                } else {
                    "No fresh setups (existing generated signals are already active today)."
                }
                return@withLock 0 to note
            }

        var saved = 0
        var lastNote: String? = null

        for ((index, c) in candidates.withIndex()) {
            var summary = c.summary
            var aiUsed = false
            if (useAiEnrichment && aiRepo != null && index < 2) {
                try {
                    val thesis = aiRepo.streamStockResearch(
                        stock = c.stock,
                        question = "In 2 crisp sentences, explain why this ${c.archetype} pivot setup works and its #1 risk.",
                        breadth = breadth,
                        onChunk = {}
                    )
                    if (thesis.isNotBlank()) {
                        summary = "${c.summary} AI Thesis: ${thesis.replace("\n", " ").take(260)}"
                        aiUsed = true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val reason = MultiAgentSignalDesk.formatAiFailureReason(e)
                    Log.w(GEN_TAG, "Optional AI enrichment skipped ($reason)", e)
                    lastNote = "Generated deterministic setups (AI thesis unavailable: $reason)."
                }
            }

            val shouldAlert = when (c.verdict) {
                AuditVerdict.PASS -> prefs.alertOnPass
                AuditVerdict.CAUTION -> prefs.alertOnCaution
                AuditVerdict.REJECT -> prefs.alertOnReject
            }

            val generatedAt = System.currentTimeMillis()
            val entity = TelegramSignalEntity(
                telegramUpdateId = 0L,
                sourceChat = c.sourceLabel,
                rawMessage = c.planChecklist,
                receivedAtMillis = generatedAt,
                symbol = c.stock.symbol,
                direction = "LONG",
                entryPrice = c.entryPrice,
                stopLoss = c.stopLoss,
                target1 = c.target1,
                target2 = c.target2,
                timeframe = "SWING",
                riskRewardRatio = c.riskReward,
                recommendedQty = c.recommendedQty,
                estimatedRiskAmount = c.riskAmount,
                riskPctOfCapital = c.riskPctOfCapital,
                verdict = c.verdict.name,
                auditScore = c.tradeScore,
                redFlags = c.redFlags.joinToString(" | "),
                auditSummary = summary,
                marketAlignment = c.alignment,
                isAiAudited = aiUsed,
                isRead = false,
                alertSent = shouldAlert
            )

            val insertedId = signalDao.insertSignal(entity)
            recentGeneratedSymbols.add(c.stock.symbol.uppercase())
            LiveSignalGrader.recordStockSignal(
                context = context,
                candidate = c,
                market = market,
                generatedAtMillis = generatedAt,
                telegramSignalId = insertedId
            )
            if (shouldAlert) {
                SignalAlertNotifier.sendSignalAlert(context, entity.copy(id = insertedId), market.currencySymbol)
            }
            saved++
        }

        if (saved > 0 && prefs.signalRetentionCap > 0) {
            signalDao.pruneOldReadSignals(prefs.signalRetentionCap)
        }

        saved to lastNote
        }
    }
}
