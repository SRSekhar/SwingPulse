package com.example.data.remote

import android.content.Context
import android.util.Log
import com.example.data.local.ApexOptionsEngine
import com.example.data.local.ApexRegime
import com.example.data.local.AppDatabase
import com.example.data.local.AppPreferences
import com.example.data.local.EventRiskLevel
import com.example.data.local.FnoBias
import com.example.data.local.FnoCatalog
import com.example.data.local.FnoSnapshot
import com.example.data.local.FnoStrategy
import com.example.data.local.SignalDeduper
import com.example.data.local.TradeCostMode
import com.example.data.local.TradeCostsAndEvents
import com.example.data.model.AuditVerdict
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.data.model.TelegramSignalEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

private const val FNO_GEN_TAG = "FnoSignalGen"
private const val FNO_DEDUPE_WINDOW_MS = 18L * 60L * 60L * 1000L
const val FNO_SIGNAL_PREFIX = "SwingPulse F&O"

data class GeneratedFnoCandidate(
    val underlying: String,
    val contractSymbol: String,
    val strategy: FnoStrategy,
    val direction: String, // LONG for option buys & long futures; SHORT for short futures
    val biasLabel: String,
    val expiryLabel: String,
    val lotSize: Int,
    val lots: Int,
    val recommendedQty: Int,
    val entryPrice: Double,
    val stopLoss: Double,
    val target1: Double,
    val target2: Double,
    val grossRiskReward: Double,
    val netRiskReward: Double,
    val estCharges: Double,
    val capitalOrMargin: Double,
    val riskAmount: Double,
    val riskPctOfCapital: Double,
    val score: Int,
    val verdict: AuditVerdict,
    val redFlags: List<String>,
    val summary: String,
    val alignment: String,
    val planChecklist: String,
    val sourceLabel: String
)

object FnoSignalGenerator {
    private val fnoGenMutex = Mutex()

    /** True only during standard cash/F&O exchange session hours (Mon–Fri, excluding exchange holidays). */
    fun isMarketSessionOpen(market: MarketUniverse, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val tzId = if (market == MarketUniverse.NSE) "Asia/Kolkata" else "America/New_York"
        val cal = Calendar.getInstance(TimeZone.getTimeZone(tzId)).apply { timeInMillis = nowMillis }
        val day = cal.get(Calendar.DAY_OF_WEEK)
        if (day == Calendar.SATURDAY || day == Calendar.SUNDAY) return false
        val minutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (market == MarketUniverse.NSE) {
            minutes in (9 * 60 + 15)..(15 * 60 + 30)
        } else {
            minutes in (9 * 60 + 30)..(16 * 60)
        }
    }

    fun sessionStatusLabel(market: MarketUniverse, nowMillis: Long = System.currentTimeMillis()): String {
        val open = isMarketSessionOpen(market, nowMillis)
        return when {
            market == MarketUniverse.NSE && open -> "NSE Session Open (verify live premiums)"
            market == MarketUniverse.NSE -> "NSE Closed • Pre-Market / EOD Plan Mode"
            open -> "US Session Open (verify live premiums)"
            else -> "US Closed • Pre-Market / EOD Plan Mode"
        }
    }

    /**
     * Generates lot-sized, geometry-valid F&O setups from FnoCatalog snapshots.
     * Option buys (including Put buys) use direction="LONG" on premium prices so risk math & Journal P&L remain accurate.
     */
    fun buildFnoCandidates(
        snapshots: List<FnoSnapshot>,
        market: MarketUniverse,
        riskProfile: RiskProfile,
        maxCount: Int = 4,
        nowMillis: Long = System.currentTimeMillis(),
        highConvictionOnly: Boolean = false
    ): List<GeneratedFnoCandidate> {
        val cur = market.currencySymbol
        val sessionOpen = isMarketSessionOpen(market, nowMillis)

        return snapshots
            .filter { it.market == market && it.strikes.isNotEmpty() && it.lotSize > 0 }
            .mapNotNull { snap ->
                val sortedStrikes = snap.strikes.sortedBy { it.strike }
                val atmIdx = sortedStrikes.indexOfFirst { it.isAtm }
                    .takeIf { it >= 0 }
                    ?: sortedStrikes.indices.minByOrNull { abs(sortedStrikes[it].strike - snap.spotPrice) }
                    ?: return@mapNotNull null
                val atm = sortedStrikes[atmIdx]
                val nextHigher = sortedStrikes.getOrNull(atmIdx + 1)
                val nextLower = sortedStrikes.getOrNull(atmIdx - 1)
                val strikeTxt = formatStrike(atm.strike)
                val isWeekly = snap.expiryLabel.contains("Weekly", ignoreCase = true)

                val apex = ApexOptionsEngine.analyze(snap)
                val strategy: FnoStrategy = apex.recommendedStrategy
                val direction: String
                val contractSymbol: String
                val entry: Double
                val stop: Double
                val tp1: Double
                val tp2: Double
                val capitalPerLot: Double
                val shortLegNote: String

                when (strategy) {
                    FnoStrategy.BULL_CALL_SPREAD -> {
                        direction = "LONG"
                        val shortStrike = nextHigher?.strike ?: (atm.strike + max(1.0, snap.spotPrice * 0.015))
                        val shortLtp = nextHigher?.callLtp ?: (atm.callLtp * 0.45)
                        val netDebit = max(1.0, atm.callLtp - shortLtp)
                        val width = max(netDebit * 2.1, shortStrike - atm.strike)
                        contractSymbol = "${snap.symbol} $strikeTxt/${formatStrike(shortStrike)}C SPD"
                        entry = netDebit
                        stop = netDebit * 0.62
                        val riskPerUnit = entry - stop
                        tp1 = min(width * 0.85, max(entry + 2.0 * riskPerUnit, entry * 1.80))
                        tp2 = max(tp1, width * 0.95)
                        capitalPerLot = netDebit * snap.lotSize
                        shortLegNote = "Buy $strikeTxt CE @ $cur${"%.1f".format(atm.callLtp)} + Sell ${formatStrike(shortStrike)} CE @ $cur${"%.1f".format(shortLtp)}"
                    }

                    FnoStrategy.BUY_CALL -> {
                        direction = "LONG"
                        contractSymbol = "${snap.symbol} $strikeTxt CE"
                        entry = max(1.0, atm.callLtp)
                        stop = entry * 0.72
                        val emScale = (apex.headroomRatio.coerceIn(1.0, 2.2) / 1.3).coerceIn(0.95, 1.35)
                        tp1 = entry * (1.60 * emScale)
                        tp2 = entry * (2.05 * emScale)
                        capitalPerLot = entry * snap.lotSize
                        shortLegNote = "APEX Low-IV ATM Call Buy (defined risk = debit paid)"
                    }

                    FnoStrategy.BEAR_PUT_SPREAD -> {
                        direction = "LONG" // vertical debit spread: profits as put spread widens
                        val shortStrike = nextLower?.strike ?: (atm.strike - max(1.0, snap.spotPrice * 0.015))
                        val shortLtp = nextLower?.putLtp ?: (atm.putLtp * 0.45)
                        val netDebit = max(1.0, atm.putLtp - shortLtp)
                        val width = max(netDebit * 2.1, atm.strike - shortStrike)
                        contractSymbol = "${snap.symbol} $strikeTxt/${formatStrike(shortStrike)}P SPD"
                        entry = netDebit
                        stop = netDebit * 0.62
                        val riskPerUnit = entry - stop
                        tp1 = min(width * 0.85, max(entry + 2.0 * riskPerUnit, entry * 1.80))
                        tp2 = max(tp1, width * 0.95)
                        capitalPerLot = netDebit * snap.lotSize
                        shortLegNote = "Buy $strikeTxt PE @ $cur${"%.1f".format(atm.putLtp)} + Sell ${formatStrike(shortStrike)} PE @ $cur${"%.1f".format(shortLtp)}"
                    }

                    FnoStrategy.BUY_PUT -> {
                        direction = "LONG" // buying a put option: profit when put premium rises
                        contractSymbol = "${snap.symbol} $strikeTxt PE"
                        entry = max(1.0, atm.putLtp)
                        stop = entry * 0.72
                        val emScale = (apex.headroomRatio.coerceIn(1.0, 2.2) / 1.3).coerceIn(0.95, 1.35)
                        tp1 = entry * (1.60 * emScale)
                        tp2 = entry * (2.05 * emScale)
                        capitalPerLot = entry * snap.lotSize
                        shortLegNote = "APEX Low-IV ATM Put Buy (defined risk = debit paid; profits if ${snap.symbol} falls)"
                    }

                    FnoStrategy.FUTURES_LONG -> {
                        direction = "LONG"
                        contractSymbol = "${snap.symbol} FUT LONG"
                        entry = snap.spotPrice
                        val tightStop = entry * 0.986
                        stop = min(entry * 0.992, max(entry * 0.975, (snap.putWall + tightStop) / 2.0))
                        val riskUnit = entry - stop
                        tp1 = max(snap.callWall, entry + 2.0 * riskUnit)
                        tp2 = entry + 3.0 * riskUnit
                        capitalPerLot = entry * snap.lotSize * 0.18
                        shortLegNote = "Range-break Long Futures (confirm break above Max Pain $cur${formatStrike(snap.maxPain)})"
                    }

                    FnoStrategy.FUTURES_SHORT -> {
                        direction = "SHORT"
                        contractSymbol = "${snap.symbol} FUT SHORT"
                        entry = snap.spotPrice
                        val tightStop = entry * 1.014
                        stop = max(entry * 1.008, min(entry * 1.025, (snap.callWall + tightStop) / 2.0))
                        val riskUnit = stop - entry
                        tp1 = min(snap.putWall, entry - 2.0 * riskUnit)
                        tp2 = entry - 3.0 * riskUnit
                        capitalPerLot = entry * snap.lotSize * 0.18
                        shortLegNote = "Range-break Short Futures (confirm break below Max Pain $cur${formatStrike(snap.maxPain)})"
                    }
                }

                val riskPerUnit = abs(entry - stop)
                val rewardPerUnit = abs(tp1 - entry)
                if (riskPerUnit <= 0.0001 || rewardPerUnit <= 0.0) return@mapNotNull null

                val grossRr = rewardPerUnit / riskPerUnit
                val riskPerLot = riskPerUnit * snap.lotSize
                val maxRiskBudget = riskProfile.accountCapital * (riskProfile.maxRiskPctPerTrade / 100.0)
                val rawLots = floor(maxRiskBudget / riskPerLot).toInt()
                val lots = rawLots.coerceAtLeast(1)
                val qty = lots * snap.lotSize
                val totalRisk = riskPerLot * lots
                val totalCapital = capitalPerLot * lots
                val riskPct = if (riskProfile.accountCapital > 0.0) {
                    (totalRisk / riskProfile.accountCapital) * 100.0
                } else 0.0

                val costMode = if (strategy == FnoStrategy.FUTURES_LONG || strategy == FnoStrategy.FUTURES_SHORT) {
                    TradeCostMode.FNO_FUTURES
                } else {
                    TradeCostMode.FNO_OPTIONS
                }
                val costEst = TradeCostsAndEvents.estimateRoundTripCosts(
                    entryPrice = entry,
                    targetPrice = tp1,
                    stopPrice = stop,
                    qty = qty,
                    mode = costMode
                )
                val expiryGuard = TradeCostsAndEvents.fnoExpiryGuard(snap.symbol, snap.expiryLabel, snap.ivRank)

                val flags = buildList {
                    if (!sessionOpen) {
                        add("Market closed (${snap.asOfLabel}): plan levels now, verify live bid-ask, IV & premium after open.")
                    } else {
                        add("Verify live option LTP & bid-ask spread before placing order.")
                    }
                    if (rawLots == 0) {
                        add("1 lot (${snap.lotSize} qty) risks $cur${"%,.0f".format(totalRisk)} (${"%.2f".format(riskPct)}% cap) — exceeds your ${"%.1f".format(riskProfile.maxRiskPctPerTrade)}% rule.")
                    }
                    if (expiryGuard.level == EventRiskLevel.HIGH || expiryGuard.level == EventRiskLevel.CAUTION) {
                        add("Expiry Guard: ${expiryGuard.title}")
                    }
                    if (!strategy.isDefinedRisk) {
                        add("Futures carry uncapped gap risk — strict stop-loss mandatory.")
                    }
                    addAll(apex.riskWarnings)
                }.distinct()

                var score = apex.convictionScore
                if (costEst.netRiskReward >= riskProfile.minRewardRiskRatio) score += 6
                if (rawLots == 0) score -= 12
                if (expiryGuard.level == EventRiskLevel.HIGH) score -= 10
                score = score.coerceIn(28, 95)

                val isNakedOptionBuy = strategy == FnoStrategy.BUY_CALL || strategy == FnoStrategy.BUY_PUT
                val hasNakedHeadroom = !isNakedOptionBuy || apex.headroomRatio >= 1.1
                val verdict = when {
                    score >= 72 && rawLots >= 1 && strategy.isDefinedRisk &&
                        apex.isActionable &&
                        apex.regime != ApexRegime.THETA_PIN &&
                        hasNakedHeadroom &&
                        expiryGuard.level != EventRiskLevel.HIGH &&
                        costEst.netRiskReward >= riskProfile.minRewardRiskRatio -> AuditVerdict.PASS
                    else -> AuditVerdict.CAUTION
                }
                if (highConvictionOnly && (verdict != AuditVerdict.PASS || apex.regime == ApexRegime.THETA_PIN || !apex.isActionable)) {
                    return@mapNotNull null
                }

                val freshness = if (snap.asOfLabel.contains("LIVE", ignoreCase = true)) "LIVE" else "EOD"
                val expiryShort = if (isWeekly) "WEEKLY" else "MONTHLY"
                val timeframeTag = "F&O • $expiryShort"
                val trace = "A1 Reader(APEX $freshness) -> A2 Analyst(${apex.compactBadge} • ${apex.regime.shortLabel}) -> " +
                    "A3 Risk($lots lot • Net ${"%.2f".format(costEst.netRiskReward)}:1) -> A4 Cmd(${verdict.name})"
                val alignment = "${market.label} NSE APEX • ${apex.compactBadge} • " +
                    "Put Wall ${formatStrike(snap.putWall)} / Call Wall ${formatStrike(snap.callWall)} | $trace"

                val summary = "${strategy.label} [${apex.regime.shortLabel}] • ${apex.compactBadge}. " +
                    "W-PCR ${"%.2f".format(apex.weightedPcr)}, Skew ${"%+.1f".format(apex.ivSkewPct)}pp, " +
                    "Exp Move ±${"%.1f".format(apex.expectedMovePct)}%. " +
                    "Entry $cur${"%.2f".format(entry)}, SL $cur${"%.2f".format(stop)}, TP1 $cur${"%.2f".format(tp1)} (Net ${"%.2f".format(costEst.netRiskReward)}:1)."

                val checklist = buildString {
                    appendLine("[APP-GENERATED APEX OPTIONS • $freshness SNAPSHOT • Educational Research]")
                    appendLine("Contract: $contractSymbol (${snap.expiryLabel})")
                    appendLine("Structure: ${strategy.label} — $shortLegNote")
                    appendLine("APEX Edge: OPI ${if (apex.opiScore >= 0) "+${apex.opiScore}" else "${apex.opiScore}"}/100 | Conviction ${apex.convictionScore}/100 | Regime: ${apex.regime.shortLabel}")
                    apex.edgeReasons.forEach { appendLine("  • $it") }
                    appendLine("Underlying: ${snap.symbol} Spot $cur${formatStrike(snap.spotPrice)} | Max Pain ${formatStrike(snap.maxPain)} | Support (Put Wall) ${formatStrike(snap.putWall)} | Resistance (Call Wall) ${formatStrike(snap.callWall)}")
                    appendLine("Positioning: ${snap.bias.label} | ${snap.buildupLabel} | Raw PCR ${"%.2f".format(snap.pcr)} | IV Rank ${snap.ivRank}% | Basis ${"%.2f".format(snap.futuresBasisPct)}%")
                    appendLine("Levels: Entry $cur${"%.2f".format(entry)} | SL $cur${"%.2f".format(stop)} | TP1 $cur${"%.2f".format(tp1)} | TP2 $cur${"%.2f".format(tp2)}")
                    appendLine("Lot Sizing: $lots lot × ${snap.lotSize} = $qty qty • Est. ${if (strategy.isDefinedRisk) "Debit" else "Margin"} $cur${"%,.0f".format(totalCapital)} • Risk at SL $cur${"%,.0f".format(totalRisk)} (${"%.2f".format(riskPct)}% cap)")
                    appendLine("Charges & Net R:R: Est. F&O Charges $cur${"%.0f".format(costEst.totalCharges)} • Breakeven +${"%.2f".format(costEst.breakevenMovePct)}% • Net R:R ${"%.2f".format(costEst.netRiskReward)}:1")
                    appendLine("Expiry Guard: ${expiryGuard.title} — ${expiryGuard.detail}")
                    appendLine("Market-Hours Rule: Option premiums decay rapidly & gap at open. Verify live LTP, spread, and ${snap.symbol} price action during market hours before executing.")
                }.trim()

                GeneratedFnoCandidate(
                    underlying = snap.symbol,
                    contractSymbol = contractSymbol,
                    strategy = strategy,
                    direction = direction,
                    biasLabel = snap.bias.label,
                    expiryLabel = timeframeTag,
                    lotSize = snap.lotSize,
                    lots = lots,
                    recommendedQty = qty,
                    entryPrice = entry,
                    stopLoss = stop,
                    target1 = tp1,
                    target2 = tp2,
                    grossRiskReward = grossRr,
                    netRiskReward = costEst.netRiskReward,
                    estCharges = costEst.totalCharges,
                    capitalOrMargin = totalCapital,
                    riskAmount = totalRisk,
                    riskPctOfCapital = riskPct,
                    score = score,
                    verdict = verdict,
                    redFlags = flags,
                    summary = summary,
                    alignment = alignment,
                    planChecklist = checklist,
                    sourceLabel = "$FNO_SIGNAL_PREFIX • $freshness"
                )
            }
            .sortedWith(
                compareByDescending<GeneratedFnoCandidate> { it.verdict == AuditVerdict.PASS }
                    .thenByDescending { it.score }
                    .thenByDescending { it.netRiskReward }
            )
            .take(maxCount)
    }

    suspend fun generateAndPersistFnoSignals(
        context: Context,
        market: MarketUniverse,
        prefs: AppPreferences,
        maxCount: Int = 4,
        useAiNote: Boolean = false,
        provider: MarketDataProvider = NseMcpWithYahooFallbackProvider(),
        highConvictionOnly: Boolean = false
    ): Pair<Int, String?> = withContext(Dispatchers.IO) {
        fnoGenMutex.withLock {
            val db = AppDatabase.getInstance(context)
            val signalDao = db.signalDao()
            val nowMs = System.currentTimeMillis()
            val existing = signalDao.getAllSignalsSnapshot()
            val cutoff = nowMs - FNO_DEDUPE_WINDOW_MS

            val recentFnoContracts = existing
                .filter {
                    it.sourceChat.startsWith(FNO_SIGNAL_PREFIX) &&
                        (it.receivedAtMillis >= cutoff || SignalDeduper.isSignalFromToday(it.receivedAtMillis, nowMs))
                }
                .map { it.symbol.uppercase() }
                .toMutableSet()

            val trackedSymbols = FnoCatalog.trackedSymbolsFor(market)
            val liveSnapshots = mutableListOf<FnoSnapshot>()
            val errors = mutableListOf<String>()
            for (sym in trackedSymbols) {
                when (val res = provider.fetchOptionChain(sym, market)) {
                    is OptionChainResult.Success -> liveSnapshots.add(res.snapshot)
                    is OptionChainResult.Error -> errors.add("$sym: ${res.message}")
                }
            }

            if (liveSnapshots.isEmpty()) {
                val detail = errors.firstOrNull() ?: "No live option chain available for ${market.label}."
                return@withLock 0 to "Live F&O option chain unavailable ($detail). No static fallback signals were generated."
            }

            val candidates = buildFnoCandidates(
                snapshots = liveSnapshots,
                market = market,
                riskProfile = prefs.riskProfile,
                maxCount = maxCount + recentFnoContracts.size,
                highConvictionOnly = highConvictionOnly
            ).filterNot { it.contractSymbol.uppercase() in recentFnoContracts }
                .take(maxCount)

            if (candidates.isEmpty()) {
                val note = if (highConvictionOnly) {
                    "No new high-conviction APEX ${market.label} options setups right now."
                } else {
                    "Today's live F&O setups are already active in your feed."
                }
                return@withLock 0 to note
            }

        var saved = 0
        for (c in candidates) {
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
                symbol = c.contractSymbol,
                direction = c.direction,
                entryPrice = c.entryPrice,
                stopLoss = c.stopLoss,
                target1 = c.target1,
                target2 = c.target2,
                timeframe = c.expiryLabel,
                riskRewardRatio = c.grossRiskReward,
                recommendedQty = c.recommendedQty,
                estimatedRiskAmount = c.riskAmount,
                riskPctOfCapital = c.riskPctOfCapital,
                verdict = c.verdict.name,
                auditScore = c.score,
                redFlags = c.redFlags.joinToString(" | "),
                auditSummary = c.summary,
                marketAlignment = c.alignment,
                isAiAudited = useAiNote,
                isRead = false,
                alertSent = shouldAlert
            )

            try {
                val insertedId = signalDao.insertSignal(entity)
                recentFnoContracts.add(c.contractSymbol.uppercase())
                LiveSignalGrader.recordFnoSignal(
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(FNO_GEN_TAG, "Failed saving F&O setup: ${e.javaClass.simpleName}")
            }
        }

        if (saved > 0 && prefs.signalRetentionCap > 0) {
            signalDao.pruneOldReadSignals(prefs.signalRetentionCap)
        }

        val sessionNote = if (!isMarketSessionOpen(market)) {
            "Generated F&O plans from EOD snapshot — confirm live premiums during market hours."
        } else null
        saved to sessionNote
        }
    }

    private fun formatStrike(value: Double): String {
        return if (abs(value - value.toLong().toDouble()) < 0.01) {
            value.toLong().toString()
        } else {
            "%.1f".format(value)
        }
    }
}
