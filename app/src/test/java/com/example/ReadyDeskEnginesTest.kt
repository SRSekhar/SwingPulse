package com.example

import com.example.data.local.AlertCondition
import com.example.data.local.EventRiskLevel
import com.example.data.local.JournalAnalyticsEngine
import com.example.data.local.MarketCatalog
import com.example.data.local.PlaybookCatalog
import com.example.data.local.PriceAlertEngine
import com.example.data.local.PriceAlertRule
import com.example.data.local.TradeCostMode
import com.example.data.local.TradeCostsAndEvents
import com.example.data.model.TradeJournalEntity
import com.example.data.remote.MarketDataProvider
import com.example.data.remote.YahooSnapshotProvider
import com.example.ui.components.VwapAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadyDeskEnginesTest {

    @Test
    fun `TradeCostsAndEvents calculates India delivery, intraday, and options charges`() {
        val delivery = TradeCostsAndEvents.estimateRoundTripCosts(
            entryPrice = 1000.0, targetPrice = 1150.0, stopPrice = 950.0, qty = 100, mode = TradeCostMode.EQUITY_DELIVERY
        )
        assertTrue(delivery.totalCharges > 0.0)
        assertTrue(delivery.sttOrSec > 200.0) // ~0.1% buy + sell on 2.15L
        assertTrue(delivery.estStcgTax > 0.0)
        assertTrue(delivery.netTakeHomeAtTarget < delivery.grossPnlAtTarget)
        assertTrue(delivery.netRiskReward < 3.0) // slightly below gross 3.0 due to friction

        val opt = TradeCostsAndEvents.estimateRoundTripCosts(
            entryPrice = 140.0, targetPrice = 200.0, stopPrice = 100.0, qty = 75, mode = TradeCostMode.FNO_OPTIONS
        )
        assertEquals(40.0, opt.brokerage, 0.01) // ₹20 buy + ₹20 sell
        assertTrue(opt.totalCharges > 40.0)
    }

    @Test
    fun `TradeCostsAndEvents flags high-IV weekly expiry and returns clear stock risk guards`() {
        val weeklyHot = TradeCostsAndEvents.fnoExpiryGuard("NIFTY", "Weekly • Thu", ivRank = 45)
        assertEquals(EventRiskLevel.HIGH, weeklyHot.level)

        val hal = MarketCatalog.findStock("HAL")!!
        val warn = TradeCostsAndEvents.eventRiskForStock(hal)
        assertTrue(warn.detail.isNotBlank())
    }

    @Test
    fun `PriceAlertEngine round-trips serialization and triggers alerts once`() {
        val hal = MarketCatalog.findStock("HAL")!!
        val rules = listOf(
            PriceAlertRule("1", "HAL", "Breakout Pivot", hal.price - 10.0, AlertCondition.ABOVE_OR_EQUAL),
            PriceAlertRule("2", "HAL", "Far Target", hal.price + 5000.0, AlertCondition.ABOVE_OR_EQUAL),
            PriceAlertRule("3", "HAL", "Stop Loss", hal.price + 10.0, AlertCondition.BELOW_OR_EQUAL)
        )
        val decoded = PriceAlertEngine.decode(PriceAlertEngine.encode(rules))
        assertEquals(rules.size, decoded.size)

        val (fired, updated) = PriceAlertEngine.evaluate(decoded, listOf(hal))
        assertEquals(2, fired.size)
        assertTrue(updated.first { it.id == "1" }.isTriggered)
        assertFalse(updated.first { it.id == "2" }.isTriggered)
        assertTrue(updated.first { it.id == "3" }.isTriggered)

        // Second pass must NOT re-trigger already triggered alerts
        val (secondFired, _) = PriceAlertEngine.evaluate(updated, listOf(hal))
        assertTrue(secondFired.isEmpty())
    }

    @Test
    fun `JournalAnalyticsEngine computes real win rate, profit factor, best setup, and top leak`() {
        val trades = listOf(
            TradeJournalEntity(
                symbol = "HAL", direction = "LONG", entryPrice = 100.0, stopLoss = 90.0, exitPrice = 130.0,
                quantity = 10, setupTag = "VCP Breakout", marketRegime = "RISK_ON",
                notes = JournalAnalyticsEngine.attachTag("A+ Execution", "Clean pivot"), closedAtMillis = 1000L
            ), // +300 (+3R)
            TradeJournalEntity(
                symbol = "BEL", direction = "LONG", entryPrice = 100.0, stopLoss = 90.0, exitPrice = 90.0,
                quantity = 10, setupTag = "Darvas Box", marketRegime = "CAUTION",
                notes = JournalAnalyticsEngine.attachTag("FOMO", "Chased candle"), closedAtMillis = 2000L
            ), // -100 (-1R)
            TradeJournalEntity(
                symbol = "TRENT", direction = "LONG", entryPrice = 100.0, stopLoss = 90.0, exitPrice = 90.0,
                quantity = 10, setupTag = "Darvas Box", marketRegime = "CAUTION",
                notes = JournalAnalyticsEngine.attachTag("FOMO", "Late entry"), closedAtMillis = 3000L
            ) // -100 (-1R)
        )
        val stats = JournalAnalyticsEngine.analyze(trades)
        assertEquals(3, stats.totalClosed)
        assertEquals(1, stats.wins)
        assertEquals(2, stats.losses)
        assertEquals(100.0, stats.realizedPnl, 0.01)
        assertEquals(1.5, stats.profitFactor, 0.01)
        assertEquals(200.0, stats.maxDrawdownAbs, 0.01)
        assertEquals("VCP Breakout", stats.bestSetup)
        assertEquals("FOMO", stats.topLeakTag)
        assertEquals(4, stats.equityCurve.size)
        assertEquals("FOMO", JournalAnalyticsEngine.extractTag(trades[1].notes))
        assertEquals("Chased candle", JournalAnalyticsEngine.stripTag(trades[1].notes))
    }

    @Test
    fun `VwapAnchor, PlaybookCatalog, and YahooSnapshotProvider are valid and ready`() {
        val hal = MarketCatalog.findStock("HAL")!!
        assertEquals(0, VwapAnchor.START.resolveIndex(hal.candles))
        assertEquals(hal.candles.size - 10, VwapAnchor.LAST_10.resolveIndex(hal.candles))
        assertTrue(VwapAnchor.SWING_LOW.resolveIndex(hal.candles) in hal.candles.indices)
        assertTrue(VwapAnchor.BIG_VOL.resolveIndex(hal.candles) in hal.candles.indices)

        assertTrue(PlaybookCatalog.entries.size >= 6)
        val provider: MarketDataProvider = YahooSnapshotProvider()
        assertNotNull(provider.providerName)
    }

    @Test
    fun `source scorecard ranks channels by pnl and CSV export includes source and tag`() {
        val trades = listOf(
            TradeJournalEntity(
                symbol = "HAL", direction = "LONG", entryPrice = 100.0, stopLoss = 90.0, exitPrice = 130.0,
                quantity = 10, setupTag = "App Signal", marketRegime = "RISK-ON",
                notes = JournalAnalyticsEngine.attachSource("SwingPulse Desk • EOD", JournalAnalyticsEngine.attachTag("A+ Execution", "Clean breakout")),
                closedAtMillis = 1000L
            ),
            TradeJournalEntity(
                symbol = "BEL", direction = "LONG", entryPrice = 100.0, stopLoss = 90.0, exitPrice = 90.0,
                quantity = 10, setupTag = "Telegram Signal", marketRegime = "CAUTION",
                notes = JournalAnalyticsEngine.attachSource("Alpha Calls", JournalAnalyticsEngine.attachTag("FOMO", "Chased, gap")),
                closedAtMillis = 2000L
            )
        )
        val card = JournalAnalyticsEngine.computeSourceScorecard(trades)
        assertEquals(2, card.size)
        assertEquals("SwingPulse Desk • EOD", card[0].sourceName)
        assertEquals(100.0, card[0].winRatePct, 0.01)
        assertEquals("Alpha Calls", card[1].sourceName)
        assertEquals(-100.0, card[1].totalPnl, 0.01)

        val csv = JournalAnalyticsEngine.exportToCsv(trades)
        assertTrue(csv.startsWith("Symbol,Direction,Entry,StopLoss,Exit,Qty,Status,Setup,Source,ExecTag"))
        assertTrue(csv.contains("\"SwingPulse Desk • EOD\""))
        assertTrue(csv.contains("\"Chased, gap\""))
        assertEquals("Alpha Calls", JournalAnalyticsEngine.extractSource(trades[1].notes))
        assertEquals("Chased, gap", JournalAnalyticsEngine.stripTag(trades[1].notes))
    }
}
