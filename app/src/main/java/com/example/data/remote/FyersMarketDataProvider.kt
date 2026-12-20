package com.example.data.remote

import com.example.data.local.FnoBias
import com.example.data.local.FnoCatalog
import com.example.data.local.FnoSnapshot
import com.example.data.local.OptionStrikeRow
import com.example.data.model.IndexTicker
import com.example.data.model.MarketUniverse
import com.example.data.model.StockItem
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * FYERS API v3 provider implementing [MarketDataProvider] with real option chain support.
 * Requires user-provided [appId] and [accessToken] (no hardcoded or mock credentials).
 * Fails transparently with [OptionChainResult.Error] whenever credentials are missing or API rejects.
 */
class FyersMarketDataProvider(
    private val appId: String = "",
    private val accessToken: String = ""
) : MarketDataProvider {

    override val providerName: String = "FYERS API v3"
    override val supportsLiveOptionChain: Boolean = true
    override val supportsFullUniverse: Boolean = true

    private val hasCredentials: Boolean
        get() = appId.isNotBlank() && accessToken.isNotBlank()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val moshi: Moshi by lazy {
        Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    }

    override suspend fun refreshMarket(
        market: MarketUniverse,
        currentStocks: List<StockItem>,
        fallbackIndices: List<IndexTicker>
    ): LiveRefreshSummary = MarketDataService.refreshMarket(market, currentStocks, fallbackIndices)

    override suspend fun fetchOptionChain(symbol: String, market: MarketUniverse): OptionChainResult =
        withContext(Dispatchers.IO) {
            if (market != MarketUniverse.NSE) {
                return@withContext OptionChainResult.Error("FYERS API v3 supports NSE symbols only.")
            }
            if (!hasCredentials) {
                return@withContext OptionChainResult.Error(
                    "FYERS API v3 credentials not configured yet (set App ID + Access Token to enable)."
                )
            }
            val cleanSym = symbol.trim().uppercase()
            val fyersSym = toFyersSymbol(cleanSym)
            val encoded = java.net.URLEncoder.encode(fyersSym, "UTF-8")
            val url = "https://api-t1.fyers.in/data/options-chain-v3?symbol=$encoded&strikecount=10&greeks=1"

            try {
                val req = Request.Builder()
                    .url(url)
                    .header("Authorization", "${appId.trim()}:${accessToken.trim()}")
                    .header("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext OptionChainResult.Error(
                            "FYERS option chain HTTP ${resp.code}. Check token expiry."
                        )
                    }
                    val parsed = parseFyersOptionChainJson(
                        symbol = cleanSym,
                        jsonText = body,
                        lotSize = FnoCatalog.officialLotSize(cleanSym)
                    )
                    if (parsed != null) {
                        OptionChainResult.Success(parsed)
                    } else {
                        OptionChainResult.Error("FYERS returned empty or invalid option chain payload for $cleanSym.")
                    }
                }
            } catch (e: Exception) {
                OptionChainResult.Error("FYERS API unreachable (${e.javaClass.simpleName}).")
            }
        }

    companion object {
        private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

        fun toFyersSymbol(symbol: String): String = when (symbol.uppercase()) {
            "NIFTY" -> "NSE:NIFTY50-INDEX"
            "BANKNIFTY" -> "NSE:NIFTYBANK-INDEX"
            "FINNIFTY" -> "NSE:FINNIFTY-INDEX"
            "MIDCPNIFTY" -> "NSE:MIDCPNIFTY-INDEX"
            else -> "NSE:${symbol.uppercase()}-EQ"
        }

        /**
         * Parses FYERS API v3 `/data/options-chain-v3` JSON response into a live [FnoSnapshot].
         */
        @Suppress("UNCHECKED_CAST")
        internal fun parseFyersOptionChainJson(
            symbol: String,
            jsonText: String,
            lotSize: Int
        ): FnoSnapshot? {
            if (jsonText.isBlank()) return null
            return try {
                val adapter = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build().adapter(Map::class.java)
                val root = adapter.fromJson(jsonText) ?: return null
                if (root["s"]?.toString() != "ok") return null
                val dataNode = (root["data"] as? Map<*, *>) ?: root
                val chain = dataNode["optionsChain"] as? List<*> ?: return null
                if (chain.isEmpty()) return null

                var spot = 0.0
                var futuresPrice = 0.0
                data class OptLeg(val oi: Double, val oiChg: Double, val ltp: Double, val iv: Double)
                val calls = mutableMapOf<Double, OptLeg>()
                val puts = mutableMapOf<Double, OptLeg>()

                for (entry in chain) {
                    val m = entry as? Map<*, *> ?: continue
                    val strike = (m["strike_price"] as? Number)?.toDouble() ?: continue
                    val ltp = (m["ltp"] as? Number)?.toDouble() ?: 0.0
                    if (strike < 0.0) {
                        spot = ltp
                        futuresPrice = (m["fp"] as? Number)?.toDouble() ?: 0.0
                        continue
                    }
                    val oi = (m["oi"] as? Number)?.toDouble() ?: 0.0
                    val oiChg = (m["oich"] as? Number)?.toDouble() ?: 0.0
                    val greeks = m["greeks"] as? Map<*, *>
                    val iv = (greeks?.get("iv") as? Number)?.toDouble() ?: 0.0
                    when (m["option_type"]?.toString()?.uppercase()) {
                        "CE" -> calls[strike] = OptLeg(oi, oiChg, ltp, iv)
                        "PE" -> puts[strike] = OptLeg(oi, oiChg, ltp, iv)
                    }
                }

                val strikes = (calls.keys + puts.keys).sorted()
                if (strikes.isEmpty()) return null
                if (spot <= 0.0) spot = strikes[strikes.size / 2]

                val totalCallOi = ((dataNode["callOi"] as? Number)?.toDouble())
                    ?: calls.values.sumOf { it.oi }
                val totalPutOi = ((dataNode["putOi"] as? Number)?.toDouble())
                    ?: puts.values.sumOf { it.oi }
                val totalCallChg = calls.values.sumOf { it.oiChg }
                val totalPutChg = puts.values.sumOf { it.oiChg }
                val pcr = if (totalCallOi > 0.0) totalPutOi / totalCallOi else 1.0
                val callWall = calls.maxByOrNull { it.value.oi }?.key ?: spot
                val putWall = puts.maxByOrNull { it.value.oi }?.key ?: spot

                val maxPain = strikes.minByOrNull { settle ->
                    strikes.sumOf { k ->
                        val cPayout = maxOf(0.0, settle - k) * (calls[k]?.oi ?: 0.0)
                        val pPayout = maxOf(0.0, k - settle) * (puts[k]?.oi ?: 0.0)
                        cPayout + pPayout
                    }
                } ?: spot

                val atmIdx = strikes.indices.minByOrNull { abs(strikes[it] - spot) } ?: 0
                val atmStrike = strikes[atmIdx]
                val ivList = listOfNotNull(
                    calls[atmStrike]?.iv?.takeIf { it > 0.0 },
                    puts[atmStrike]?.iv?.takeIf { it > 0.0 }
                )
                val atmIv = if (ivList.isNotEmpty()) ivList.average() else 0.0

                val lo = (atmIdx - 3).coerceAtLeast(0)
                val hi = (atmIdx + 3).coerceAtMost(strikes.lastIndex)
                val strikeRows = (lo..hi).map { idx ->
                    val k = strikes[idx]
                    val ce = calls[k]
                    val pe = puts[k]
                    OptionStrikeRow(
                        strike = k,
                        isAtm = idx == atmIdx,
                        callOiLakhs = ((ce?.oi ?: 0.0) / 100_000.0).toFloat(),
                        putOiLakhs = ((pe?.oi ?: 0.0) / 100_000.0).toFloat(),
                        callLtp = ce?.ltp ?: 0.0,
                        putLtp = pe?.ltp ?: 0.0,
                        callIv = ce?.iv ?: 0.0,
                        putIv = pe?.iv ?: 0.0
                    )
                }

                val expiryList = dataNode["expiryData"] as? List<*>
                val nearestDate = (expiryList?.firstOrNull() as? Map<*, *>)?.get("date")?.toString().orEmpty()
                val expiryLabel = if (nearestDate.isNotBlank()) "Expiry • $nearestDate" else "Nearest Expiry"
                val basisPct = if (spot > 0.0 && futuresPrice > 0.0) ((futuresPrice - spot) / spot) * 100.0 else 0.0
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

                FnoSnapshot(
                    symbol = symbol,
                    market = MarketUniverse.NSE,
                    spotPrice = spot,
                    lotSize = lotSize,
                    expiryLabel = expiryLabel,
                    pcr = pcr,
                    bias = bias,
                    maxPain = maxPain,
                    callWall = callWall,
                    putWall = putWall,
                    ivRank = atmIv.toInt().coerceIn(0, 100),
                    futuresBasisPct = basisPct,
                    buildupLabel = buildup,
                    strikes = strikeRows,
                    asOfLabel = "FYERS LIVE • ${timeFmt.format(Date())}",
                    isLiveData = true,
                    atmIvPct = if (atmIv > 0.0) atmIv else null,
                    fetchedAtMillis = System.currentTimeMillis()
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
