package com.example

import com.example.data.local.ConvictionGrade
import com.example.data.local.FnoCatalog
import com.example.data.local.FnoStrategy
import com.example.data.local.HeatStatus
import com.example.data.local.MarketCatalog
import com.example.data.local.PreferencesRepository
import com.example.data.local.ProTradeDesk
import com.example.data.model.MarketRegime
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.data.model.TradeJournalEntity
import com.example.data.remote.MarketLensQueryEngine
import com.example.data.remote.SavedScreenerQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProDeskAndFnoTest {

    @Test
    fun `MarketLensQueryEngine supports NOT, parentheses, and arithmetic ratios`() {
        val hal = MarketCatalog.findStock("HAL")!!
        val valid1 = MarketLensQueryEngine.validate("RS >= 80 AND NOT (DE > 0.6 OR PE > 90)")
        assertTrue(valid1.error ?: "", valid1.isValid)

        val valid2 = MarketLensQueryEngine.validate("(PRICE - EMA50) / EMA50 >= -0.20 AND PRICE / EMA200 > 0.9")
        assertTrue(valid2.error ?: "", valid2.isValid)
        assertTrue(MarketLensQueryEngine.matches(hal, "(PRICE - EMA50) / EMA50 >= -0.20 AND PRICE / EMA200 > 0.9"))

        // Unmatched paren fails validation cleanly
        assertFalse(MarketLensQueryEngine.validate("RS >= 80 AND (PE < 50").isValid)
        // Bare '!' fails with helpful hint
        assertFalse(MarketLensQueryEngine.validate("!DE > 1").isValid)
    }

    @Test
    fun `SavedScreenerQuery encode and decode round-trips cleanly`() {
        val input = listOf(
            SavedScreenerQuery("Clean VCP", "RS >= 80 AND NOT (DE > 0.5)"),
            SavedScreenerQuery("Ratio Pullback", "PRICE / EMA50 <= 1.05")
        )
        val encoded = PreferencesRepository.encodeSavedScreens(input)
        val decoded = PreferencesRepository.decodeSavedScreens(encoded)
        assertEquals(input, decoded)
    }

    @Test
    fun `ProTradeDesk calculates real portfolio heat for open LONG and SHORT trades`() {
        val profile = RiskProfile(accountCapital = 1_000_000.0, maxOpenRiskPct = 5.0)
        val trades = listOf(
            TradeJournalEntity(
                symbol = "HAL", direction = "LONG", entryPrice = 4700.0, stopLoss = 4500.0,
                exitPrice = null, quantity = 100, setupTag = "VCP", marketRegime = "RISK_ON", notes = ""
            ), // risk = 20,000 (2%)
            TradeJournalEntity(
                symbol = "BEL", direction = "SHORT", entryPrice = 300.0, stopLoss = 320.0,
                exitPrice = null, quantity = 1000, setupTag = "BD", marketRegime = "CAUTION", notes = ""
            ), // risk = 20,000 (2%)
            TradeJournalEntity(
                symbol = "CLOSED", direction = "LONG", entryPrice = 100.0, stopLoss = 90.0,
                exitPrice = 120.0, quantity = 500, setupTag = "EP", marketRegime = "RISK_ON", notes = ""
            ) // closed -> ignored
        )
        val heat = ProTradeDesk.calculatePortfolioHeat(trades, profile)
        assertEquals(2, heat.openTradesCount)
        assertEquals(40_000.0, heat.openRiskAmount, 0.01)
        assertEquals(4.0, heat.openRiskPct, 0.01)
        assertEquals(1.0, heat.remainingBudgetPct, 0.01)
        assertEquals(HeatStatus.ELEVATED, heat.status)
    }

    @Test
    fun `ProTradeDesk downgrades conviction grade when market turns RISK_OFF`() {
        val hal = MarketCatalog.findStock("HAL")!!
        val profile = RiskProfile()
        val riskOnBreadth = MarketCatalog.breadthSnapshot(MarketUniverse.NSE).copy(regime = MarketRegime.RISK_ON, healthScore = 76)
        val riskOffBreadth = riskOnBreadth.copy(regime = MarketRegime.RISK_OFF, healthScore = 24)

        val onConv = ProTradeDesk.evaluateConviction(hal, riskOnBreadth, profile)
        val offConv = ProTradeDesk.evaluateConviction(hal, riskOffBreadth, profile)
        assertTrue(onConv.totalScore > offConv.totalScore)
        assertTrue(offConv.grade != ConvictionGrade.A_PLUS)
    }

    @Test
    fun `FnoCatalog computes accurate Buy Call and Bull Call Spread payoffs`() {
        val buyCall = FnoCatalog.calculatePayoff(
            strategy = FnoStrategy.BUY_CALL,
            spot = 24865.0, strike = 24850.0, premium = 140.0,
            lots = 1, lotSize = 75, stopLossPct = 30.0, currency = "₹"
        )
        assertEquals(24990.0, buyCall.breakeven, 0.01)
        assertEquals(10_500.0, buyCall.capitalOrMargin, 0.01)
        assertEquals(3_150.0, buyCall.riskAmountAtStop, 0.01)
        assertEquals("Unlimited", buyCall.maxProfitLabel)

        val spread = FnoCatalog.calculatePayoff(
            strategy = FnoStrategy.BULL_CALL_SPREAD,
            spot = 24865.0, strike = 24850.0, premium = 140.0,
            lots = 1, lotSize = 75, stopLossPct = 40.0, currency = "₹"
        )
        assertTrue(spread.capitalOrMargin < buyCall.capitalOrMargin)
        assertFalse(spread.maxProfitLabel == "Unlimited")
        assertTrue(spread.points.size >= 20)
    }

    @Test
    fun `MarketCatalog exposes split Intraday EP and Delayed EP scanners plus Thematic RRG`() {
        assertTrue(MarketCatalog.allPatternTags.contains("Intraday EP"))
        assertTrue(MarketCatalog.allPatternTags.contains("Delayed EP"))
        val nseThemes = ProTradeDesk.themes(MarketUniverse.NSE)
        assertTrue(nseThemes.isNotEmpty())
        assertTrue(nseThemes.all { it.weeksInQuadrant > 0 })
        val riskOnOdds = ProTradeDesk.setupOddsFor(MarketRegime.RISK_ON)
        val riskOffOdds = ProTradeDesk.setupOddsFor(MarketRegime.RISK_OFF)
        assertTrue(riskOnOdds.first().winRatePct > riskOffOdds.first().winRatePct)
    }

    @Test
    fun `DualScoreReport separates Trade Score timing from Invest Score fundamentals`() {
        val base = MarketCatalog.findStock("HAL")!!
        val profile = RiskProfile()
        val riskOn = MarketCatalog.breadthSnapshot(MarketUniverse.NSE).copy(regime = MarketRegime.RISK_ON, healthScore = 76)
        val riskOff = riskOn.copy(regime = MarketRegime.RISK_OFF, healthScore = 22)

        // Switching market regime changes Trade Score, NOT underlying business Invest Score
        val onReport = ProTradeDesk.evaluateDualScores(base, riskOn, profile)
        val offReport = ProTradeDesk.evaluateDualScores(base, riskOff, profile)
        assertTrue(onReport.tradeScore > offReport.tradeScore)
        assertEquals(onReport.investScore, offReport.investScore)

        // High-ROE, low-debt, cheap P/E Stage 1 stock => LONG-TERM COMPOUNDER (Invest >> Trade)
        val compounder = base.copy(
            stage = com.example.data.model.StockStage.STAGE_1,
            price = base.ema50 * 0.94,
            rsRating = 55,
            volumeRatio = 0.8,
            peRatio = 18.0,
            pbRatio = 3.2,
            roePct = 24.0,
            debtToEquity = 0.1,
            epsGrowthYoY = 26.0,
            salesGrowthYoY = 18.0,
            promoterHoldingPct = 62.0,
            dividendYieldPct = 2.1
        )
        val compReport = ProTradeDesk.evaluateDualScores(compounder, riskOn, profile)
        assertTrue("Expected Invest (${compReport.investScore}) > Trade (${compReport.tradeScore})", compReport.investScore > compReport.tradeScore + 20)
        assertEquals("LONG-TERM COMPOUNDER", compReport.archetypeTag)
    }
}
