package com.example

import com.example.data.model.AuditVerdict
import com.example.data.model.TelegramSignalEntity
import com.example.data.remote.MultiAgentSignalDesk
import com.example.data.remote.TelegramClient
import com.example.data.remote.TgMessage
import com.example.data.remote.TgPhotoSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiAgentDeskTest {

    @Test
    fun botUrlsNormalizeTokenWithoutDoublePrefixOrEncodedColon() {
        val raw = "  bot123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw \n"
        assertEquals(
            "https://api.telegram.org/bot123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw/getMe",
            TelegramClient.botMethodUrl(raw, "getMe")
        )
        assertEquals(
            "https://api.telegram.org/file/bot123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw/documents/report.pdf",
            TelegramClient.botFileUrl(raw, "/documents/report.pdf")
        )
    }

    @Test
    fun bestPhotoPicksLargestWithinSafetyLimit() {
        val msg = TgMessage(
            messageId = 7L,
            photo = listOf(
                TgPhotoSize("small", 320, 240, 12_000L),
                TgPhotoSize("medium", 1280, 720, 250_000L),
                TgPhotoSize("too_big", 4000, 3000, 25_000_000L)
            )
        )
        assertEquals("medium", msg.bestPhotoUnder()?.fileId)
    }

    @Test
    fun attachmentClassifierAcceptsSupportedFormatsAndRejectsBinaries() {
        assertEquals("application/pdf", MultiAgentSignalDesk.inferMimeType("calls.pdf", "application/octet-stream"))
        assertEquals("text/csv", MultiAgentSignalDesk.inferMimeType("watchlist.csv", null))
        assertTrue(MultiAgentSignalDesk.isSupportedAttachment("calls.pdf", null))
        assertTrue(MultiAgentSignalDesk.isSupportedAttachment("chart.png", "image/png"))
        assertTrue(MultiAgentSignalDesk.isTextLikeAttachment("levels.csv", "text/csv"))
        assertFalse(MultiAgentSignalDesk.isTextLikeAttachment("calls.pdf", "application/pdf"))
        assertFalse(MultiAgentSignalDesk.isSupportedAttachment("malware.exe", "application/octet-stream"))
    }

    @Test
    fun fallbackExtractorParsesMultipleBlocksFromTextFile() {
        val doc = """
            BUY #HAL
            Entry: 4695
            SL: 4480
            TP1: 5150

            LONG #NVDA
            Entry: 143.00
            SL: 135.00
            TP1: 162.00
        """.trimIndent()
        val signals = MultiAgentSignalDesk.fallbackExtractSignals(doc)
        assertEquals(2, signals.size)
        assertEquals("HAL", signals[0].symbol)
        assertEquals("NVDA", signals[1].symbol)
    }

    @Test
    fun buildAgentTraceIncludesAllFourAgents() {
        val trace = MultiAgentSignalDesk.buildAgentTrace(
            readerNote = "AI File",
            analystMatched = true,
            riskScore = 84,
            verdict = AuditVerdict.PASS,
            aiUsed = true
        )
        assertTrue(trace.contains("A1 Reader(AI File)"))
        assertTrue(trace.contains("A2 Analyst(Matched)"))
        assertTrue(trace.contains("A3 Risk(84/100 AI)"))
        assertTrue(trace.contains("A4 Cmd(PASS)"))
    }

    @Test
    fun networkPolicyRespectsWifiOnlyAndMobileDataAllowance() {
        assertFalse(MultiAgentSignalDesk.shouldDownloadAttachmentsOnNetwork(allowAttachments = false, wifiOnly = false, isUnmeteredNetwork = true))
        assertFalse(MultiAgentSignalDesk.shouldDownloadAttachmentsOnNetwork(allowAttachments = true, wifiOnly = true, isUnmeteredNetwork = false))
        assertTrue(MultiAgentSignalDesk.shouldDownloadAttachmentsOnNetwork(allowAttachments = true, wifiOnly = true, isUnmeteredNetwork = true))
        assertTrue(MultiAgentSignalDesk.shouldDownloadAttachmentsOnNetwork(allowAttachments = true, wifiOnly = false, isUnmeteredNetwork = false))
    }

    @Test
    fun fallbackExtractorIgnoresFundamentalResearchPostAndVision2029Chunk() {
        val research = """
            TINNA RUBBER – INDIA'S WASTE TYRE RECYCLING OPPORTUNITY

            1. INDUSTRY OVERVIEW
            - India recycled approximately 3 million tonnes of waste tyres in FY24.

            5. MANAGEMENT GUIDANCE

            VISION 2029
            - Revenue target: ₹1,000 Cr by FY29.
            - Revenue CAGR target: Above 25%.
            - Profit CAGR target: Above 33%.
            - EBITDA margin target: Above 18%.

            7. KEY RISKS & CHALLENGES
            - Heavy capex requirements ahead.
        """.trimIndent()

        val extracted = MultiAgentSignalDesk.fallbackExtractSignals(research)
        assertTrue("Expected zero extracted signals from fundamental research post, got $extracted", extracted.isEmpty())
    }

    @Test
    fun formatAiFailureReasonCategorizesCausesAndRedactsTokens() {
        val appCheckErr = IllegalStateException("HTTP 403 App Check token is invalid.")
        assertEquals(
            "App Check 403: recaptcha_site_key missing in release build",
            MultiAgentSignalDesk.formatAiFailureReason(appCheckErr, appCheckHint = "recaptcha_site_key missing in release build")
        )

        val dnsErr = java.net.UnknownHostException("Unable to resolve host firebasevertexai.googleapis.com")
        assertEquals("no network / DNS error", MultiAgentSignalDesk.formatAiFailureReason(dnsErr, appCheckHint = null))

        val quotaErr = RuntimeException("429 RESOURCE_EXHAUSTED: quota exceeded")
        assertEquals("rate limit / quota (429)", MultiAgentSignalDesk.formatAiFailureReason(quotaErr, appCheckHint = null))

        val emptyErr = IllegalStateException("Empty AI response from extractor model")
        assertEquals("empty AI response", MultiAgentSignalDesk.formatAiFailureReason(emptyErr, appCheckHint = null))

        val leakErr = RuntimeException("Bad request with key AIzaSyFAKEKEY1234567890")
        val formatted = MultiAgentSignalDesk.formatAiFailureReason(leakErr, appCheckHint = null)
        assertFalse(formatted.contains("AIzaSyFAKEKEY"))
        assertTrue(formatted.contains("[redacted]"))
    }

    @Test
    fun formatSignalForShareIncludesAllKeyDetailsAndRawMessage() {
        val signal = TelegramSignalEntity(
            id = 42L,
            telegramUpdateId = 0L,
            sourceChat = "SwingPulse Desk • LIVE",
            rawMessage = "LTP: ₹3235.00\nLevels: Entry ₹3265.00 | SL ₹3080.00 | TP1 ₹3672.00",
            receivedAtMillis = 1_766_340_000_000L,
            symbol = "TRENT",
            direction = "LONG",
            entryPrice = 3265.0,
            stopLoss = 3080.0,
            target1 = 3672.0,
            target2 = 3820.0,
            timeframe = "SWING",
            riskRewardRatio = 2.2,
            recommendedQty = 27,
            estimatedRiskAmount = 4995.0,
            riskPctOfCapital = 1.0,
            verdict = "PASS",
            auditScore = 82,
            redFlags = "High valuation",
            auditSummary = "Tight base breakout setup.",
            marketAlignment = "NSE Risk-On | A1 Reader(Desk Scan LIVE) -> A4 Cmd(PASS)",
            isAiAudited = false,
            isRead = false,
            alertSent = true
        )
        val text = MultiAgentSignalDesk.formatSignalForShare(signal, "₹")
        assertTrue(text.contains("LONG TRENT (SWING)"))
        assertTrue(text.contains("PASS (82/100)"))
        assertTrue(text.contains("Entry: ₹3265.00"))
        assertTrue(text.contains("SL: ₹3080.00"))
        assertTrue(text.contains("TP1: ₹3672.00"))
        assertTrue(text.contains("Qty 27"))
        assertTrue(text.contains("High valuation"))
        assertTrue(text.contains("LTP: ₹3235.00"))
    }

    @Test
    fun transientVsFatalTelegramErrorsAreClassifiedProperly() {
        assertTrue(MultiAgentSignalDesk.isTransientTelegramError(java.net.UnknownHostException("api.telegram.org")))
        assertTrue(MultiAgentSignalDesk.isTransientTelegramError(java.net.SocketTimeoutException("timeout")))
        assertTrue(MultiAgentSignalDesk.isTransientTelegramErrorMessage("Conflict: terminated by other getUpdates request"))
        assertTrue(MultiAgentSignalDesk.isTransientTelegramErrorMessage("Rate limited by Telegram (HTTP 429)"))
        assertFalse(MultiAgentSignalDesk.isFatalTelegramErrorMessage("Conflict: terminated by other getUpdates request"))
        assertFalse(MultiAgentSignalDesk.isFatalTelegramErrorMessage("Timed out reaching api.telegram.org"))

        assertTrue(MultiAgentSignalDesk.isFatalTelegramErrorMessage("Invalid or revoked Bot Token (HTTP 401)"))
        assertTrue(MultiAgentSignalDesk.isFatalTelegramErrorMessage("Bot Token not found (HTTP 404)"))
        assertTrue(MultiAgentSignalDesk.isFatalTelegramErrorMessage("Conflict (HTTP 409): a webhook is active on this bot."))
    }

    @Test
    fun signalDeduperFindsDuplicatesAndKeepsBestCopy() {
        val now = System.currentTimeMillis()
        val base = TelegramSignalEntity(
            id = 1L,
            telegramUpdateId = 500L,
            sourceChat = "Swing Channel",
            rawMessage = "BUY HAL 4500 SL 4300 TP 5000",
            receivedAtMillis = now - 60_000L,
            symbol = "HAL",
            direction = "LONG",
            entryPrice = 4500.0,
            stopLoss = 4300.0,
            target1 = 5000.0,
            target2 = 5200.0,
            timeframe = "SWING",
            riskRewardRatio = 2.5,
            recommendedQty = 5,
            estimatedRiskAmount = 1000.0,
            riskPctOfCapital = 1.0,
            verdict = "PASS",
            auditScore = 80,
            redFlags = "",
            auditSummary = "ok",
            marketAlignment = "",
            isAiAudited = false,
            isRead = false
        )
        val dupRead = base.copy(id = 2L, isRead = true, auditScore = 84)
        val distinct = base.copy(id = 3L, telegramUpdateId = 501L, symbol = "TRENT", entryPrice = 3235.0, stopLoss = 3050.0)
        val appGen1 = base.copy(id = 4L, telegramUpdateId = 0L, sourceChat = "SwingPulse Desk • LIVE", symbol = "DIXON", entryPrice = 15000.0, stopLoss = 14400.0)
        val appGen2 = appGen1.copy(id = 5L, receivedAtMillis = now)

        val toDelete = com.example.data.local.SignalDeduper.findDuplicateIds(
            listOf(base, dupRead, distinct, appGen1, appGen2)
        )
        assertTrue(toDelete.contains(1L)) // keeps id 2 (read & higher score)
        assertTrue(!toDelete.contains(2L))
        assertTrue(!toDelete.contains(3L))
        assertTrue(toDelete.contains(5L)) // keeps earliest app-gen id 4
        assertTrue(!toDelete.contains(4L))
        assertTrue(com.example.data.local.SignalDeduper.isSignalFromToday(now, now))
        assertTrue(!com.example.data.local.SignalDeduper.isSignalFromToday(now - 2L * 86_400_000L, now))
    }
}
