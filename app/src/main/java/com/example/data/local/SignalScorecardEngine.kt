package com.example.data.local

import com.example.data.model.BacktestResult
import com.example.data.model.SignalOutcome
import com.example.data.model.SignalReasonCode
import com.example.data.model.TrackedSignalEntity
import kotlin.math.abs

/**
 * Computes live signal scorecard statistics using the EXACT same formulas as
 * [com.example.data.remote.HistoricalBacktestEngine] so live vs historical numbers
 * are strictly apples-to-apples comparable.
 */
object SignalScorecardEngine {

    const val MIN_ROLLING_FOR_EDGE_DECAY: Int = 20
    const val EDGE_DECAY_WIN_RATE_DROP_PP: Double = 15.0

    data class EdgeDecayAlert(
        val strategy: String,
        val message: String,
        val liveWinRatePct: Double,
        val historicalWinRatePct: Double,
        val liveExpectancyR: Double,
        val historicalExpectancyR: Double,
        val rollingSampleSize: Int
    )

    data class StrategyScorecard(
        val strategy: String,
        val totalGenerated: Int,
        val pendingCount: Int,
        val gradedCount: Int,
        val reasonCounts: Map<SignalReasonCode, Int>,
        val wins: Int,
        val losses: Int,
        val winRatePct: Double,
        val profitFactor: Double,
        val avgRMultiple: Double,
        val expectancyR: Double,
        val avgDaysHeld: Double,
        val historicalWinRatePct: Double?,
        val historicalExpectancyR: Double?,
        val historicalProfitFactor: Double?,
        val edgeDecayAlert: EdgeDecayAlert?,
        val gateStatus: OrderPlacementGate.GateStatus
    )

    data class ScorecardSummary(
        val overall: StrategyScorecard,
        val byStrategy: List<StrategyScorecard>,
        val trackingStartedAtMillis: Long,
        val edgeDecayAlerts: List<EdgeDecayAlert>
    )

    fun compute(
        signals: List<TrackedSignalEntity>,
        trackingStartedAtMillis: Long,
        historicalByStrategy: Map<String, BacktestResult> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis()
    ): ScorecardSummary {
        val effectiveStart = listOfNotNull(
            trackingStartedAtMillis.takeIf { it > 0L },
            signals.minOfOrNull { it.generatedAtMillis }
        ).minOrNull() ?: 0L

        val overall = buildCard(
            strategy = "All Strategies",
            items = signals,
            trackingStartedAtMillis = effectiveStart,
            historical = null,
            nowMillis = nowMillis
        )

        val strategyCards = signals
            .groupBy { it.strategy.ifBlank { "Unclassified" } }
            .entries
            .sortedByDescending { it.value.size }
            .map { (strat, items) ->
                buildCard(
                    strategy = strat,
                    items = items,
                    trackingStartedAtMillis = effectiveStart,
                    historical = historicalByStrategy[strat]?.takeIf { it.isRealHistorical && it.totalTrades > 0 },
                    nowMillis = nowMillis
                )
            }

        return ScorecardSummary(
            overall = overall,
            byStrategy = strategyCards,
            trackingStartedAtMillis = effectiveStart,
            edgeDecayAlerts = strategyCards.mapNotNull { it.edgeDecayAlert }
        )
    }

    private fun buildCard(
        strategy: String,
        items: List<TrackedSignalEntity>,
        trackingStartedAtMillis: Long,
        historical: BacktestResult?,
        nowMillis: Long
    ): StrategyScorecard {
        val reasonCounts = SignalReasonCode.entries.associateWith { code ->
            items.count { it.reasonEnum == code }
        }
        val pendingCount = items.count { it.outcomeEnum == SignalOutcome.PENDING }
        val priceGraded = items.filter { it.isPriceGraded && it.rMultiple != null }
            .sortedByDescending { it.gradedAtMillis ?: it.generatedAtMillis }

        val metrics = computeMetrics(priceGraded)
        val avgDays = priceGraded.mapNotNull { it.daysHeld }.takeIf { it.isNotEmpty() }?.average() ?: 0.0

        val decay = if (historical != null && priceGraded.size >= MIN_ROLLING_FOR_EDGE_DECAY) {
            val rolling20 = priceGraded.take(MIN_ROLLING_FOR_EDGE_DECAY)
            val rollingMetrics = computeMetrics(rolling20)
            val winRateGap = historical.winRatePct - rollingMetrics.winRatePct
            val expectancyFlipped = historical.expectancyR > 0.0 && rollingMetrics.expectancyR <= 0.0

            if (winRateGap > EDGE_DECAY_WIN_RATE_DROP_PP || expectancyFlipped) {
                val reasons = buildList {
                    if (winRateGap > EDGE_DECAY_WIN_RATE_DROP_PP) {
                        add("Win rate dropped ${"%.1f".format(winRateGap)}pp vs backtest")
                    }
                    if (expectancyFlipped) {
                        add("Expectancy flipped negative (${"%+.2f".format(rollingMetrics.expectancyR)}R vs ${"%+.2f".format(historical.expectancyR)}R)")
                    }
                }
                EdgeDecayAlert(
                    strategy = strategy,
                    message = "Edge decay alert (last ${rolling20.size} graded): ${reasons.joinToString(" • ")}",
                    liveWinRatePct = rollingMetrics.winRatePct,
                    historicalWinRatePct = historical.winRatePct,
                    liveExpectancyR = rollingMetrics.expectancyR,
                    historicalExpectancyR = historical.expectancyR,
                    rollingSampleSize = rolling20.size
                )
            } else null
        } else null

        val gate = OrderPlacementGate.evaluate(
            strategy = strategy,
            trackingStartedAtMillis = trackingStartedAtMillis,
            gradedSignalsForStrategy = priceGraded.size,
            nowMillis = nowMillis
        )

        return StrategyScorecard(
            strategy = strategy,
            totalGenerated = items.size,
            pendingCount = pendingCount,
            gradedCount = priceGraded.size,
            reasonCounts = reasonCounts,
            wins = metrics.wins,
            losses = metrics.losses,
            winRatePct = metrics.winRatePct,
            profitFactor = metrics.profitFactor,
            avgRMultiple = metrics.avgRMultiple,
            expectancyR = metrics.expectancyR,
            avgDaysHeld = avgDays,
            historicalWinRatePct = historical?.winRatePct,
            historicalExpectancyR = historical?.expectancyR,
            historicalProfitFactor = historical?.profitFactor,
            edgeDecayAlert = decay,
            gateStatus = gate
        )
    }

    private data class TradeMetrics(
        val wins: Int,
        val losses: Int,
        val winRatePct: Double,
        val profitFactor: Double,
        val avgRMultiple: Double,
        val expectancyR: Double
    )

    /** Matches HistoricalBacktestEngine.run() formulas line-for-line. */
    private fun computeMetrics(graded: List<TrackedSignalEntity>): TradeMetrics {
        if (graded.isEmpty()) {
            return TradeMetrics(0, 0, 0.0, 0.0, 0.0, 0.0)
        }
        var wins = 0
        var grossWinR = 0.0
        var grossLossR = 0.0

        for (sig in graded) {
            val r = sig.rMultiple ?: continue
            if (r > 0.0) {
                wins++
                grossWinR += r
            } else {
                grossLossR += abs(r)
            }
        }
        val total = graded.size
        val losses = total - wins
        val winRatePct = (wins.toDouble() / total) * 100.0
        val avgWinR = if (wins > 0) grossWinR / wins else 0.0
        val avgLossR = if (losses > 0) grossLossR / losses else 0.0
        val profitFactor = when {
            grossLossR > 1e-6 -> grossWinR / grossLossR
            grossWinR > 0.0 -> 99.0
            else -> 0.0
        }
        val avgR = (grossWinR - grossLossR) / total
        val expectancyR = (winRatePct / 100.0) * avgWinR - ((1.0 - winRatePct / 100.0) * avgLossR)
        return TradeMetrics(
            wins = wins,
            losses = losses,
            winRatePct = winRatePct,
            profitFactor = profitFactor,
            avgRMultiple = avgR,
            expectancyR = expectancyR
        )
    }
}
