package com.example.data.remote

import com.example.data.model.BacktestPoint
import com.example.data.model.BacktestResult
import com.example.data.model.Candle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Genuine bar-by-bar historical strategy backtester operating directly on OHLCV candles.
 * Zero lookup tables, zero RNG, zero lookahead bias:
 * - Entry conditions are evaluated strictly on bar `i` close using data <= `i`.
 * - Entries fill at bar `i + 1` open.
 * - Exits check stop-loss (intraday low), 2.5R profit target (intraday high),
 *   moving-average breakdown (daily close), or max holding window.
 */
object HistoricalBacktestEngine {

    private const val RISK_PER_TRADE_FRACTION = 0.015 // 1.5% equity risk per trade
    private const val TARGET_R_MULTIPLE = 2.5

    data class BacktestTrade(
        val symbol: String,
        val entryBar: Int,
        val exitBar: Int,
        val entryPrice: Double,
        val stopPrice: Double,
        val exitPrice: Double,
        val rMultiple: Double,
        val holdingBars: Int,
        val exitReason: String
    )

    fun emptyError(strategy: String, lookbackYears: Int, reason: String): BacktestResult = BacktestResult(
        strategyName = strategy,
        lookbackLabel = "${lookbackYears}Y Unavailable",
        totalReturnPct = 0.0,
        cagrPct = 0.0,
        maxDrawdownPct = 0.0,
        winRatePct = 0.0,
        profitFactor = 0.0,
        avgRMultiple = 0.0,
        expectancyR = 0.0,
        totalTrades = 0,
        winningTrades = 0,
        avgHoldingDays = 0,
        curve = listOf(BacktestPoint("Start", 100f, 0f)),
        isRealHistorical = false,
        symbolsTested = 0,
        barsEvaluated = 0,
        errorNote = reason
    )

    fun run(
        strategy: String,
        lookbackYears: Int,
        candlesBySymbol: Map<String, List<Candle>>,
        sourceLabel: String = "Yahoo Finance OHLCV"
    ): BacktestResult {
        val usable = candlesBySymbol.filterValues { it.size >= 55 }
        if (usable.isEmpty()) {
            return emptyError(
                strategy = strategy,
                lookbackYears = lookbackYears,
                reason = "No historical OHLCV candles loaded (network unavailable or insufficient history)."
            )
        }

        val allTrades = mutableListOf<BacktestTrade>()
        var totalBars = 0
        val maxBarsTested = usable.values.maxOfOrNull { it.size } ?: 0

        for ((symbol, candles) in usable) {
            totalBars += candles.size
            allTrades += simulateSymbol(strategy, symbol, candles)
        }

        // Chronological order by exit bar across the portfolio
        val ordered = allTrades.sortedWith(compareBy<BacktestTrade> { it.exitBar }.thenBy { it.symbol })
        val effectiveYears = max(0.25, if (maxBarsTested > 0) maxBarsTested / 252.0 else lookbackYears.toDouble())

        if (ordered.isEmpty()) {
            return BacktestResult(
                strategyName = strategy,
                lookbackLabel = "${lookbackYears}Y Real ($sourceLabel)",
                totalReturnPct = 0.0,
                cagrPct = 0.0,
                maxDrawdownPct = 0.0,
                winRatePct = 0.0,
                profitFactor = 0.0,
                avgRMultiple = 0.0,
                expectancyR = 0.0,
                totalTrades = 0,
                winningTrades = 0,
                avgHoldingDays = 0,
                curve = listOf(BacktestPoint("Start", 100f, 0f), BacktestPoint("End", 100f, 0f)),
                isRealHistorical = true,
                symbolsTested = usable.size,
                barsEvaluated = totalBars,
                errorNote = "0 entry signals matched '$strategy' across ${usable.size} stocks in this historical window."
            )
        }

        var equity = 100.0
        var peak = 100.0
        var maxDd = 0.0
        var wins = 0
        var grossWinR = 0.0
        var grossLossR = 0.0
        val curve = mutableListOf(BacktestPoint("Start", 100f, 0f))

        val labelStride = max(1, ordered.size / 4)
        ordered.forEachIndexed { idx, tr ->
            if (tr.rMultiple > 0.0) {
                wins++
                grossWinR += tr.rMultiple
            } else {
                grossLossR += abs(tr.rMultiple)
            }
            // Cap single-trade impact defensively against extreme data spikes / splits
            val boundedR = tr.rMultiple.coerceIn(-3.0, 8.0)
            equity *= (1.0 + boundedR * RISK_PER_TRADE_FRACTION)
            if (equity < 1.0) equity = 1.0
            if (equity > peak) peak = equity
            val dd = ((equity - peak) / peak) * 100.0
            if (dd < maxDd) maxDd = dd

            val label = when {
                idx == ordered.lastIndex -> "End"
                (idx + 1) % labelStride == 0 -> "T${idx + 1}"
                else -> ""
            }
            curve.add(BacktestPoint(label, equity.toFloat(), dd.toFloat()))
        }

        val totalTrades = ordered.size
        val losses = totalTrades - wins
        val winRate = (wins.toDouble() / totalTrades) * 100.0
        val avgWinR = if (wins > 0) grossWinR / wins else 0.0
        val avgLossR = if (losses > 0) grossLossR / losses else 0.0
        val profitFactor = when {
            grossLossR > 1e-6 -> grossWinR / grossLossR
            grossWinR > 0.0 -> 99.0
            else -> 0.0
        }
        val avgR = (grossWinR - grossLossR) / totalTrades
        val expectancyR = (winRate / 100.0) * avgWinR - ((1.0 - winRate / 100.0) * avgLossR)
        val totalReturnPct = equity - 100.0
        val cagrPct = ((equity / 100.0).pow(1.0 / effectiveYears) - 1.0) * 100.0
        val avgHold = ordered.map { it.holdingBars }.average().roundToInt()

        return BacktestResult(
            strategyName = strategy,
            lookbackLabel = "${"%.1f".format(effectiveYears)}Y Real • ${usable.size} stocks",
            totalReturnPct = totalReturnPct,
            cagrPct = cagrPct,
            maxDrawdownPct = maxDd,
            winRatePct = winRate,
            profitFactor = profitFactor,
            avgRMultiple = avgR,
            expectancyR = expectancyR,
            totalTrades = totalTrades,
            winningTrades = wins,
            avgHoldingDays = avgHold,
            curve = curve,
            isRealHistorical = true,
            symbolsTested = usable.size,
            barsEvaluated = totalBars,
            errorNote = null
        )
    }

    private fun simulateSymbol(
        strategy: String,
        symbol: String,
        candles: List<Candle>
    ): List<BacktestTrade> {
        val closes = candles.map { it.close.toDouble() }
        val highs = candles.map { it.high.toDouble() }
        val lows = candles.map { it.low.toDouble() }
        val opens = candles.map { it.open.toDouble() }
        val vols = candles.map { it.volume.toDouble() }

        val ema20 = TechnicalIndicators.ema(closes, 20)
        val ema50 = TechnicalIndicators.ema(closes, 50)
        val slowPeriod = if (candles.size >= 220) 200 else 100
        val emaSlow = TechnicalIndicators.ema(closes, slowPeriod)

        val trades = mutableListOf<BacktestTrade>()
        val warmup = max(50, if (strategy == "Golden Cross") slowPeriod + 2 else 55).coerceAtMost(candles.size - 10)
        val maxHoldBars = when (strategy) {
            "Pocket Pivot", "50 EMA Pullback" -> 30
            "Golden Cross" -> 90
            else -> 45
        }
        val useEma50Trail = strategy == "Golden Cross" || strategy == "Stage 2 + RS ≥ 85"

        var i = warmup
        while (i < candles.lastIndex - 1) {
            if (!matchesEntryRule(strategy, i, closes, opens, highs, lows, vols, ema20, ema50, emaSlow)) {
                i++
                continue
            }

            // No lookahead: enter on next bar's open
            val entryIdx = i + 1
            val entryPrice = opens[entryIdx].takeIf { it > 0.0 } ?: closes[i]
            val swingLow10 = (max(0, i - 9)..i).minOf { lows[it] }
            val rawRisk = entryPrice - swingLow10
            val minRisk = entryPrice * 0.025
            val maxRisk = entryPrice * 0.10
            val initialRisk = rawRisk.coerceIn(minRisk, maxRisk)
            val stopPrice = entryPrice - initialRisk
            val targetPrice = entryPrice + initialRisk * TARGET_R_MULTIPLE

            var exitIdx = min(candles.lastIndex, entryIdx + maxHoldBars)
            var exitPrice = closes[exitIdx]
            var exitReason = "Time Exit"

            for (j in entryIdx..min(candles.lastIndex, entryIdx + maxHoldBars)) {
                val barLow = lows[j]
                val barHigh = highs[j]
                val barClose = closes[j]

                // Conservative intrabar ordering: stop checked before target
                if (barLow <= stopPrice) {
                    exitIdx = j
                    exitPrice = min(opens[j], stopPrice).coerceAtLeast(0.01)
                    exitReason = "Stop Loss"
                    break
                }
                if (barHigh >= targetPrice) {
                    exitIdx = j
                    exitPrice = max(opens[j], targetPrice)
                    exitReason = "Target 2.5R"
                    break
                }
                val trailMa = if (useEma50Trail) ema50[j] else ema20[j]
                if (j > entryIdx + 2 && barClose < trailMa) {
                    exitIdx = j
                    exitPrice = barClose
                    exitReason = if (useEma50Trail) "EMA50 Break" else "EMA20 Break"
                    break
                }
            }

            val rMultiple = (exitPrice - entryPrice) / initialRisk
            trades.add(
                BacktestTrade(
                    symbol = symbol,
                    entryBar = entryIdx,
                    exitBar = exitIdx,
                    entryPrice = entryPrice,
                    stopPrice = stopPrice,
                    exitPrice = exitPrice,
                    rMultiple = rMultiple,
                    holdingBars = (exitIdx - entryIdx).coerceAtLeast(1),
                    exitReason = exitReason
                )
            )
            // Resume scanning after exit so positions don't overlap on the same symbol
            i = exitIdx + 1
        }
        return trades
    }

    private fun matchesEntryRule(
        strategy: String,
        i: Int,
        closes: List<Double>,
        opens: List<Double>,
        highs: List<Double>,
        lows: List<Double>,
        vols: List<Double>,
        ema20: List<Double>,
        ema50: List<Double>,
        emaSlow: List<Double>
    ): Boolean {
        if (i < 25) return false
        val c = closes[i]
        val o = opens[i]
        val l = lows[i]
        val v = vols[i]
        val avgVol20 = (i - 20 until i).map { vols[it] }.average().coerceAtLeast(1e-6)

        return when (strategy) {
            "VCP Breakout" -> {
                val olderRange = (i - 20 until i - 10).map { (highs[it] - lows[it]) / max(0.01, closes[it]) }.average()
                val recentRange = (i - 10 until i).map { (highs[it] - lows[it]) / max(0.01, closes[it]) }.average()
                val priorHigh15 = (i - 15 until i).maxOf { highs[it] }
                recentRange < olderRange * 0.88 &&
                    c > priorHigh15 &&
                    c > ema50[i] &&
                    v > avgVol20 * 1.15
            }

            "Stage 2 + RS ≥ 85" -> {
                val highLookback = (max(0, i - 60) until i).maxOf { highs[it] }
                val roc20 = if (closes[i - 20] > 0) ((c - closes[i - 20]) / closes[i - 20]) * 100.0 else 0.0
                c > ema50[i] &&
                    ema50[i] > emaSlow[i] &&
                    roc20 >= 4.0 &&
                    c >= highLookback * 0.92 &&
                    c > o
            }

            "Darvas Box" -> {
                val boxHigh = (i - 20 until i).maxOf { highs[it] }
                val boxLow = (i - 20 until i).minOf { lows[it] }.coerceAtLeast(0.01)
                val boxHeightPct = (boxHigh - boxLow) / boxLow
                boxHeightPct <= 0.16 &&
                    c > boxHigh &&
                    v > avgVol20 * 1.15
            }

            "Pocket Pivot" -> {
                val maxDownVol = (i - 10 until i)
                    .filter { closes[it] < opens[it] }
                    .maxOfOrNull { vols[it] } ?: return false
                c > o &&
                    v > maxDownVol &&
                    c >= ema20[i] * 0.98 &&
                    c > ema50[i]
            }

            "50 EMA Pullback" -> {
                ema50[i] > emaSlow[i] &&
                    l <= ema50[i] * 1.02 &&
                    c > ema50[i] &&
                    c > o
            }

            "Golden Cross" -> {
                ema50[i - 1] <= emaSlow[i - 1] && ema50[i] > emaSlow[i]
            }

            else -> {
                c > ema20[i] && ema20[i] > ema50[i] && v > avgVol20 * 1.2
            }
        }
    }
}
