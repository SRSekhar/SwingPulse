package com.example

import com.example.data.local.MarketCatalog
import com.example.data.model.Candle
import com.example.data.model.ScannerCategory
import com.example.data.remote.TechnicalIndicators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TechnicalIndicatorsAndScannersTest {

    @Test
    fun `EMA increases smoothly on uptrend`() {
        val values = (1..30).map { 100.0 + it * 2.0 }
        val ema10 = TechnicalIndicators.ema(values, 10)
        assertEquals(values.size, ema10.size)
        assertTrue(ema10.last() > ema10.first())
        assertTrue(ema10.last() <= values.last())
    }

    @Test
    fun `RSI bounds stay within 0 to 100 and detect overbought uptrend`() {
        val up = (1..25).map { 100.0 + it * 3.0 }
        val down = (1..25).map { 200.0 - it * 3.0 }
        val rsiUp = TechnicalIndicators.rsi14(up)
        val rsiDown = TechnicalIndicators.rsi14(down)
        assertTrue("Expected high RSI on pure uptrend, got $rsiUp", rsiUp > 85.0)
        assertTrue("Expected low RSI on pure downtrend, got $rsiDown", rsiDown < 15.0)
    }

    @Test
    fun `MFI responds to rising vs falling money flow`() {
        val bullCandles = (0..20).map { i ->
            val p = 100f + i * 2f
            Candle(i, p - 1f, p + 1f, p - 2f, p, 1000f + i * 50f, 100f)
        }
        val mfi = TechnicalIndicators.mfi14(bullCandles)
        assertTrue("Expected bullish MFI > 80, got $mfi", mfi > 80.0)
    }

    @Test
    fun `detects Hammer, Shooting Star, Doji, Inside Bar, and Bullish Engulfing`() {
        val hammer = listOf(
            Candle(0, 100f, 102f, 99f, 100f, 100f, 100f),
            Candle(1, 100f, 101f, 90f, 100.8f, 120f, 100f)
        )
        assertTrue(TechnicalIndicators.detectCandlestickPatterns(hammer).contains("Hammer"))

        val shootingStar = listOf(
            Candle(0, 100f, 102f, 99f, 100f, 100f, 100f),
            Candle(1, 100.8f, 112f, 99.9f, 100f, 120f, 100f)
        )
        assertTrue(TechnicalIndicators.detectCandlestickPatterns(shootingStar).contains("Shooting Star"))

        val doji = listOf(
            Candle(0, 100f, 105f, 95f, 102f, 100f, 100f),
            Candle(1, 100f, 106f, 94f, 100.2f, 110f, 100f)
        )
        assertTrue(TechnicalIndicators.detectCandlestickPatterns(doji).contains("Doji"))

        val insideBar = listOf(
            Candle(0, 100f, 110f, 90f, 105f, 100f, 100f),
            Candle(1, 102f, 107f, 94f, 104f, 80f, 100f)
        )
        assertTrue(TechnicalIndicators.detectCandlestickPatterns(insideBar).contains("Inside Bar"))

        val engulfing = listOf(
            Candle(0, 104f, 105f, 99f, 100f, 100f, 100f),
            Candle(1, 99f, 107f, 98f, 106f, 150f, 100f)
        )
        assertTrue(TechnicalIndicators.detectCandlestickPatterns(engulfing).contains("Bullish Engulfing"))
    }

    @Test
    fun `Minervini 8-Point template passes strong leader and fails downtrender`() {
        val leaderChecks = TechnicalIndicators.buildMinerviniChecks(
            price = 500.0,
            ema50 = 460.0,
            ema150 = 410.0,
            ema200 = 370.0,
            ema200Prev = 360.0,
            low52w = 260.0,
            high52w = 515.0,
            rsRating = 92
        )
        assertEquals(8, leaderChecks.size)
        assertTrue(leaderChecks.all { it.passed })

        val weakChecks = TechnicalIndicators.buildMinerviniChecks(
            price = 180.0,
            ema50 = 210.0,
            ema150 = 240.0,
            ema200 = 260.0,
            ema200Prev = 275.0,
            low52w = 175.0,
            high52w = 340.0,
            rsRating = 34
        )
        assertFalse(weakChecks.all { it.passed })
        assertTrue(weakChecks.count { it.passed } <= 1)
    }

    @Test
    fun `catalog ships 35+ categorized scanners and stocks populate Minervini checks`() {
        assertTrue("Expected >= 35 scanners, got ${MarketCatalog.allPatternTags.size}",
            MarketCatalog.allPatternTags.size >= 35)
        assertTrue(MarketCatalog.patternsForCategory(ScannerCategory.CANDLES).contains("Bullish Engulfing"))
        assertTrue(MarketCatalog.patternsForCategory(ScannerCategory.MOMENTUM).contains("Minervini 8-Pt"))
        assertTrue(MarketCatalog.patternsForCategory(ScannerCategory.INTRADAY).contains("Pocket Pivot"))

        val hal = MarketCatalog.findStock("HAL")!!
        assertEquals(8, hal.minerviniChecks.size)
        assertTrue("HAL should pass Minervini 8-pt template", hal.passesMinervini8)
        assertTrue("HAL should trigger multiple scanners", hal.patterns.size >= 5)
    }

    @Test
    fun `backtester returns deterministic bounded metrics for every strategy`() {
        MarketCatalog.strategyNames.forEach { strat ->
            val r1 = MarketCatalog.runBacktest(strat, 3)
            val r2 = MarketCatalog.runBacktest(strat, 3)
            assertEquals(r1.totalReturnPct, r2.totalReturnPct, 0.001)
            assertTrue(r1.winRatePct in 0.0..100.0)
            assertTrue(r1.maxDrawdownPct <= 0.0)
            assertTrue(r1.curve.size >= 10)
        }
    }
}
