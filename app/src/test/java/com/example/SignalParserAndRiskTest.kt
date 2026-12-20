package com.example

import com.example.data.local.MarketCatalog
import com.example.data.model.AuditVerdict
import com.example.data.model.MarketRegime
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.data.model.SignalDirection
import com.example.data.remote.MarketDataService
import com.example.data.remote.SignalParser
import com.example.data.remote.TelegramClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalParserAndRiskTest {

    private val defaultProfile = RiskProfile(
        accountCapital = 500_000.0,
        maxRiskPctPerTrade = 1.0, // 5,000 max risk
        maxOpenRiskPct = 6.0,
        minRewardRiskRatio = 2.0,
        maxSinglePositionPct = 20.0, // 100,000 max pos value
        currencySymbol = "₹"
    )

    @Test
    fun `parses well-formed LONG swing signal and passes audit`() {
        val msg = "Breakout Alert #HAL\nBUY HAL @ 4695\nSL: 4480\nTP1: 5150\nTP2: 5380\nTimeframe: Swing"
        assertTrue(SignalParser.looksLikeTradingSignal(msg))
        val parsed = SignalParser.parse(msg)
        assertEquals("HAL", parsed.symbol)
        assertEquals(SignalDirection.LONG, parsed.direction)
        assertEquals(4695.0, parsed.entryPrice, 0.01)
        assertEquals(4480.0, parsed.stopLoss, 0.01)
        assertEquals(5150.0, parsed.target1, 0.01)
        assertEquals(5380.0, parsed.target2, 0.01)
        assertEquals("SWING", parsed.timeframe)

        val audit = SignalParser.computeQuantRisk(
            rawMessage = msg,
            parsed = parsed,
            riskProfile = defaultProfile,
            breadth = MarketCatalog.breadthSnapshot(MarketUniverse.NSE),
            matchedStock = MarketCatalog.findStock("HAL")
        )
        assertEquals(AuditVerdict.PASS, audit.verdict)
        assertTrue("Expected score >= 75, got ${audit.score}", audit.score >= 75)
        assertTrue("Expected R:R >= 2.0, got ${audit.riskRewardRatio}", audit.riskRewardRatio >= 2.0)
        assertTrue("Recommended qty should be positive", audit.recommendedQty > 0)
        assertTrue("Position value must honor 20% cap", audit.positionValue <= 100_000.0 + 1.0)
    }

    @Test
    fun `rejects hype scam signal with missing stop loss`() {
        val msg = "URGENT JACKPOT!! BUY XYZ NOW AT 520!! 100% GUARANTEED MULTIBAGGER ALL IN!! Target 900!!"
        val parsed = SignalParser.parse(msg)
        val audit = SignalParser.computeQuantRisk(
            rawMessage = msg,
            parsed = parsed,
            riskProfile = defaultProfile,
            breadth = MarketCatalog.breadthSnapshot(MarketUniverse.NSE),
            matchedStock = null
        )
        assertEquals(AuditVerdict.REJECT, audit.verdict)
        assertTrue(audit.redFlags.any { it.contains("Stop-Loss", ignoreCase = true) })
        assertTrue(audit.redFlags.any { it.contains("HYPE", ignoreCase = true) || it.contains("FOMO", ignoreCase = true) })
    }

    @Test
    fun `rejects SHORT signal with stop loss below entry geometry error`() {
        val msg = "SELL #SBIN\nEntry: 825\nSL: 810\nTGT: 790\nIntraday breakdown"
        val parsed = SignalParser.parse(msg)
        assertEquals(SignalDirection.SHORT, parsed.direction)
        val audit = SignalParser.computeQuantRisk(
            rawMessage = msg,
            parsed = parsed,
            riskProfile = defaultProfile,
            breadth = MarketCatalog.breadthSnapshot(MarketUniverse.NSE),
            matchedStock = MarketCatalog.findStock("SBIN")
        )
        assertEquals(AuditVerdict.REJECT, audit.verdict)
        assertTrue(audit.redFlags.any { it.contains("Invalid geometry", ignoreCase = true) })
    }

    @Test
    fun `caution regime reduces recommended position size versus risk-on`() {
        val msg = "LONG #NVDA\nEntry: 143.0\nSL: 135.0\nTP1: 162.0"
        val parsed = SignalParser.parse(msg)
        val riskOn = MarketCatalog.breadthSnapshot(MarketUniverse.NSE).copy(regime = MarketRegime.RISK_ON)
        val caution = MarketCatalog.breadthSnapshot(MarketUniverse.US).copy(regime = MarketRegime.CAUTION)
        val usProfile = defaultProfile.copy(accountCapital = 100_000.0, maxSinglePositionPct = 100.0, currencySymbol = "$")

        val auditOn = SignalParser.computeQuantRisk(msg, parsed, usProfile, riskOn, null)
        val auditCaution = SignalParser.computeQuantRisk(msg, parsed, usProfile, caution, null)
        assertTrue(auditCaution.recommendedQty < auditOn.recommendedQty)
    }

    @Test
    fun `validates telegram bot token format accurately`() {
        assertTrue(TelegramClient.isValidTokenFormat("123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw"))
        assertFalse(TelegramClient.isValidTokenFormat("not_a_token"))
        assertFalse(TelegramClient.isValidTokenFormat("123:short"))
        assertFalse(TelegramClient.isValidTokenFormat(""))
    }

    @Test
    fun `parses Yahoo Finance chart JSON into real LiveSeries candles`() {
        val sampleJson = """
            {
              "chart": {
                "result": [{
                  "meta": {
                    "regularMarketPrice": 4725.5,
                    "chartPreviousClose": 4600.0,
                    "fiftyTwoWeekHigh": 4900.0,
                    "fiftyTwoWeekLow": 2800.0
                  },
                  "indicators": {
                    "quote": [{
                      "open": [4610.0, 4680.0],
                      "high": [4695.0, 4740.0],
                      "low": [4590.0, 4670.0],
                      "close": [4680.0, 4725.5],
                      "volume": [1250000, 1980000]
                    }]
                  }
                }]
              }
            }
        """.trimIndent()
        val series = MarketDataService.parseYahooChartJson("HAL.NS", sampleJson)
        assertNotNull(series)
        assertEquals(4725.5, series!!.price, 0.01)
        assertEquals(2, series.candles.size)
        assertTrue("Change % should be positive", series.changePct > 2.5)
    }
}
