package com.example

import com.example.data.local.AppPreferences
import com.example.data.local.FnoBias
import com.example.data.local.FnoSnapshot
import com.example.data.local.OptionStrikeRow
import com.example.data.model.AuditVerdict
import com.example.data.model.MarketBreadthSnapshot
import com.example.data.model.MarketRegime
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.data.model.StockItem
import com.example.data.model.StockStage
import com.example.data.remote.AppSignalGenerator
import com.example.data.remote.AutonomousTelegramJobService
import com.example.data.remote.FnoSignalGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutonomousNseScannerTest {

    private val riskOnBreadth = MarketBreadthSnapshot(
        market = MarketUniverse.NSE,
        asOfLabel = "LIVE",
        isLiveData = true,
        healthScore = 76,
        regime = MarketRegime.RISK_ON,
        indices = emptyList(),
        pctAbove20Ema = 72,
        pctAbove50Ema = 68,
        pctAbove200Ema = 75,
        advances = 40,
        declines = 10,
        new52wHighs = 12,
        new52wLows = 1,
        distributionDays = 1,
        stage1Pct = 15,
        stage2Pct = 62,
        stage3Pct = 15,
        stage4Pct = 8,
        up4PctToday = 9,
        down4PctToday = 1,
        breadthHistory = listOf(65f, 68f, 72f, 76f)
    )

    private fun leaderStock(
        symbol: String = "HAL",
        price: Double = 4520.0,
        pivot: Double = 4500.0,
        stop: Double = 4320.0,
        target: Double = 4950.0,
        volumeRatio: Double = 1.6,
        rsi14: Double = 60.0
    ) = StockItem(
        symbol = symbol,
        name = "$symbol Corp",
        sector = "Defence",
        industry = "Aerospace",
        market = MarketUniverse.NSE,
        price = price,
        changePct = 1.4,
        volumeRatio = volumeRatio,
        avgTurnoverCr = 850.0,
        rsRating = 90,
        momentumRank = 88,
        seiScore = 84,
        stage = StockStage.STAGE_2,
        distanceFrom52wHighPct = -3.0,
        ema20 = 4440.0,
        ema50 = 4280.0,
        ema200 = 3900.0,
        rsi14 = rsi14,
        macdHistogram = 14.0,
        pivotPrice = pivot,
        stopLossSuggestion = stop,
        targetSuggestion = target,
        patterns = listOf("VCP", "Pocket Pivot"),
        epsGrowthYoY = 28.0,
        salesGrowthYoY = 22.0,
        return1W = 3.2,
        return1M = 9.5,
        return3M = 21.0,
        return6M = 34.0,
        return1Y = 58.0,
        pillarTrend = 92,
        pillarMomentum = 86,
        pillarVolume = 84,
        pillarStructure = 88,
        pillarFundamentals = 82,
        quarterlyMetrics = emptyList(),
        candles = emptyList(),
        isLiveData = true,
        lastUpdatedLabel = "LIVE"
    )

    @Test
    fun preferencesAutoEnableNseAndFnoByDefaultAndScheduleWithoutTelegram() {
        val defaults = AppPreferences()
        assertTrue(defaults.autoGenerateSignals)
        assertTrue(defaults.autoGenerateFnoSignals)
        assertFalse(defaults.hasTelegramToken)
        assertTrue(AutonomousTelegramJobService.shouldSchedule(defaults))

        val allOff = defaults.copy(
            autoGenerateSignals = false,
            autoGenerateFnoSignals = false,
            autonomousBackgroundSync = false,
            telegramBotToken = ""
        )
        assertFalse(AutonomousTelegramJobService.shouldSchedule(allOff))

        val tgOnly = allOff.copy(
            autonomousBackgroundSync = true,
            telegramBotToken = "123:abc"
        )
        assertTrue(AutonomousTelegramJobService.shouldSchedule(tgOnly))
    }

    @Test
    fun highConvictionAutoScanFiltersChasedLightVolumeAndOverboughtStocks() {
        val clean = leaderStock(symbol = "CLEAN", price = 4530.0, pivot = 4500.0, volumeRatio = 1.6, rsi14 = 60.0)
        val chased = leaderStock(symbol = "CHASED", price = 4720.0, pivot = 4500.0, volumeRatio = 1.8, rsi14 = 64.0) // +4.9%
        val tooExtended = leaderStock(symbol = "WAYUP", price = 4850.0, pivot = 4500.0, volumeRatio = 2.0, rsi14 = 66.0) // +7.8%
        val lightVol = leaderStock(symbol = "LOWVOL", price = 4510.0, pivot = 4500.0, volumeRatio = 0.65, rsi14 = 58.0)
        val overbought = leaderStock(symbol = "OB", price = 4510.0, pivot = 4500.0, volumeRatio = 1.5, rsi14 = 81.0)
        val broken = leaderStock(symbol = "BROKEN", price = 4300.0, pivot = 4500.0, stop = 4320.0)

        val autoResults = AppSignalGenerator.buildCompleteCandidates(
            stocks = listOf(clean, chased, tooExtended, lightVol, overbought, broken),
            market = MarketUniverse.NSE,
            riskProfile = RiskProfile(accountCapital = 500_000.0, maxRiskPctPerTrade = 1.0, minRewardRiskRatio = 2.0),
            maxCount = 10,
            breadthOverride = riskOnBreadth,
            highConvictionOnly = true
        )
        assertEquals(listOf("CLEAN"), autoResults.map { it.stock.symbol })
        assertEquals(AuditVerdict.PASS, autoResults.first().verdict)

        // Manual scan still drops broken/way-extended (>6%) setups but lets user inspect CAUTION setups.
        val manualResults = AppSignalGenerator.buildCompleteCandidates(
            stocks = listOf(clean, chased, tooExtended, broken),
            market = MarketUniverse.NSE,
            riskProfile = RiskProfile(accountCapital = 500_000.0, maxRiskPctPerTrade = 1.0, minRewardRiskRatio = 2.0),
            maxCount = 10,
            breadthOverride = riskOnBreadth,
            highConvictionOnly = false
        )
        val manualSymbols = manualResults.map { it.stock.symbol }
        assertTrue("CLEAN" in manualSymbols)
        assertTrue("CHASED" in manualSymbols)
        assertFalse("WAYUP" in manualSymbols)
        assertFalse("BROKEN" in manualSymbols)
        assertEquals(AuditVerdict.CAUTION, manualResults.first { it.stock.symbol == "CHASED" }.verdict)
    }

    @Test
    fun highConvictionFnoAutoScanSuppressesThetaPinNoise() {
        val pinSnap = FnoSnapshot(
            symbol = "BANKNIFTY",
            market = MarketUniverse.NSE,
            spotPrice = 52000.0,
            lotSize = 30,
            expiryLabel = "Weekly • Tue",
            pcr = 1.0,
            bias = FnoBias.NEUTRAL,
            maxPain = 52000.0,
            callWall = 52500.0,
            putWall = 51500.0,
            ivRank = 42,
            futuresBasisPct = 0.0,
            buildupLabel = "Balanced Flow",
            strikes = listOf(
                OptionStrikeRow(51500.0, false, 30f, 34f, 520.0, 120.0, 14.0, 15.6),
                OptionStrikeRow(52000.0, true, 50f, 50f, 260.0, 260.0, 14.0, 15.4),
                OptionStrikeRow(52500.0, false, 34f, 30f, 120.0, 520.0, 14.0, 15.2)
            ),
            asOfLabel = "LIVE NSE",
            isLiveData = true
        )

        val autoFno = FnoSignalGenerator.buildFnoCandidates(
            snapshots = listOf(pinSnap),
            market = MarketUniverse.NSE,
            riskProfile = RiskProfile(accountCapital = 500_000.0, maxRiskPctPerTrade = 2.0),
            maxCount = 4,
            highConvictionOnly = true
        )
        assertTrue("Expected THETA_PIN to be suppressed in highConvictionOnly mode", autoFno.isEmpty())
    }
}
