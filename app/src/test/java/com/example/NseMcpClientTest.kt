package com.example

import com.example.data.remote.NseMcpClient
import com.example.data.remote.NseMcpWithYahooFallbackProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NseMcpClientTest {

    @Test
    fun `parses tools list from SSE streamable HTTP response`() {
        val sse = """
            event: message
            data: {"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"get_stock_history","description":"Fetch historical OHLCV","inputSchema":{"type":"object","properties":{"symbol":{"type":"string"},"from_date":{"type":"string"},"to_date":{"type":"string"}}}},{"name":"get_bulk_quote","description":"Fetch bulk quotes","inputSchema":{"type":"object","properties":{"symbols":{"type":"array"}}}}]}}
        """.trimIndent()

        val tools = NseMcpClient.parseToolsList(sse)
        assertEquals(2, tools.size)
        assertEquals("get_stock_history", tools[0].name)
        assertTrue("symbol" in tools[0].propertyNames)
        assertTrue("from_date" in tools[0].propertyNames)
        assertEquals("get_bulk_quote", tools[1].name)
    }

    @Test
    fun `extracts nested JSON payload from MCP content text and rejects isError`() {
        val okRpc = """
            {
              "jsonrpc": "2.0",
              "id": 3,
              "result": {
                "content": [{
                  "type": "text",
                  "text": "{\"data\":[{\"TRADE_DATE\":\"18-Dec-2026\",\"OPEN_PRICE\":4450.0,\"HIGH_PRICE\":4560.0,\"LOW_PRICE\":4420.0,\"CLOSE_PRICE\":4530.5,\"TOTTRDQTY\":1250000}]}"
                }]
              }
            }
        """.trimIndent()

        val payload = NseMcpClient.parseToolResultPayload(okRpc)
        assertNotNull(payload)
        val candles = NseMcpClient.parseDatedCandlesFromPayload(payload)
        assertNotNull(candles)
        assertEquals(1, candles!!.size)
        assertEquals(4530.5, candles.first().close, 0.01)
        assertEquals(1250000.0, candles.first().volume, 0.1)

        val errRpc = """{"jsonrpc":"2.0","id":4,"result":{"isError":true,"content":[{"type":"text","text":"rate limited"}]}}"""
        assertNull(NseMcpClient.parseToolResultPayload(errRpc))
    }

    @Test
    fun `parses ISO dates and quotes from structuredContent`() {
        val rpc = """
            {
              "jsonrpc": "2.0",
              "id": 5,
              "result": {
                "structuredContent": {
                  "records": [
                    {"date":"2026-12-17","open":100,"high":108,"low":99,"close":106,"volume":500000},
                    {"date":"2026-12-18","open":106,"high":112,"low":105,"close":111,"volume":620000}
                  ]
                }
              }
            }
        """.trimIndent()
        val payload = NseMcpClient.parseToolResultPayload(rpc)
        val candles = NseMcpClient.parseDatedCandlesFromPayload(payload)
        assertNotNull(candles)
        assertEquals(2, candles!!.size)
        assertTrue(candles[1].timestampMillis > candles[0].timestampMillis)

        val quote = NseMcpClient.parseQuoteRow(
            "HAL",
            mapOf("lastPrice" to "4,530.50", "previousClose" to 4500.0, "yearHigh" to 5200.0, "yearLow" to 3200.0)
        )
        assertNotNull(quote)
        assertEquals(4530.50, quote!!.price, 0.01)
        assertTrue(quote.changePct > 0.6)
    }

    @Test
    fun `provider advertises NSE MCP primary and preserves live option chain flag`() {
        val provider = NseMcpWithYahooFallbackProvider()
        assertTrue(provider.providerName.contains("NSE MCP"))
        assertTrue(provider.providerName.contains("Yahoo"))
        assertTrue(provider.supportsLiveOptionChain)
    }
}
