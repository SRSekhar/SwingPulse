package com.example

import com.example.data.model.AuditVerdict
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
}
