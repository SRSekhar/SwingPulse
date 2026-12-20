package com.example.data.remote

import com.example.data.local.FnoBias
import com.example.data.local.FnoCatalog
import com.example.data.local.FnoSnapshot
import com.example.data.local.OptionStrikeRow
import com.example.data.model.MarketUniverse
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Real zero-API-key NSE India public option chain client.
 * Primes session cookies from https://www.nseindia.com/option-chain before hitting
 * /api/option-chain-indices or /api/option-chain-equities.
 *
 * Fails transparently with [OptionChainResult.Error] whenever NSE blocks/throttles/times out
 * or when offline — NEVER substitutes hardcoded fixture data.
 */
object NseOptionChainService {

    private const val BASE_URL = "https://www.nseindia.com"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val indexSymbols = setOf("NIFTY", "BANKNIFTY", "FINNIFTY", "MIDCPNIFTY", "NIFTYNXT50")
    private val cookieStore = ConcurrentHashMap<String, List<Cookie>>()
    private val sessionMutex = Mutex()
    @Volatile
    private var lastCookieWarmMs: Long = 0L

    private val cookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            if (cookies.isNotEmpty()) {
                val merged = (cookieStore[url.host].orEmpty().associateBy { it.name } +
                    cookies.associateBy { it.name }).values.toList()
                cookieStore[url.host] = merged
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            return cookieStore[url.host].orEmpty().filter { it.expiresAt > now }
        }
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val moshi: Moshi by lazy {
        Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    }

    suspend fun fetchOptionChain(symbol: String, market: MarketUniverse): OptionChainResult =
        withContext(Dispatchers.IO) {
            if (market != MarketUniverse.NSE) {
                return@withContext OptionChainResult.Error(
                    "No unauthenticated live option chain endpoint for ${market.label}. Connect a live options broker API."
                )
            }
            val cleanSym = symbol.trim().uppercase()
            val encoded = java.net.URLEncoder.encode(cleanSym, "UTF-8")
            val apiPath = if (cleanSym in indexSymbols) {
                "$BASE_URL/api/option-chain-indices?symbol=$encoded"
            } else {
                "$BASE_URL/api/option-chain-equities?symbol=$encoded"
            }

            try {
                warmSessionIfNeeded(force = false)
                val first = executeGet(apiPath)
                val body = if (first.first == 401 || first.first == 403) {
                    warmSessionIfNeeded(force = true)
                    val retry = executeGet(apiPath)
                    if (retry.first !in 200..299) {
                        return@withContext OptionChainResult.Error(
                            "NSE option chain blocked/unavailable (HTTP ${retry.first}). Retry during market hours or connect FYERS API v3."
                        )
                    }
                    retry.second
                } else if (first.first !in 200..299) {
                    return@withContext OptionChainResult.Error(
                        "NSE option chain request failed (HTTP ${first.first})."
                    )
                } else {
                    first.second
                }

                val lotSize = FnoCatalog.officialLotSize(cleanSym)
                val parsed = parseNseOptionChainJson(cleanSym, body, lotSize)
                if (parsed != null) {
                    OptionChainResult.Success(parsed)
                } else {
                    OptionChainResult.Error("NSE returned empty or unparseable option chain JSON for $cleanSym.")
                }
            } catch (e: Exception) {
                val msg = e.message?.take(80)?.ifBlank { e.javaClass.simpleName } ?: e.javaClass.simpleName
                OptionChainResult.Error("NSE option chain unreachable ($msg).")
            }
        }

    private suspend fun warmSessionIfNeeded(force: Boolean) = sessionMutex.withLock {
        val now = System.currentTimeMillis()
        if (!force && lastCookieWarmMs > 0L && (now - lastCookieWarmMs) < 120_000L) return@withLock
        val req = Request.Builder()
            .url("$BASE_URL/option-chain")
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                resp.body?.close()
            }
        }
        lastCookieWarmMs = now
    }

    private fun executeGet(url: String): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Referer", "$BASE_URL/option-chain")
            .header("X-Requested-With", "XMLHttpRequest")
            .build()
        return client.newCall(req).execute().use { resp ->
            resp.code to resp.body?.string().orEmpty()
        }
    }

    /**
     * Parses raw NSE option chain JSON into a real [FnoSnapshot], computing PCR, Max Pain,
     * Call/Put OI walls, buildup label, and ATM IV directly from live exchange records.
     */
    @Suppress("UNCHECKED_CAST")
    internal fun parseNseOptionChainJson(
        symbol: String,
        jsonText: String,
        lotSize: Int
    ): FnoSnapshot? {
        if (jsonText.isBlank()) return null
        return try {
            val adapter = moshi.adapter(Map::class.java)
            val root = adapter.fromJson(jsonText) ?: return null
            val records = root["records"] as? Map<*, *> ?: return null
            val underlying = (records["underlyingValue"] as? Number)?.toDouble() ?: 0.0
            val expiryDates = (records["expiryDates"] as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
            val nearestExpiry = expiryDates.firstOrNull() ?: return null
            val timestamp = records["timestamp"]?.toString()?.ifBlank { "Live" } ?: "Live"
            val rawData = records["data"] as? List<*> ?: return null

            data class LegData(val oi: Double, val chgOi: Double, val ltp: Double, val iv: Double)
            data class RawStrike(val strike: Double, val ce: LegData?, val pe: LegData?)

            val byStrike = linkedMapOf<Double, RawStrike>()
            for (item in rawData) {
                val map = item as? Map<*, *> ?: continue
                if (map["expiryDate"]?.toString() != nearestExpiry) continue
                val strike = (map["strikePrice"] as? Number)?.toDouble() ?: continue
                val ceMap = map["CE"] as? Map<*, *>
                val peMap = map["PE"] as? Map<*, *>
                val ce = ceMap?.let {
                    LegData(
                        oi = (it["openInterest"] as? Number)?.toDouble() ?: 0.0,
                        chgOi = (it["changeinOpenInterest"] as? Number)?.toDouble() ?: 0.0,
                        ltp = (it["lastPrice"] as? Number)?.toDouble() ?: 0.0,
                        iv = (it["impliedVolatility"] as? Number)?.toDouble() ?: 0.0
                    )
                }
                val pe = peMap?.let {
                    LegData(
                        oi = (it["openInterest"] as? Number)?.toDouble() ?: 0.0,
                        chgOi = (it["changeinOpenInterest"] as? Number)?.toDouble() ?: 0.0,
                        ltp = (it["lastPrice"] as? Number)?.toDouble() ?: 0.0,
                        iv = (it["impliedVolatility"] as? Number)?.toDouble() ?: 0.0
                    )
                }
                byStrike[strike] = RawStrike(strike, ce, pe)
            }

            val strikesSorted = byStrike.values.sortedBy { it.strike }
            if (strikesSorted.isEmpty()) return null

            val spot = if (underlying > 0.0) underlying else strikesSorted[strikesSorted.size / 2].strike
            val totalCallOi = strikesSorted.sumOf { it.ce?.oi ?: 0.0 }
            val totalPutOi = strikesSorted.sumOf { it.pe?.oi ?: 0.0 }
            val totalCallChg = strikesSorted.sumOf { it.ce?.chgOi ?: 0.0 }
            val totalPutChg = strikesSorted.sumOf { it.pe?.chgOi ?: 0.0 }

            val pcr = if (totalCallOi > 0.0) totalPutOi / totalCallOi else 1.0
            val callWall = strikesSorted.maxByOrNull { it.ce?.oi ?: 0.0 }?.strike ?: spot
            val putWall = strikesSorted.maxByOrNull { it.pe?.oi ?: 0.0 }?.strike ?: spot

            // Exact Max Pain: strike minimizing total intrinsic payout across all CE & PE OI
            val maxPain = strikesSorted.minByOrNull { settle ->
                strikesSorted.sumOf { row ->
                    val cePayout = maxOf(0.0, settle.strike - row.strike) * (row.ce?.oi ?: 0.0)
                    val pePayout = maxOf(0.0, row.strike - settle.strike) * (row.pe?.oi ?: 0.0)
                    cePayout + pePayout
                }
            }?.strike ?: spot

            val atmIdx = strikesSorted.indices.minByOrNull { abs(strikesSorted[it].strike - spot) } ?: 0
            val atmRaw = strikesSorted[atmIdx]
            val ivValues = listOfNotNull(
                atmRaw.ce?.iv?.takeIf { it > 0.0 },
                atmRaw.pe?.iv?.takeIf { it > 0.0 }
            )
            val atmIv = if (ivValues.isNotEmpty()) ivValues.average() else 0.0

            val lo = (atmIdx - 3).coerceAtLeast(0)
            val hi = (atmIdx + 3).coerceAtMost(strikesSorted.lastIndex)
            // Note: NSE API reports openInterest in contracts; convert to Lakhs of shares for consistency with UI.
            val lotScale = lotSize.toDouble().coerceAtLeast(1.0)
            val strikeRows = (lo..hi).map { idx ->
                val s = strikesSorted[idx]
                OptionStrikeRow(
                    strike = s.strike,
                    isAtm = idx == atmIdx,
                    callOiLakhs = (((s.ce?.oi ?: 0.0) * lotScale) / 100_000.0).toFloat(),
                    putOiLakhs = (((s.pe?.oi ?: 0.0) * lotScale) / 100_000.0).toFloat(),
                    callLtp = s.ce?.ltp ?: 0.0,
                    putLtp = s.pe?.ltp ?: 0.0,
                    callIv = s.ce?.iv ?: 0.0,
                    putIv = s.pe?.iv ?: 0.0
                )
            }

            val bias = when {
                pcr >= 1.08 -> FnoBias.BULLISH
                pcr <= 0.85 -> FnoBias.BEARISH
                else -> FnoBias.NEUTRAL
            }
            val buildup = when {
                totalPutChg > totalCallChg * 1.15 && totalPutChg > 0 -> "Put Writing / Support"
                totalCallChg > totalPutChg * 1.15 && totalCallChg > 0 -> "Call Writing / Resistance"
                totalCallChg < 0 && totalPutChg >= 0 -> "Short Covering"
                totalPutChg < 0 && totalCallChg >= 0 -> "Long Unwinding"
                else -> "Balanced OI Flow"
            }
            val expiryType = if (symbol in indexSymbols && symbol == "NIFTY") "Weekly" else "Monthly"

            FnoSnapshot(
                symbol = symbol,
                market = MarketUniverse.NSE,
                spotPrice = spot,
                lotSize = lotSize,
                expiryLabel = "$expiryType • $nearestExpiry",
                pcr = pcr,
                bias = bias,
                maxPain = maxPain,
                callWall = callWall,
                putWall = putWall,
                ivRank = atmIv.toInt().coerceIn(0, 100), // ATM IV % proxy until historical IV percentile feed is added
                futuresBasisPct = 0.0,
                buildupLabel = buildup,
                strikes = strikeRows,
                asOfLabel = "LIVE NSE • $timestamp",
                isLiveData = true,
                atmIvPct = if (atmIv > 0.0) atmIv else null,
                fetchedAtMillis = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        }
    }
}
