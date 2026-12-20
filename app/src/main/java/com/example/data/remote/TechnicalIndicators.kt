package com.example.data.remote

import com.example.data.model.Candle
import com.example.data.model.MinerviniCheck
import com.example.data.model.StockItem
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin quantitative indicator and pattern detection engine computed directly
 * from OHLCV candles (works identically on live Yahoo Finance candles and cached EOD data).
 */
object TechnicalIndicators {

    fun ema(values: List<Double>, period: Int): List<Double> {
        if (values.isEmpty()) return emptyList()
        val k = 2.0 / (period + 1)
        var current = values.first()
        return values.map { v ->
            current = v * k + current * (1.0 - k)
            current
        }
    }

    /**
     * Standard Wilder's smoothed RSI (matches TradingView / broker platforms).
     * Seeds average gain/loss over the first [period] price changes, then applies
     * recursive smoothing: avg = (prevAvg * (period - 1) + current) / period.
     */
    fun rsi14(closes: List<Double>, period: Int = 14): Double {
        if (period <= 0 || closes.size <= period) return 50.0
        var gainSum = 0.0
        var lossSum = 0.0
        for (i in 1..period) {
            val delta = closes[i] - closes[i - 1]
            if (delta > 0.0) gainSum += delta else lossSum += abs(delta)
        }
        var avgGain = gainSum / period
        var avgLoss = lossSum / period
        for (i in (period + 1) until closes.size) {
            val delta = closes[i] - closes[i - 1]
            val gain = if (delta > 0.0) delta else 0.0
            val loss = if (delta < 0.0) abs(delta) else 0.0
            avgGain = (avgGain * (period - 1) + gain) / period
            avgLoss = (avgLoss * (period - 1) + loss) / period
        }
        if (avgGain <= 1e-12 && avgLoss <= 1e-12) return 50.0
        if (avgLoss <= 1e-12) return 100.0
        val rs = avgGain / avgLoss
        return 100.0 - (100.0 / (1.0 + rs))
    }

    fun mfi14(candles: List<Candle>, period: Int = 14): Double {
        if (candles.size <= period) return 50.0
        var posFlow = 0.0
        var negFlow = 0.0
        val start = candles.size - period
        for (i in start until candles.size) {
            val prevTp = (candles[i - 1].high + candles[i - 1].low + candles[i - 1].close) / 3.0
            val curTp = (candles[i].high + candles[i].low + candles[i].close) / 3.0
            val flow = curTp * candles[i].volume.toDouble()
            if (curTp >= prevTp) posFlow += flow else negFlow += flow
        }
        if (negFlow <= 1e-9) return 100.0
        val moneyRatio = posFlow / negFlow
        return 100.0 - (100.0 / (1.0 + moneyRatio))
    }

    fun macdHistogram(closes: List<Double>): Double {
        if (closes.size < 26) return 0.0
        val e12 = ema(closes, 12)
        val e26 = ema(closes, 26)
        val macdLine = e12.zip(e26) { a, b -> a - b }
        val signalLine = ema(macdLine, 9)
        return macdLine.last() - signalLine.last()
    }

    fun volumeRatio(candles: List<Candle>, lookback: Int = 20): Double {
        if (candles.size < 3) return 1.0
        val latest = candles.last().volume.toDouble()
        val prevSlice = candles.dropLast(1).takeLast(lookback)
        val avg = prevSlice.map { it.volume.toDouble() }.average()
        return if (avg > 1e-6) latest / avg else 1.0
    }

    fun detectCandlestickPatterns(candles: List<Candle>): List<String> {
        if (candles.size < 2) return emptyList()
        val found = mutableListOf<String>()
        val prev = candles[candles.size - 2]
        val cur = candles.last()

        val range = (cur.high - cur.low).toDouble().coerceAtLeast(1e-6)
        val body = abs(cur.close - cur.open).toDouble()
        val upperWick = (cur.high - max(cur.open, cur.close)).toDouble()
        val lowerWick = (min(cur.open, cur.close) - cur.low).toDouble()

        if (body / range <= 0.14) {
            found.add("Doji")
        }
        if (lowerWick >= body * 2.0 && upperWick <= range * 0.25 && body / range >= 0.05) {
            found.add("Hammer")
        }
        if (upperWick >= body * 2.0 && lowerWick <= range * 0.25 && body / range >= 0.05) {
            found.add("Shooting Star")
        }
        if (cur.high <= prev.high && cur.low >= prev.low) {
            found.add("Inside Bar")
        }
        val prevBear = prev.close < prev.open
        val curBull = cur.close > cur.open
        if (prevBear && curBull && cur.open <= prev.close && cur.close >= prev.open) {
            found.add("Bullish Engulfing")
        }
        return found
    }

    fun detectVcpCoiling(candles: List<Candle>): Boolean {
        if (candles.size < 20) return false
        val older = candles.dropLast(10).takeLast(10)
        val recent = candles.takeLast(10)
        val oldRange = older.map { (it.high - it.low) / it.close.coerceAtLeast(0.01f) }.average()
        val newRange = recent.map { (it.high - it.low) / it.close.coerceAtLeast(0.01f) }.average()
        return newRange < oldRange * 0.85
    }

    fun detectPocketPivot(candles: List<Candle>): Boolean {
        if (candles.size < 12) return false
        val latest = candles.last()
        if (latest.close <= latest.open) return false
        val maxDownVol = candles.dropLast(1).takeLast(10)
            .filter { it.close < it.open }
            .maxOfOrNull { it.volume } ?: return false
        return latest.volume > maxDownVol
    }

    fun detectRsLineNewHigh(candles: List<Candle>): Boolean {
        if (candles.size < 20) return false
        val rsSeries = candles.map { it.close / it.benchmarkClose.coerceAtLeast(0.01f) }
        val latest = rsSeries.last()
        val prevMax = rsSeries.dropLast(1).maxOrNull() ?: return false
        return latest >= prevMax * 0.99
    }

    fun buildMinerviniChecks(
        price: Double,
        ema50: Double,
        ema150: Double,
        ema200: Double,
        ema200Prev: Double,
        low52w: Double,
        high52w: Double,
        rsRating: Int
    ): List<MinerviniCheck> {
        return listOf(
            MinerviniCheck("Price > 150 & 200 MA", price > ema150 && price > ema200),
            MinerviniCheck("150 MA > 200 MA", ema150 > ema200),
            MinerviniCheck("200 MA trending up", ema200 >= ema200Prev * 0.995),
            MinerviniCheck("50 MA > 150 & 200 MA", ema50 > ema150 && ema50 > ema200),
            MinerviniCheck("Price > 50 MA", price > ema50),
            MinerviniCheck("≥ 30% above 52W Low", low52w > 0 && price >= low52w * 1.25),
            MinerviniCheck("Within 25% of 52W High", high52w > 0 && price >= high52w * 0.75),
            MinerviniCheck("RS Rating ≥ 70", rsRating >= 70)
        )
    }

    fun enrichPatterns(stock: StockItem): List<String> {
        val set = stock.patterns.toMutableSet()
        set.addAll(detectCandlestickPatterns(stock.candles))
        if (detectVcpCoiling(stock.candles)) set.add("VCP Coiling")
        if (detectPocketPivot(stock.candles)) set.add("Pocket Pivot")
        if (detectRsLineNewHigh(stock.candles)) set.add("RS Line New High")
        if (stock.passesMinervini8) set.add("Minervini 8-Pt")
        if (stock.volumeRatio >= 1.8) set.add("Volume Surge")
        if (stock.volumeRatio >= 1.4 && stock.changePct >= 1.0) set.add("Price-Vol Participation")
        if (stock.changePct >= 2.0 && stock.distanceFrom52wHighPct >= -3.5) {
            set.add("Fresh Breakouts Today")
            set.add("Structural Breakout")
        }
        if (stock.distanceFrom52wHighPct in -6.0..0.0) set.add("Near Pivot")
        if (stock.rsRating >= 85 && stock.momentumRank >= 85) {
            set.add("RS Acceleration")
            set.add("Momentum Continuation")
            set.add("Intraday RS Movers")
        } else if (stock.rsRating in 72..84 && stock.return1M > 4.0) {
            set.add("Momentum Buildup")
            set.add("Early Momentum")
        }
        if (stock.mfi14 >= 60.0 && stock.rsi14 >= 55.0) set.add("MFI Crossover")
        if (stock.stage.name == "STAGE_2") {
            set.add("Stage 2 Uptrend")
            set.add("Stage 2")
        }
        if (stock.distanceFrom52wHighPct >= -5.0 && stock.return3M > 15.0) {
            set.add("52-Week High Leaders")
            set.add("Weekly Breakout")
        }
        if (stock.return1W > 2.5 && stock.volumeRatio >= 1.3) set.add("Gap & Range")
        if (stock.ema20 > stock.ema50 && stock.price > stock.pivotPrice * 0.96) set.add("Weekly CPR Breakout")
        if (stock.price >= stock.ema50 * 0.97 && stock.price <= stock.ema50 * 1.04 && stock.stage.name == "STAGE_2") {
            set.add("Pullback Retest")
        }
        if (stock.stage.name == "STAGE_1" || stock.patterns.any { it.contains("Base", true) }) {
            set.add("Base Formation")
        }
        if (stock.rsRating >= 80 && stock.return1DCheck()) set.add("Opening Range Context")
        if (stock.changePct >= 2.2 && stock.volumeRatio >= 1.6 && stock.epsGrowthYoY >= 15.0) {
            set.add("Intraday EP")
        }
        if ((stock.patterns.contains("Episodic Pivot") || stock.epsGrowthYoY >= 25.0) &&
            stock.price >= stock.ema20 * 0.98 && stock.return1M >= 8.0 && stock.distanceFrom52wHighPct >= -10.0
        ) {
            set.add("Delayed EP")
        }
        if (stock.stage.name == "STAGE_4" || stock.rsi14 < 40.0) set.add("Downside Risk Monitor")

        // NSE MarketLens Preset Screens
        if (stock.peRatio <= 45.0 && stock.epsGrowthYoY >= 18.0 && stock.return3M >= 10.0) {
            set.add("Growth at a Discount")
        }
        if (stock.dividendYieldPct >= 1.5 && stock.debtToEquity <= 0.85 && stock.peRatio <= 30.0) {
            set.add("Income + Safety")
        }
        if (stock.rsRating >= 80 && stock.stage.name == "STAGE_2" && stock.distanceFrom52wHighPct >= -8.0) {
            set.add("Momentum + Breakout")
        }
        if (stock.promoterHoldingPct >= 50.0 && stock.debtToEquity <= 0.6 && stock.roePct >= 15.0) {
            set.add("Quality & Safety")
        }
        if (stock.pbRatio <= 6.5 && stock.roePct >= 14.0 && stock.peRatio <= 30.0) {
            set.add("Value Growth")
        }
        if (stock.dividendYieldPct >= 1.8 && stock.peRatio <= 24.0) {
            set.add("High Dividend + Low P/E")
        }
        if (stock.promoterHoldingPct >= 52.0 && stock.epsGrowthYoY >= 18.0) {
            set.add("High Promoter + High EPS")
        }
        if (stock.debtToEquity <= 0.35 && stock.roePct >= 16.0) {
            set.add("Low Debt Compounders")
        }
        if (stock.ema20 > stock.ema50 && stock.price > stock.ema20) {
            set.add("20 DMA > 50 DMA")
        }
        if (stock.dividendYieldPct >= 1.4 && stock.payoutRatioPct <= 55.0) {
            set.add("High Dividend Cover")
        }
        return set.toList()
    }

    private fun StockItem.return1DCheck(): Boolean = changePct >= 1.2
}
