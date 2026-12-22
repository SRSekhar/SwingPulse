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
}
