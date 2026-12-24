package com.example

import com.example.data.local.ApexOptionsEngine
import com.example.data.local.ApexRegime
import com.example.data.local.FnoBias
import com.example.data.local.FnoCatalog
import com.example.data.local.FnoSnapshot
import com.example.data.local.FnoStrategy
import com.example.data.local.OptionStrikeRow
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.data.remote.FnoSignalGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApexOptionsEngineTest {

    private fun sampleSnapshot(
        symbol: String = "NIFTY",
        spot: Double = 24850.0,
        pcr: Double = 1.25,
        bias: FnoBias = FnoBias.BULLISH,
        maxPain: Double = 24850.0,
        callWall: Double = 25300.0,
        putWall: Double = 24600.0,
        ivRank: Int = 42,
        expiryLabel: String = "Weekly • Tue",
        buildup: String = "Long Buildup",
        basisPct: Double = 0.32,
        strikes: List<OptionStrikeRow> = listOf(
            OptionStrikeRow(24600.0, false, 18f, 66f, 320.0, 52.0, 14.0, 13.5),
            OptionStrikeRow(24700.0, false, 24f, 58f, 240.0, 74.0, 14.2, 13.8),
            OptionStrikeRow(24850.0, true, 38f, 56f, 132.0, 126.0, 14.4, 14.1),
            OptionStrikeRow(25000.0, false, 52f, 34f, 66.0, 212.0, 14.5, 13.9),
            OptionStrikeRow(25300.0, false, 78f, 12f, 18.0, 445.0, 14.6, 13.8)
        )
    ) = FnoSnapshot(
        symbol = symbol,
        market = MarketUniverse.NSE,
        spotPrice = spot,
        lotSize = 65,
        expiryLabel = expiryLabel,
        pcr = pcr,
        bias = bias,
        maxPain = maxPain,
        callWall = callWall,
        putWall = putWall,
        ivRank = ivRank,
        futuresBasisPct = basisPct,
        buildupLabel = buildup,
        strikes = strikes,
        asOfLabel = "LIVE NSE",
        isLiveData = true
    )

    @Test
    fun bullishElevatedIvWeeklySelectsBullCallSpread() {
        val snap = sampleSnapshot(ivRank = 42, expiryLabel = "Weekly • Tue")
        val apex = ApexOptionsEngine.analyze(snap)
        assertTrue("Expected positive OPI, got ${apex.opiScore}", apex.opiScore >= 20)
        assertTrue(apex.isBullish)
        assertEquals(FnoStrategy.BULL_CALL_SPREAD, apex.recommendedStrategy)
        assertTrue(apex.compactBadge.contains("BCS"))
        assertTrue(apex.edgeReasons.isNotEmpty())
    }

    @Test
    fun bearishHighSkewSelectsBearPutSpreadAndBuildsValidCandidate() {
        val bearishStrikes = listOf(
            OptionStrikeRow(24300.0, false, 14f, 40f, 580.0, 42.0, 14.0, 18.8),
            OptionStrikeRow(24600.0, false, 32f, 28f, 330.0, 76.0, 14.1, 18.2),
            OptionStrikeRow(24850.0, true, 64f, 30f, 120.0, 142.0, 14.2, 17.5),
            OptionStrikeRow(25000.0, false, 78f, 18f, 62.0, 232.0, 13.8, 17.0),
            OptionStrikeRow(25200.0, false, 92f, 10f, 24.0, 392.0, 13.5, 16.5)
        )
        val snap = sampleSnapshot(
            pcr = 0.68,
            bias = FnoBias.BEARISH,
            callWall = 25000.0,
            putWall = 24300.0,
            ivRank = 46,
            buildup = "Short Buildup",
            basisPct = -0.25,
            strikes = bearishStrikes
        )
        val apex = ApexOptionsEngine.analyze(snap)
        assertTrue("Expected negative OPI, got ${apex.opiScore}", apex.opiScore <= -20)
        assertTrue(apex.isBearish)
        assertEquals(FnoStrategy.BEAR_PUT_SPREAD, apex.recommendedStrategy)
        assertTrue(apex.ivSkewPct > 3.0)

        val candidates = FnoSignalGenerator.buildFnoCandidates(
            snapshots = listOf(snap),
            market = MarketUniverse.NSE,
            riskProfile = RiskProfile(accountCapital = 500_000.0, maxRiskPctPerTrade = 2.0),
            maxCount = 2
        )
        assertEquals(1, candidates.size)
        val c = candidates.first()
        assertEquals(FnoStrategy.BEAR_PUT_SPREAD, c.strategy)
        assertTrue(c.contractSymbol.contains("P SPD"))
        assertTrue(c.entryPrice > c.stopLoss)
        assertTrue(c.target1 > c.entryPrice)
        assertTrue(c.alignment.contains("OPI "))
    }

    @Test
    fun lowIvStrongHeadroomAllowsNakedOptionBuy() {
        val snap = sampleSnapshot(
            spot = 24750.0,
            callWall = 25400.0,
            putWall = 24600.0,
            ivRank = 22,
            expiryLabel = "Monthly • Tue"
        )
        val apex = ApexOptionsEngine.analyze(snap)
        assertTrue(apex.isBullish)
        assertTrue(apex.headroomRatio >= 1.15)
        assertEquals(FnoStrategy.BUY_CALL, apex.recommendedStrategy)
        assertEquals(ApexRegime.VOL_EXPANSION, apex.regime)
    }

    @Test
    fun maxPainBalancedChainFlagsThetaPinNotActionable() {
        val balancedStrikes = listOf(
            OptionStrikeRow(24600.0, false, 30f, 34f, 300.0, 60.0, 14.0, 15.8),
            OptionStrikeRow(24850.0, true, 50f, 50f, 130.0, 130.0, 14.0, 15.6),
            OptionStrikeRow(25100.0, false, 34f, 30f, 60.0, 300.0, 14.0, 15.4)
        )
        val snap = sampleSnapshot(
            spot = 24850.0,
            pcr = 1.0,
            bias = FnoBias.NEUTRAL,
            maxPain = 24850.0,
            callWall = 25100.0,
            putWall = 24600.0,
            buildup = "Balanced Flow",
            basisPct = 0.0,
            strikes = balancedStrikes
        )
        val apex = ApexOptionsEngine.analyze(snap)
        assertEquals(ApexRegime.THETA_PIN, apex.regime)
        assertFalse(apex.isActionable)
    }

    @Test
    fun bearPutSpreadPayoffCapsLossAtNetDebit() {
        val payoff = FnoCatalog.calculatePayoff(
            strategy = FnoStrategy.BEAR_PUT_SPREAD,
            spot = 24850.0,
            strike = 24850.0,
            premium = 140.0,
            lots = 1,
            lotSize = 65,
            stopLossPct = 35.0,
            currency = "₹"
        )
        assertTrue(payoff.breakeven < 24850.0)
        assertTrue(payoff.points.first().pnl > payoff.points.last().pnl)
        assertTrue(payoff.capitalOrMargin > 0.0)
    }
}
