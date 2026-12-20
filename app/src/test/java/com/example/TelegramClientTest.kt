package com.example

import com.example.data.remote.TelegramClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class TelegramClientTest {

    @Test
    fun normalizeAndValidateTokenHandlesWhitespaceAndBotPrefix() {
        val rawToken = "123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw"
        assertEquals(rawToken, TelegramClient.normalizeToken("  123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw\n"))
        assertEquals(rawToken, TelegramClient.normalizeToken("bot$rawToken"))
        assertTrue(TelegramClient.isValidTokenFormat("bot$rawToken"))
        assertFalse(TelegramClient.isValidTokenFormat("invalid-token"))
    }

    @Test
    fun describeErrorExtractsTelegramReasonAndHidesToken() {
        val errorJson = """{"ok":false,"error_code":401,"description":"Unauthorized"}"""
            .toResponseBody("application/json".toMediaType())
        val http401 = HttpException(Response.error<Any>(401, errorJson))
        val msg401 = TelegramClient.describeError(http401)
        assertTrue(msg401.contains("HTTP 401"))
        assertTrue(msg401.contains("Unauthorized"))

        val dnsMsg = TelegramClient.describeError(UnknownHostException("api.telegram.org"))
        assertTrue(dnsMsg.contains("api.telegram.org"))

        val timeoutMsg = TelegramClient.describeError(SocketTimeoutException("timeout"))
        assertTrue(timeoutMsg.contains("Timed out"))

        val http404 = HttpException(
            Response.error<Any>(404, """{"ok":false,"error_code":404,"description":"Not Found"}""".toResponseBody("application/json".toMediaType()))
        )
        val msg404 = TelegramClient.describeError(http404)
        assertTrue(msg404.contains("HTTP 404"))

        val iae = IllegalArgumentException("Bad URL https://api.telegram.org/bot123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw/getMe")
        val iaeMsg = TelegramClient.describeError(iae)
        assertTrue(iaeMsg.contains("IllegalArgumentException"))
        assertTrue(iaeMsg.contains("[TOKEN]"))
        assertFalse(iaeMsg.contains("AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw"))
    }
}
