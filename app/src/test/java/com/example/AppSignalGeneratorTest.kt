package com.example

import com.example.data.local.FnoCatalog
import com.example.data.local.MarketCatalog
import com.example.data.model.Candle
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.data.remote.APP_SIGNAL_PREFIX
import com.example.data.remote.AppSignalGenerator
import com.example.data.remote.FNO_SIGNAL_PREFIX
import com.example.data.remote.FnoSignalGenerator
import com.example.data.remote.LiveSeries
import com.example.data.remote.MarketDataService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class AppSignalGeneratorTest {

    @Test
    fun generatesCompleteValidSwingSignalsWithRiskAndCharges() {
        val profile = RiskProfile(
            accountCapital = 500_000.0,
            maxRiskPctPerTrade = 1.0,
            minRewardRiskRatio = 2.0,
            maxSinglePositionPct = 20.0
        )
        val candidates = AppSignalGenerator.buildCompleteCandidates(
            stocks = MarketCatalog.allStocks,
            market = MarketUniverse.NSE,
            riskProfile = profile,
            maxCount = 5
        )
        assertTrue("Expected at least 1 generated NSE setup", candidates.isNotEmpty())
        candidates.forEach { c ->
            assertTrue("${c.stock.symbol} stop must be below entry", c.stopLoss < c.entryPrice)
            assertTrue("${c.stock.symbol} TP1 must be above entry", c.target1 > c.entryPrice)
            assertTrue("${c.stock.symbol} TP2 must be above TP1", c.target2 >= c.target1)
            assertTrue("${c.stock.symbol} source must be app-generated", c.sourceLabel.startsWith(APP_SIGNAL_PREFIX))
            assertTrue("${c.stock.symbol} trace must include all 4 agents", c.alignment.contains("A1 Reader(") && c.alignment.contains("A4 Cmd("))
            assertTrue("${c.stock.symbol} checklist must include charges and invalidation", c.planChecklist.contains("Charges & Net R:R") && c.planChecklist.contains("Invalidation"))
            assertTrue("${c.stock.symbol} net R:R should be positive", c.netRiskReward > 0.0)
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun generatesValidLotSizedFnoSignalsForNseAndUs() {
        val profile = RiskProfile(
            accountCapital = 500_000.0,
            maxRiskPctPerTrade = 1.0,
            minRewardRiskRatio = 2.0,
            maxSinglePositionPct = 20.0
        )
        val closedSunday = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
            set(2026, Calendar.DECEMBER, 20, 11, 0, 0) // Sunday
        }.timeInMillis
        val openWeekday = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")).apply {
            set(2026, Calendar.DECEMBER, 21, 11, 0, 0) // Monday 11:00 IST
        }.timeInMillis

        assertFalse("NSE should be closed on Sunday", FnoSignalGenerator.isMarketSessionOpen(MarketUniverse.NSE, closedSunday))
        assertTrue("NSE should be open Monday 11:00 IST", FnoSignalGenerator.isMarketSessionOpen(MarketUniverse.NSE, openWeekday))

        val nseLots = FnoCatalog.snapshotsFor(MarketUniverse.NSE).associate { it.symbol to it.lotSize }
        assertEquals(65, nseLots["NIFTY"])
        assertEquals(30, nseLots["BANKNIFTY"])
        assertEquals(150, nseLots["HAL"])
        assertTrue(FnoCatalog.snapshotsFor(MarketUniverse.NSE).all { it.expiryLabel.contains("Tue") })
        val usLots = FnoCatalog.snapshotsFor(MarketUniverse.US).associate { it.symbol to it.lotSize }
        assertEquals(100, usLots["SPY"])
        assertEquals(100, usLots["NVDA"])

        listOf(MarketUniverse.NSE, MarketUniverse.US).forEach { market ->
            val snaps = FnoCatalog.snapshotsFor(market)
            val generated = FnoSignalGenerator.buildFnoCandidates(
                snapshots = snaps,
                market = market,
                riskProfile = profile,
                maxCount = 4,
                nowMillis = closedSunday
            )
            assertTrue("Expected F&O candidates for $market", generated.isNotEmpty())
            generated.forEach { c ->
                assertTrue("${c.contractSymbol} source must use F&O prefix", c.sourceLabel.startsWith(FNO_SIGNAL_PREFIX))
                assertEquals("${c.contractSymbol} qty must align to lot size", 0, c.recommendedQty % c.lotSize)
                assertTrue("${c.contractSymbol} must include positive statutory charges", c.estCharges > 0.0)
                assertTrue("${c.contractSymbol} must label EOD snapshot", c.sourceLabel.contains("EOD"))
                assertTrue("${c.contractSymbol} must warn when market closed", c.redFlags.any { it.contains("Market closed", ignoreCase = true) })
                assertTrue("${c.contractSymbol} trace must include all 4 agents", c.alignment.contains("A1 Reader(") && c.alignment.contains("A4 Cmd("))
                if (c.direction == "LONG") {
                    assertTrue("${c.contractSymbol} LONG SL < Entry", c.stopLoss < c.entryPrice)
                    assertTrue("${c.contractSymbol} LONG TP1 > Entry", c.target1 > c.entryPrice)
                    assertTrue("${c.contractSymbol} LONG TP2 >= TP1", c.target2 >= c.target1)
                } else {
                    assertTrue("${c.contractSymbol} SHORT SL > Entry", c.stopLoss > c.entryPrice)
                    assertTrue("${c.contractSymbol} SHORT TP1 < Entry", c.target1 < c.entryPrice)
                    assertTrue("${c.contractSymbol} SHORT TP2 <= TP1", c.target2 <= c.target1)
                }
            }
        }
    }

    @Test
    fun liveSeriesRecomputesStalePivotStopAndTargetAroundLivePrice() {
        val staleTrent = MarketCatalog.allStocks.first { it.symbol == "TRENT" }
        assertEquals(7310.0, staleTrent.pivotPrice, 0.01)

        val liveCandles = (0 until 30).map { idx ->
            val close = 3150f + idx * 3f
            Candle(
                dayIndex = idx,
                open = close - 15f,
                high = close + 30f,
                low = close - 40f,
                close = close,
                volume = 500_000f,
                benchmarkClose = 24000f
            )
        }
        val liveSeries = LiveSeries(
            symbol = "TRENT",
            price = 3235.0,
            prevClose = 3200.0,
            changePct = 1.09,
            high52w = 3600.0,
            low52w = 2800.0,
            candles = liveCandles
        )
        val refreshed = MarketDataService.applyLiveSeriesToStock(
            base = staleTrent,
            series = liveSeries,
            bench = null,
            nowLabel = "NSE MCP • 10:15"
        )
        assertTrue("Updated pivot (${refreshed.pivotPrice}) must be near live 3235, not stale 7310",
            refreshed.pivotPrice in 3100.0..3500.0)
        assertTrue("Updated stop (${refreshed.stopLossSuggestion}) must be below pivot",
            refreshed.stopLossSuggestion < refreshed.pivotPrice && refreshed.stopLossSuggestion > 2800.0)
        assertTrue("Updated target (${refreshed.targetSuggestion}) must be above pivot",
            refreshed.targetSuggestion > refreshed.pivotPrice)

        // Ensure stale-level guard rejects mismatched pivot even if passed directly
        val mismatchedTrent = staleTrent.copy(price = 3235.0, isLiveData = true)
        val candidates = AppSignalGenerator.buildCompleteCandidates(
            stocks = listOf(mismatchedTrent),
            market = MarketUniverse.NSE,
            riskProfile = RiskProfile(500_000.0, 1.0, 2.0, 20.0),
            maxCount = 5
        )
        assertTrue("Mismatched stale pivot (7310 vs 3235) must be skipped", candidates.isEmpty())
    }

    @Test
    fun computeLiveBreadthAndSectorsReflectLiveStocks() {
        val baseNse = MarketCatalog.stocksFor(MarketUniverse.NSE).take(4)
        val liveMixed = listOf(
            baseNse[0].copy(isLiveData = true, price = 100.0, ema20 = 110.0, ema50 = 120.0, ema200 = 130.0, changePct = -2.5, distanceFrom52wHighPct = -35.0, stage = com.example.data.model.StockStage.STAGE_4, lastUpdatedLabel = "NSE MCP • 11:00"),
            baseNse[1].copy(isLiveData = true, price = 200.0, ema20 = 210.0, ema50 = 220.0, ema200 = 230.0, changePct = -1.2, distanceFrom52wHighPct = -32.0, stage = com.example.data.model.StockStage.STAGE_4, lastUpdatedLabel = "NSE MCP • 11:00"),
            baseNse[2].copy(isLiveData = true, price = 300.0, ema20 = 290.0, ema50 = 280.0, ema200 = 270.0, changePct = 1.4, distanceFrom52wHighPct = -2.0, stage = com.example.data.model.StockStage.STAGE_2, lastUpdatedLabel = "NSE MCP • 11:00"),
            baseNse[3].copy(isLiveData = true, price = 400.0, ema20 = 410.0, ema50 = 420.0, ema200 = 430.0, changePct = -0.8, distanceFrom52wHighPct = -20.0, stage = com.example.data.model.StockStage.STAGE_3, lastUpdatedLabel = "NSE MCP • 11:00")
        )
        val liveBreadth = MarketCatalog.computeLiveBreadth(MarketUniverse.NSE, liveMixed)
        assertTrue(liveBreadth.isLiveData)
        assertEquals(25, liveBreadth.pctAbove50Ema)
        assertEquals(25, liveBreadth.pctAbove200Ema)
        assertEquals(1, liveBreadth.advances)
        assertEquals(3, liveBreadth.declines)
        assertEquals(com.example.data.model.MarketRegime.RISK_OFF, liveBreadth.regime)
        assertEquals("NSE MCP • 11:00", liveBreadth.asOfLabel)

        val liveSectors = MarketCatalog.computeLiveSectors(MarketUniverse.NSE, liveMixed)
        val defSector = liveSectors.firstOrNull { it.name == baseNse[0].sector }
        assertTrue("Expected live sector update", defSector != null && defSector.return1D != MarketCatalog.sectors(MarketUniverse.NSE).first { it.name == baseNse[0].sector }.return1D)
    }
}
