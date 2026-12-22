package com.example.data.remote

import android.util.Log
import com.example.data.model.Candle
import com.example.data.model.IndexTicker
import com.example.data.model.MarketUniverse
import com.example.data.model.StockItem
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

private const val MCP_TAG = "NseMcpClient"

/**
 * Lightweight zero-auth MCP Streamable HTTP (JSON-RPC 2.0) client for NSE India's
 * official Capital Market MCP servers:
 * - Bhavcopy (EOD history up to 5Y): https://mcp.nseindia.in/bhavcopy/cm/mcp
 * - CM Market (1-3m delayed live quotes/indices): https://mcp.nseindia.in/cmmkt/mcp
 *
 * NOTE: Official NSE MCP endpoints cover Capital Market (equities) only — F&O option
 * chains remain routed through NseOptionChainService until Fyers/Kotak Neo is wired in.
 */
object NseMcpClient {
    const val BHAVCOPY_URL = "https://mcp.nseindia.in/bhavcopy/cm/mcp"
    const val CM_MARKET_URL = "https://mcp.nseindia.in/cmmkt/mcp"

    private const val PROTOCOL_VERSION = "2025-03-26"
    private const val HISTORY_CACHE_TTL_MS = 6L * 60L * 60L * 1000L // EOD bars are immutable intraday
    private const val QUOTE_CACHE_TTL_MS = 60L * 1000L // Respect NSE's 1-3 min live delay window

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val reqId = AtomicInteger(1)
    private val throttle = Semaphore(2) // Keep concurrency polite to avoid IP throttling

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val moshi: Moshi by lazy {
        Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    }

    @Suppress("UNCHECKED_CAST")
    private val mapAdapter by lazy { moshi.adapter(Map::class.java) }

    data class McpToolDef(
        val name: String,
        val description: String,
        val propertyNames: Set<String>
    )

    private class McpSession(val url: String) {
        val mutex = Mutex()
        @Volatile var sessionId: String? = null
        @Volatile var tools: List<McpToolDef>? = null
        @Volatile var failedAtMillis: Long = 0L

        fun isInCooldown(nowMs: Long): Boolean =
            failedAtMillis > 0L && (nowMs - failedAtMillis) < 2L * 60L * 1000L
    }

    private val bhavcopySession = McpSession(BHAVCOPY_URL)
    private val cmMarketSession = McpSession(CM_MARKET_URL)

    private data class CacheEntry<T>(val value: T, val storedAtMillis: Long)
    private val historyCache = ConcurrentHashMap<String, CacheEntry<List<DatedCandle>>>()
    private val quoteCache = ConcurrentHashMap<String, CacheEntry<LiveSeries>>()

    /** Clears in-memory MCP caches (useful for forced manual refresh or unit tests). */
    fun clearCache() {
        historyCache.clear()
        quoteCache.clear()
    }

    /**
     * Fetches NSE equity quotes + daily OHLCV history via official MCP endpoints.
     * Any symbol or index not returned is omitted so callers can transparently fall back to Yahoo.
     */
    suspend fun fetchLiveSeriesForStocks(
        symbols: List<String>,
        lookbackDays: Int = 180
    ): Map<String, LiveSeries> = withContext(Dispatchers.IO) {
        val unique = symbols.map { it.trim().uppercase(Locale.US) }.filter { it.isNotBlank() }.distinct()
        if (unique.isEmpty()) return@withContext emptyMap()

        val bulkQuotes = fetchBulkQuotes(unique)
        val fetched = coroutineScope {
            unique.map { sym ->
                async {
                    val dated = fetchDatedCandles(sym, lookbackDays = lookbackDays)
                    val quote = bulkQuotes[sym]
                    val series = buildLiveSeries(sym, dated, quote)
                    if (series != null) sym to series else null
                }
            }.awaitAll()
        }
        fetched.filterNotNull().toMap()
    }

    suspend fun fetchIndexTickers(fallbackIndices: List<IndexTicker>): Map<String, IndexTicker> =
        withContext(Dispatchers.IO) {
            val out = mutableMapOf<String, IndexTicker>()
            val tool = discoverTool(
                cmMarketSession,
                preferredNames = listOf("get_index_snapshot", "get-index-snapshot", "index_snapshot", "indices"),
                keywords = listOf("index", "snapshot", "market_overview", "market-overview")
            ) ?: return@withContext out

            val payload = callToolAndParseJson(cmMarketSession, tool, emptyMap()) ?: return@withContext out
            val rows = extractRowMaps(payload)
            if (rows.isEmpty()) return@withContext out

            val wanted = fallbackIndices.map { it.name.uppercase(Locale.US) }
            for (row in rows) {
                val rawName = firstString(row, "index", "indexName", "index_name", "name", "symbol")
                    ?.uppercase(Locale.US) ?: continue
                val matched = wanted.firstOrNull { w ->
                    rawName == w ||
                        rawName.replace(" ", "") == w.replace(" ", "") ||
                        (w == "BANK NIFTY" && rawName.contains("NIFTY BANK")) ||
                        (w == "NIFTY 50" && (rawName == "NIFTY50" || rawName == "NIFTY 50"))
                } ?: continue
                val price = firstDouble(row, "last", "lastPrice", "ltp", "close", "price", "value", "current")
                    ?: continue
                if (price <= 0.0) continue
                val changePct = firstDouble(row, "percentChange", "pChange", "pct_change", "changePct", "change_pct")
                    ?: run {
                        val prev = firstDouble(row, "previousClose", "prevClose", "prev_close")
                        if (prev != null && prev > 0.0) ((price - prev) / prev) * 100.0 else 0.0
                    }
                val trend = when {
                    changePct > 0.7 -> "Strong"
                    changePct >= 0.0 -> "Up"
                    changePct > -0.7 -> "Soft"
                    else -> "Weak"
                }
                val displayName = fallbackIndices.first { it.name.equals(matched, ignoreCase = true) }.name
                out[displayName] = IndexTicker(displayName, price, changePct, trend)
            }
            out
        }

    suspend fun fetchDatedCandles(
        symbol: String,
        lookbackDays: Int = 365
    ): List<DatedCandle>? = withContext(Dispatchers.IO) {
        val clean = symbol.trim().uppercase(Locale.US)
        if (clean.isBlank() || clean.startsWith("^")) return@withContext null

        val cacheKey = "${clean}_$lookbackDays"
        val nowMs = System.currentTimeMillis()
        historyCache[cacheKey]?.let { entry ->
            if ((nowMs - entry.storedAtMillis) < HISTORY_CACHE_TTL_MS) {
                return@withContext entry.value
            }
        }

        val tool = discoverTool(
            bhavcopySession,
            preferredNames = listOf(
                "get_stock_history", "get-stock-history", "stock_history",
                "get_historical_data", "get_bhavcopy", "bhavcopy_history"
            ),
            keywords = listOf("history", "historical", "ohlc", "price")
        ) ?: return@withContext null

        val args = buildHistoryArgs(tool, clean, lookbackDays)
        val payload = callToolAndParseJson(bhavcopySession, tool, args) ?: return@withContext null
        val candles = parseDatedCandlesFromPayload(payload)
        if (!candles.isNullOrEmpty()) {
            historyCache[cacheKey] = CacheEntry(candles, nowMs)
        }
        candles
    }

    suspend fun fetchUniverseHistory(
        symbols: List<String>,
        lookbackYears: Int
    ): Map<String, List<Candle>> = withContext(Dispatchers.IO) {
        val days = when {
            lookbackYears >= 5 -> 365 * 5
            lookbackYears >= 3 -> 365 * 3
            else -> 365
        }
        val fetched = coroutineScope {
            symbols.map { it.trim().uppercase(Locale.US) }.filter { it.isNotBlank() }.distinct().map { sym ->
                async {
                    val dated = fetchDatedCandles(sym, lookbackDays = days)
                    if (dated != null && dated.size >= 40) {
                        val candles = dated.takeLast(1500).mapIndexed { idx, d ->
                            Candle(
                                dayIndex = idx,
                                open = d.open.toFloat(),
                                high = d.high.toFloat(),
                                low = d.low.toFloat(),
                                close = d.close.toFloat(),
                                volume = (d.volume / 1000.0).toFloat().coerceAtLeast(1f),
                                benchmarkClose = 100f
                            )
                        }
                        sym to candles
                    } else null
                }
            }.awaitAll()
        }
        fetched.filterNotNull().toMap()
    }

    private suspend fun fetchBulkQuotes(symbols: List<String>): Map<String, LiveSeries> {
        val nowMs = System.currentTimeMillis()
        val cached = mutableMapOf<String, LiveSeries>()
        val missing = mutableListOf<String>()
        for (sym in symbols) {
            val hit = quoteCache[sym]
            if (hit != null && (nowMs - hit.storedAtMillis) < QUOTE_CACHE_TTL_MS) {
                cached[sym] = hit.value
            } else {
                missing.add(sym)
            }
        }
        if (missing.isEmpty()) return cached

        val bulkTool = discoverTool(
            cmMarketSession,
            preferredNames = listOf("get_bulk_quote", "get-bulk-quote", "bulk_quote", "get_quotes"),
            keywords = listOf("bulk", "quotes")
        )
        if (bulkTool != null) {
            val args = buildBulkQuoteArgs(bulkTool, missing)
            val payload = callToolAndParseJson(cmMarketSession, bulkTool, args)
            if (payload != null) {
                for (row in extractRowMaps(payload)) {
                    val sym = firstString(row, "symbol", "ticker", "SYMBOL")?.uppercase(Locale.US) ?: continue
                    val q = parseQuoteRow(sym, row) ?: continue
                    cached[sym] = q
                    quoteCache[sym] = CacheEntry(q, nowMs)
                }
            }
        }
        return cached
    }

    private fun buildLiveSeries(
        symbol: String,
        dated: List<DatedCandle>?,
        quote: LiveSeries?
    ): LiveSeries? {
        if (dated.isNullOrEmpty() && quote == null) return null
        val sorted = dated.orEmpty().sortedBy { it.timestampMillis }
        val latestClose = sorted.lastOrNull()?.close ?: 0.0
        val prevCloseFromBars = if (sorted.size >= 2) sorted[sorted.lastIndex - 1].close else latestClose
        val price = quote?.price?.takeIf { it > 0.0 } ?: latestClose
        if (price <= 0.0) return null
        val prevClose = quote?.prevClose?.takeIf { it > 0.0 } ?: prevCloseFromBars.takeIf { it > 0.0 } ?: price
        val changePct = quote?.changePct ?: if (prevClose > 0.0) ((price - prevClose) / prevClose) * 100.0 else 0.0
        val high52w = maxOf(
            quote?.high52w ?: 0.0,
            sorted.takeLast(252).maxOfOrNull { it.high } ?: price
        ).coerceAtLeast(price)
        val low52w = listOfNotNull(
            quote?.low52w?.takeIf { it > 0.0 },
            sorted.takeLast(252).minOfOrNull { it.low }?.takeIf { it > 0.0 }
        ).minOrNull() ?: (price * 0.7)

        val candles = sorted.takeLast(60).mapIndexed { idx, d ->
            Candle(
                dayIndex = idx,
                open = d.open.toFloat(),
                high = d.high.toFloat(),
                low = d.low.toFloat(),
                close = d.close.toFloat(),
                volume = (d.volume / 1000.0).toFloat().coerceAtLeast(1f),
                benchmarkClose = 100f
            )
        }
        return LiveSeries(
            symbol = symbol,
            price = price,
            prevClose = prevClose,
            changePct = changePct,
            high52w = high52w,
            low52w = low52w,
            candles = candles
        )
    }

    private fun buildHistoryArgs(tool: McpToolDef, symbol: String, lookbackDays: Int): Map<String, Any> {
        val props = tool.propertyNames
        val args = mutableMapOf<String, Any>()
        val symKey = props.firstOrNull { it.equals("symbol", true) || it.equals("ticker", true) } ?: "symbol"
        args[symKey] = symbol

        val cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"))
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }
        val toDate = fmt.format(cal.time)
        cal.add(Calendar.DAY_OF_YEAR, -lookbackDays.coerceIn(5, 365 * 5))
        val fromDate = fmt.format(cal.time)

        val fromKey = props.firstOrNull { it in setOf("from_date", "fromDate", "start_date", "startDate", "from") }
        val toKey = props.firstOrNull { it in setOf("to_date", "toDate", "end_date", "endDate", "to") }
        when {
            fromKey != null && toKey != null -> {
                args[fromKey] = fromDate
                args[toKey] = toDate
            }
            props.any { it.equals("days", true) } -> {
                args[props.first { it.equals("days", true) }] = lookbackDays.coerceIn(5, 1825)
            }
            props.any { it.equals("months", true) } -> {
                args[props.first { it.equals("months", true) }] = (lookbackDays / 30).coerceIn(1, 60)
            }
            props.any { it.equals("period", true) } -> {
                args[props.first { it.equals("period", true) }] = when {
                    lookbackDays >= 1000 -> "5y"
                    lookbackDays >= 500 -> "3y"
                    lookbackDays >= 250 -> "1y"
                    else -> "6mo"
                }
            }
        }
        return args
    }

    private fun buildBulkQuoteArgs(tool: McpToolDef, symbols: List<String>): Map<String, Any> {
        val props = tool.propertyNames
        return when {
            props.any { it.equals("symbols", true) } ->
                mapOf(props.first { it.equals("symbols", true) } to symbols.take(25))
            props.any { it.equals("symbol_list", true) } ->
                mapOf(props.first { it.equals("symbol_list", true) } to symbols.take(25).joinToString(","))
            else ->
                mapOf("symbols" to symbols.take(25))
        }
    }

    private suspend fun discoverTool(
        session: McpSession,
        preferredNames: List<String>,
        keywords: List<String>
    ): McpToolDef? {
        val tools = ensureToolsLoaded(session) ?: return null
        val lowerPref = preferredNames.map { it.lowercase(Locale.US) }
        tools.firstOrNull { it.name.lowercase(Locale.US) in lowerPref }?.let { return it }
        return tools.firstOrNull { def ->
            val hay = "${def.name} ${def.description}".lowercase(Locale.US)
            keywords.any { kw -> hay.contains(kw) }
        }
    }

    private suspend fun ensureToolsLoaded(session: McpSession): List<McpToolDef>? {
        session.tools?.let { return it }
        if (session.isInCooldown(System.currentTimeMillis())) return null

        return session.mutex.withLock {
            session.tools?.let { return@withLock it }
            if (session.isInCooldown(System.currentTimeMillis())) return@withLock null
            try {
                // 1. Initialize MCP session
                val initReq = mapOf(
                    "jsonrpc" to "2.0",
                    "id" to reqId.getAndIncrement(),
                    "method" to "initialize",
                    "params" to mapOf(
                        "protocolVersion" to PROTOCOL_VERSION,
                        "capabilities" to emptyMap<String, Any>(),
                        "clientInfo" to mapOf("name" to "SwingPulse", "version" to "1.0")
                    )
                )
                val (initBody, hdrSessionId) = postJsonRpc(session, initReq) ?: run {
                    session.failedAtMillis = System.currentTimeMillis()
                    return@withLock null
                }
                if (!hdrSessionId.isNullOrBlank()) session.sessionId = hdrSessionId
                if (initBody.isBlank()) {
                    session.failedAtMillis = System.currentTimeMillis()
                    return@withLock null
                }

                // 2. Send initialized notification (best effort)
                postJsonRpc(
                    session,
                    mapOf("jsonrpc" to "2.0", "method" to "notifications/initialized"),
                    expectBody = false
                )

                // 3. Discover available tools dynamically
                val listReq = mapOf(
                    "jsonrpc" to "2.0",
                    "id" to reqId.getAndIncrement(),
                    "method" to "tools/list",
                    "params" to emptyMap<String, Any>()
                )
                val (listBody, _) = postJsonRpc(session, listReq) ?: run {
                    session.failedAtMillis = System.currentTimeMillis()
                    return@withLock null
                }
                val parsed = parseToolsList(listBody)
                if (parsed.isEmpty()) {
                    session.failedAtMillis = System.currentTimeMillis()
                    return@withLock null
                }
                session.tools = parsed
                session.failedAtMillis = 0L
                parsed
            } catch (e: Exception) {
                Log.w(MCP_TAG, "MCP handshake failed (${session.url}): ${e.javaClass.simpleName}")
                session.failedAtMillis = System.currentTimeMillis()
                null
            }
        }
    }

    private suspend fun callToolAndParseJson(
        session: McpSession,
        tool: McpToolDef,
        arguments: Map<String, Any>
    ): Any? = throttle.withPermit {
        try {
            val rpc = mapOf(
                "jsonrpc" to "2.0",
                "id" to reqId.getAndIncrement(),
                "method" to "tools/call",
                "params" to mapOf(
                    "name" to tool.name,
                    "arguments" to arguments
                )
            )
            val (raw, _) = postJsonRpc(session, rpc) ?: return@withPermit null
            parseToolResultPayload(raw)
        } catch (e: Exception) {
            Log.w(MCP_TAG, "Tool ${tool.name} failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun postJsonRpc(
        session: McpSession,
        payload: Map<String, Any>,
        expectBody: Boolean = true
    ): Pair<String, String?>? {
        val json = mapAdapter.toJson(payload)
        val reqBuilder = Request.Builder()
            .url(session.url)
            .header("Accept", "application/json, text/event-stream")
            .header("Content-Type", "application/json")
            .header("User-Agent", "SwingPulse-Android/1.0")
            .post(json.toRequestBody(jsonMediaType))
        session.sessionId?.takeIf { it.isNotBlank() }?.let {
            reqBuilder.header("Mcp-Session-Id", it)
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            val sid = resp.header("Mcp-Session-Id")
            if (!resp.isSuccessful) return null
            val body = if (expectBody) resp.body?.string().orEmpty() else ""
            return body to sid
        }
    }

    /** Extracts the JSON-RPC object from either plain JSON or Streamable HTTP SSE (`data: ...`) lines. */
    internal fun extractJsonFromRpcResponse(raw: String): Map<*, *>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val jsonCandidate = if (trimmed.startsWith("{")) {
            trimmed
        } else {
            trimmed.lineSequence()
                .map { it.trim() }
                .filter { it.startsWith("data:") }
                .map { it.removePrefix("data:").trim() }
                .filter { it.startsWith("{") }
                .lastOrNull() ?: return null
        }
        return runCatching { mapAdapter.fromJson(jsonCandidate) }.getOrNull()
    }

    internal fun parseToolsList(raw: String): List<McpToolDef> {
        val root = extractJsonFromRpcResponse(raw) ?: return emptyList()
        val result = root["result"] as? Map<*, *> ?: return emptyList()
        val tools = result["tools"] as? List<*> ?: return emptyList()
        return tools.mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            val name = (m["name"] as? String)?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            val desc = (m["description"] as? String).orEmpty()
            val schema = m["inputSchema"] as? Map<*, *>
            val props = (schema?.get("properties") as? Map<*, *>)?.keys
                ?.mapNotNull { it?.toString() }?.toSet().orEmpty()
            McpToolDef(name, desc, props)
        }
    }

    internal fun parseToolResultPayload(raw: String): Any? {
        val root = extractJsonFromRpcResponse(raw) ?: return null
        if (root.containsKey("error")) return null
        val result = root["result"] as? Map<*, *> ?: return null
        if (result["isError"] == true) return null

        result["structuredContent"]?.let { return it }

        val content = result["content"] as? List<*> ?: return result
        val text = content.mapNotNull { item ->
            val m = item as? Map<*, *> ?: return@mapNotNull null
            if (m["type"] == "text") m["text"] as? String else null
        }.firstOrNull()?.trim() ?: return null

        return runCatching { moshi.adapter(Any::class.java).fromJson(text) }.getOrNull() ?: text
    }

    internal fun parseQuoteRow(symbol: String, row: Map<*, *>): LiveSeries? {
        val price = firstDouble(row, "lastPrice", "ltp", "last", "close", "price", "CLOSE_PRICE", "LAST_PRICE")
            ?: return null
        if (price <= 0.0) return null
        val prevClose = firstDouble(row, "previousClose", "prevClose", "prev_close", "PREV_CLOSE", "previous_close")
            ?: price
        val changePct = firstDouble(row, "pChange", "percentChange", "pct_change", "changePct", "change_pct")
            ?: if (prevClose > 0.0) ((price - prevClose) / prevClose) * 100.0 else 0.0
        val high52w = firstDouble(row, "yearHigh", "high52w", "weekHigh52", "52w_high", "fiftyTwoWeekHigh") ?: price
        val low52w = firstDouble(row, "yearLow", "low52w", "weekLow52", "52w_low", "fiftyTwoWeekLow") ?: (price * 0.7)
        return LiveSeries(
            symbol = symbol,
            price = price,
            prevClose = prevClose,
            changePct = changePct,
            high52w = high52w,
            low52w = low52w,
            candles = emptyList()
        )
    }

    internal fun parseDatedCandlesFromPayload(payload: Any?): List<DatedCandle>? {
        val rows = extractRowMaps(payload)
        if (rows.isEmpty()) return null
        val out = mutableListOf<DatedCandle>()
        for (row in rows) {
            val dateRaw = firstString(
                row,
                "date", "tradeDate", "trade_date", "TRADE_DATE", "TIMESTAMP", "timestamp",
                "CH_TIMESTAMP", "Date", "datetime"
            ) ?: continue
            val tsMillis = parseDateMillis(dateRaw) ?: continue
            val c = firstDouble(row, "close", "CLOSE", "closePrice", "CLOSE_PRICE", "CH_CLOSING_PRICE", "Close", "ltp")
                ?: continue
            if (c <= 0.0) continue
            val o = firstDouble(row, "open", "OPEN", "openPrice", "OPEN_PRICE", "CH_OPENING_PRICE", "Open") ?: c
            val h = firstDouble(row, "high", "HIGH", "highPrice", "HIGH_PRICE", "CH_TRADE_HIGH_PRICE", "High") ?: maxOf(o, c)
            val l = firstDouble(row, "low", "LOW", "lowPrice", "LOW_PRICE", "CH_TRADE_LOW_PRICE", "Low") ?: minOf(o, c)
            val v = firstDouble(row, "volume", "VOLUME", "TOTTRDQTY", "CH_TOT_TRADED_QTY", "totalTradedVolume", "Volume") ?: 0.0
            out.add(DatedCandle(tsMillis, o, h, l, c, v))
        }
        return out.sortedBy { it.timestampMillis }.distinctBy { it.timestampMillis }.takeIf { it.isNotEmpty() }
    }

    private fun extractRowMaps(payload: Any?): List<Map<*, *>> {
        if (payload == null) return emptyList()
        return when (payload) {
            is List<*> -> payload.filterIsInstance<Map<*, *>>()
            is Map<*, *> -> {
                for (key in listOf("data", "records", "history", "candles", "rows", "quotes", "indices", "result", "items")) {
                    val nested = payload[key]
                    if (nested is List<*>) {
                        val maps = nested.filterIsInstance<Map<*, *>>()
                        if (maps.isNotEmpty()) return maps
                    } else if (nested is Map<*, *>) {
                        val deeper = extractRowMaps(nested)
                        if (deeper.isNotEmpty()) return deeper
                    }
                }
                if (payload.keys.any { it.toString().lowercase(Locale.US) in setOf("close", "ltp", "lastprice", "symbol", "index") }) {
                    listOf(payload)
                } else emptyList()
            }
            else -> emptyList()
        }
    }

    private fun firstString(row: Map<*, *>, vararg keys: String): String? {
        for (k in keys) {
            val v = row[k] ?: row.entries.firstOrNull { it.key?.toString().equals(k, ignoreCase = true) }?.value
            val s = v?.toString()?.trim()
            if (!s.isNullOrBlank() && s != "null") return s
        }
        return null
    }

    private fun firstDouble(row: Map<*, *>, vararg keys: String): Double? {
        for (k in keys) {
            val v = row[k] ?: row.entries.firstOrNull { it.key?.toString().equals(k, ignoreCase = true) }?.value
            val d = when (v) {
                is Number -> v.toDouble()
                is String -> v.replace(",", "").replace("₹", "").replace("%", "").trim().toDoubleOrNull()
                else -> null
            }
            if (d != null && d.isFinite()) return d
        }
        return null
    }

    private fun parseDateMillis(raw: String): Long? {
        val clean = raw.trim().substringBefore("T").substringBefore(" ")
        clean.toLongOrNull()?.let { epoch ->
            return if (epoch > 10_000_000_000L) epoch else epoch * 1000L
        }
        val patterns = listOf("yyyy-MM-dd", "dd-MMM-yyyy", "dd-MM-yyyy", "yyyy/MM/dd", "MMM dd, yyyy")
        for (p in patterns) {
            val fmt = SimpleDateFormat(p, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            val parsed = runCatching { fmt.parse(clean)?.time }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    /** Refreshes NSE equity quotes & indices via official NSE MCP with automatic Yahoo fallback. */
    suspend fun refreshNseMarketWithFallback(
        currentStocks: List<StockItem>,
        fallbackIndices: List<IndexTicker>
    ): LiveRefreshSummary = withContext(Dispatchers.IO) {
        val nowTime = timeFmt.format(Date())
        val symbols = currentStocks.map { it.symbol }

        val mcpIndices = runCatching { fetchIndexTickers(fallbackIndices) }.getOrDefault(emptyMap())
        val mcpSeriesMap = runCatching { fetchLiveSeriesForStocks(symbols, lookbackDays = 180) }
            .getOrDefault(emptyMap())
        val mcpBench = runCatching { fetchDatedCandles("NIFTY 50", lookbackDays = 180) }.getOrNull()
            ?.takeLast(60)
            ?.mapIndexed { idx, d ->
                Candle(idx, d.open.toFloat(), d.high.toFloat(), d.low.toFloat(), d.close.toFloat(), d.volume.toFloat(), 100f)
            }
        val benchSeries = mcpBench?.let { LiveSeries("NIFTY 50", it.last().close.toDouble(), it.last().close.toDouble(), 0.0, 0.0, 0.0, it) }

        val missingStocks = currentStocks.filter { sym ->
            val s = mcpSeriesMap[sym.symbol]
            s == null || s.candles.size < 15
        }
        val missingIndices = fallbackIndices.filter { it.name !in mcpIndices }

        // Fall back to Yahoo Finance ONLY for what NSE MCP didn't return
        val yahooFallback = if (missingStocks.isNotEmpty() || missingIndices.isNotEmpty()) {
            MarketDataService.refreshMarket(MarketUniverse.NSE, missingStocks, missingIndices)
        } else null

        val yahooStockMap = yahooFallback?.updatedStocks?.filter { it.isLiveData }?.associateBy { it.symbol }.orEmpty()
        val yahooIdxMap = yahooFallback?.updatedIndices?.associateBy { it.name }.orEmpty()

        var mcpCount = 0
        var yahooCount = 0
        val updatedStocks = currentStocks.map { base ->
            val mcpSeries = mcpSeriesMap[base.symbol]
            if (mcpSeries != null && mcpSeries.candles.size >= 15) {
                mcpCount++
                MarketDataService.applyLiveSeriesToStock(base, mcpSeries, benchSeries, "NSE MCP • $nowTime")
            } else {
                val yStock = yahooStockMap[base.symbol]
                if (yStock != null) {
                    yahooCount++
                    yStock.copy(lastUpdatedLabel = "Yahoo Fallback • $nowTime")
                } else {
                    base
                }
            }
        }

        val finalIndices = fallbackIndices.map { orig ->
            mcpIndices[orig.name] ?: yahooIdxMap[orig.name] ?: orig
        }
        val totalLive = mcpCount + yahooCount
        val idxLive = mcpIndices.size + (yahooFallback?.updatedIndices?.count { idx ->
            fallbackIndices.none { it.name == idx.name && it.value == idx.value && it.changePct == idx.changePct }
        } ?: 0)

        val sourceLabel = when {
            mcpCount > 0 && yahooCount == 0 -> "NSE MCP • $nowTime ($mcpCount/${currentStocks.size})"
            mcpCount > 0 && yahooCount > 0 -> "NSE MCP ($mcpCount) + Yahoo ($yahooCount) • $nowTime"
            yahooCount > 0 -> "Yahoo Fallback • $nowTime ($yahooCount/${currentStocks.size})"
            mcpIndices.isNotEmpty() -> "NSE MCP Indices • $nowTime"
            else -> "EOD Research Dataset"
        }

        val errNote = if (totalLive == 0 && idxLive == 0) {
            "Could not reach NSE MCP or Yahoo Finance fallback. Showing EOD research dataset."
        } else null

        LiveRefreshSummary(
            updatedStocks = updatedStocks,
            updatedIndices = finalIndices,
            liveCount = totalLive,
            totalAttempted = currentStocks.size,
            updatedAtLabel = sourceLabel,
            errorNote = errNote
        )
    }
}
