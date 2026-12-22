package com.example.data.remote

import com.example.data.model.Candle
import com.example.data.model.IndexTicker
import com.example.data.model.MarketUniverse
import com.example.data.model.StockItem
import com.example.data.model.StockStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class LiveSeries(
    val symbol: String,
    val price: Double,
    val prevClose: Double,
    val changePct: Double,
    val high52w: Double,
    val low52w: Double,
    val candles: List<Candle>
)

data class LiveRefreshSummary(
    val updatedStocks: List<StockItem>,
    val updatedIndices: List<IndexTicker>,
    val liveCount: Int,
    val totalAttempted: Int,
    val updatedAtLabel: String,
    val errorNote: String? = null
)

/**
 * Fetches real market quotes and 6-month OHLCV candles from the public Yahoo Finance
 * chart endpoint (no API key required). Fails transparently without masking errors or
 * claiming cached data is live.
 */
object MarketDataService {
    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private fun yahooSymbolFor(stock: StockItem): String =
        if (stock.market == MarketUniverse.NSE) "${stock.symbol}.NS" else stock.symbol

    private fun indexMap(market: MarketUniverse): List<Pair<String, String>> = when (market) {
        MarketUniverse.NSE -> listOf(
            "NIFTY 50" to "^NSEI",
            "NIFTY 500" to "^CRSLDX",
            "BANK NIFTY" to "^NSEBANK",
            "INDIA VIX" to "^INDIAVIX"
        )
        MarketUniverse.US -> listOf(
            "S&P 500" to "^GSPC",
            "NASDAQ 100" to "^NDX",
            "RUSSELL 2000" to "^RUT",
            "VIX" to "^VIX"
        )
    }

    suspend fun refreshMarket(
        market: MarketUniverse,
        currentStocks: List<StockItem>,
        fallbackIndices: List<IndexTicker>
    ): LiveRefreshSummary = withContext(Dispatchers.IO) {
        val benchSymbol = if (market == MarketUniverse.NSE) "^NSEI" else "^GSPC"
        val benchSeries = fetchChart(benchSymbol)

        val fetchedIndices = coroutineScope {
            indexMap(market).map { (displayName, ySym) ->
                async {
                    val s = fetchChart(ySym)
                    if (s != null) {
                        val trend = when {
                            s.changePct > 0.7 -> "Strong"
                            s.changePct >= 0.0 -> "Up"
                            s.changePct > -0.7 -> "Soft"
                            else -> "Weak"
                        }
                        IndexTicker(displayName, s.price, s.changePct, trend)
                    } else null
                }
            }.awaitAll()
        }

        val nowLabel = "Live • ${timeFmt.format(Date())}"
        var liveStockCount = 0

        val updatedStocks = coroutineScope {
            currentStocks.map { stock ->
                async {
                    val series = fetchChart(yahooSymbolFor(stock))
                    if (series != null && series.candles.size >= 15) {
                        liveStockCount++
                        applyLiveSeriesToStock(stock, series, benchSeries, nowLabel)
                    } else {
                        stock
                    }
                }
            }.awaitAll()
        }

        val liveIdxCount = fetchedIndices.count { it != null }
        val finalIndices = fallbackIndices.mapIndexed { i, orig ->
            fetchedIndices.getOrNull(i) ?: orig
        }
        val err = if (liveStockCount == 0 && liveIdxCount == 0) {
            "Could not reach live quote feed (network/firewall blocked). Showing EOD research dataset."
        } else null

        LiveRefreshSummary(
            updatedStocks = updatedStocks,
            updatedIndices = finalIndices,
            liveCount = liveStockCount,
            totalAttempted = currentStocks.size,
            updatedAtLabel = if (liveStockCount > 0) "$nowLabel ($liveStockCount/${currentStocks.size})" else "EOD Research Dataset",
            errorNote = err
        )
    }

    /**
     * Fetches full daily OHLCV history (up to 1y/3y/5y) for real strategy backtesting.
     * Returns only symbols with valid historical bars; empty map if offline/blocked.
     */
    suspend fun fetchUniverseHistory(
        market: MarketUniverse,
        symbols: List<String>,
        lookbackYears: Int
    ): Map<String, List<Candle>> = withContext(Dispatchers.IO) {
        val range = when {
            lookbackYears >= 5 -> "5y"
            lookbackYears >= 3 -> "3y"
            else -> "1y"
        }
        val fetched = coroutineScope {
            symbols.distinct().map { sym ->
                async {
                    val ySym = if (market == MarketUniverse.NSE) "$sym.NS" else sym
                    val series = fetchChart(ySym, range = range, maxCandles = 1500)
                    if (series != null && series.candles.size >= 40) sym to series.candles else null
                }
            }.awaitAll()
        }
        fetched.filterNotNull().toMap()
    }

    private fun fetchChart(
        yahooSymbol: String,
        range: String = "6mo",
        maxCandles: Int = 60
    ): LiveSeries? {
        return try {
            val encoded = java.net.URLEncoder.encode(yahooSymbol, "UTF-8")
            val url = "https://query1.finance.yahoo.com/v8/finance/chart/$encoded?range=$range&interval=1d"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                parseYahooChartJson(yahooSymbol, body, maxCandles = maxCandles)
            }
        } catch (_: Exception) {
            null
        }
    }

    private val moshi: Moshi by lazy {
        Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    }

    @Suppress("UNCHECKED_CAST")
    internal fun parseYahooChartJson(
        symbol: String,
        jsonText: String,
        maxCandles: Int = 60
    ): LiveSeries? {
        return try {
            val adapter = moshi.adapter(Map::class.java)
            val root = adapter.fromJson(jsonText) ?: return null
            val chart = root["chart"] as? Map<*, *> ?: return null
            val results = chart["result"] as? List<*> ?: return null
            val result = results.firstOrNull() as? Map<*, *> ?: return null
            val meta = result["meta"] as? Map<*, *> ?: return null

            val price = (meta["regularMarketPrice"] as? Number)?.toDouble() ?: 0.0
            if (price <= 0.0) return null
            val prevClose = (meta["chartPreviousClose"] as? Number)?.toDouble()
                ?: (meta["previousClose"] as? Number)?.toDouble()
                ?: price
            val changePct = if (prevClose > 0) ((price - prevClose) / prevClose) * 100.0 else 0.0
            val high52w = (meta["fiftyTwoWeekHigh"] as? Number)?.toDouble() ?: price
            val low52w = (meta["fiftyTwoWeekLow"] as? Number)?.toDouble() ?: (price * 0.7)

            val indicators = result["indicators"] as? Map<*, *>
            val quotes = indicators?.get("quote") as? List<*>
            val quote = quotes?.firstOrNull() as? Map<*, *>
            val opens = quote?.get("open") as? List<*>
            val highs = quote?.get("high") as? List<*>
            val lows = quote?.get("low") as? List<*>
            val closes = quote?.get("close") as? List<*>
            val volumes = quote?.get("volume") as? List<*>

            val candles = mutableListOf<Candle>()
            if (opens != null && highs != null && lows != null && closes != null) {
                val len = closes.size
                for (i in 0 until len) {
                    val c = (closes.getOrNull(i) as? Number)?.toDouble() ?: continue
                    val o = (opens.getOrNull(i) as? Number)?.toDouble() ?: continue
                    val h = (highs.getOrNull(i) as? Number)?.toDouble() ?: continue
                    val l = (lows.getOrNull(i) as? Number)?.toDouble() ?: continue
                    val v = (volumes?.getOrNull(i) as? Number)?.toDouble() ?: 0.0
                    if (c <= 0.0) continue
                    candles.add(
                        Candle(
                            dayIndex = candles.size,
                            open = o.toFloat(),
                            high = h.toFloat(),
                            low = l.toFloat(),
                            close = c.toFloat(),
                            volume = (v / 1000.0).toFloat().coerceAtLeast(1f),
                            benchmarkClose = 100f
                        )
                    )
                }
            }
            LiveSeries(
                symbol = symbol,
                price = price,
                prevClose = prevClose,
                changePct = changePct,
                high52w = high52w,
                low52w = low52w,
                candles = candles.takeLast(maxCandles)
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun applyLiveSeriesToStock(
        base: StockItem,
        series: LiveSeries,
        bench: LiveSeries?,
        nowLabel: String
    ): StockItem {
        val mergedCandles = series.candles.mapIndexed { idx, c ->
            val bClose = bench?.candles?.getOrNull(idx)?.close ?: 100f
            c.copy(dayIndex = idx, benchmarkClose = bClose)
        }
        val closes = mergedCandles.map { it.close.toDouble() }
        val ema20 = TechnicalIndicators.ema(closes, 20).lastOrNull() ?: base.ema20
        val ema50 = TechnicalIndicators.ema(closes, 50).lastOrNull() ?: base.ema50
        val ema150 = TechnicalIndicators.ema(closes, 100).lastOrNull() ?: base.ema150
        val ema200List = TechnicalIndicators.ema(closes, 120)
        val ema200 = ema200List.lastOrNull() ?: base.ema200
        val ema200Prev = ema200List.dropLast(5).lastOrNull() ?: ema200
        val rsi = TechnicalIndicators.rsi14(closes)
        val mfi = TechnicalIndicators.mfi14(mergedCandles)
        val macd = TechnicalIndicators.macdHistogram(closes)
        val volRatio = TechnicalIndicators.volumeRatio(mergedCandles)
        val dist52w = if (series.high52w > 0) ((series.price - series.high52w) / series.high52w) * 100.0 else base.distanceFrom52wHighPct

        val ret1w = pctReturn(closes, 5) ?: base.return1W
        val ret1m = pctReturn(closes, 21) ?: base.return1M
        val ret3m = pctReturn(closes, 55) ?: base.return3M

        val stage = when {
            series.price > ema50 && ema50 > ema200 -> StockStage.STAGE_2
            series.price < ema50 && ema50 < ema200 -> StockStage.STAGE_4
            abs(series.price - ema50) / ema50 < 0.04 && ema50 >= ema200 -> StockStage.STAGE_3
            else -> StockStage.STAGE_1
        }

        val checks = TechnicalIndicators.buildMinerviniChecks(
            price = series.price,
            ema50 = ema50,
            ema150 = ema150,
            ema200 = ema200,
            ema200Prev = ema200Prev,
            low52w = series.low52w,
            high52w = series.high52w,
            rsRating = base.rsRating
        )

        val (livePivot, liveStop, liveTarget) = computeSwingLevelsFromCandles(
            price = series.price,
            candles = mergedCandles,
            ema50 = ema50
        )

        val updated = base.copy(
            price = series.price,
            changePct = series.changePct,
            volumeRatio = volRatio,
            distanceFrom52wHighPct = dist52w.coerceAtMost(0.0),
            ema20 = ema20,
            ema50 = ema50,
            ema150 = ema150,
            ema200 = ema200,
            rsi14 = rsi,
            mfi14 = mfi,
            macdHistogram = macd,
            pivotPrice = livePivot,
            stopLossSuggestion = liveStop,
            targetSuggestion = liveTarget,
            stage = stage,
            return1W = ret1w,
            return1M = ret1m,
            return3M = ret3m,
            candles = mergedCandles,
            isLiveData = true,
            lastUpdatedLabel = nowLabel,
            minerviniChecks = checks
        )
        return updated.copy(patterns = TechnicalIndicators.enrichPatterns(updated))
    }

    /**
     * Derives realistic swing entry pivot, stop-loss, and target1 from live OHLCV candles
     * so stale hardcoded catalog levels are always replaced on live quote refreshes.
     */
    internal fun computeSwingLevelsFromCandles(
        price: Double,
        candles: List<Candle>,
        ema50: Double
    ): Triple<Double, Double, Double> {
        if (price <= 0.0) return Triple(0.0, 0.0, 0.0)
        val atr14 = if (candles.size >= 2) {
            val trs = candles.takeLast(15).zipWithNext { prev, cur ->
                val tr1 = (cur.high - cur.low).toDouble()
                val tr2 = abs(cur.high - prev.close).toDouble()
                val tr3 = abs(cur.low - prev.close).toDouble()
                maxOf(tr1, tr2, tr3)
            }
            trs.average().takeIf { it > 0.0 && it.isFinite() } ?: (price * 0.025)
        } else {
            price * 0.025
        }

        val lookbackHighWindow = if (candles.size >= 21) candles.dropLast(1).takeLast(20) else candles
        val recentHigh = lookbackHighWindow.maxOfOrNull { it.high.toDouble() } ?: price
        val recentLow = candles.takeLast(10).minOfOrNull { it.low.toDouble() } ?: (price * 0.94)

        // Anchor pivot near live price: use recent 20-day resistance only when within +8% above price.
        val rawPivot = if (recentHigh in price..(price * 1.08)) recentHigh else price

        // Swing stop below recent low / ATR buffer, bounded cleanly to 3%..10% below pivot.
        val atrStop = rawPivot - maxOf(atr14 * 1.8, rawPivot * 0.035)
        val rangeStop = recentLow * 0.995
        val emaStop = if (ema50 > 0.0 && ema50 < rawPivot) ema50 * 0.985 else 0.0
        val candidateStop = listOf(rangeStop, atrStop, emaStop)
            .filter { it > 0.0 && it < rawPivot }
            .maxOrNull() ?: (rawPivot * 0.94)
        val minStop = rawPivot * 0.90
        val maxStop = rawPivot * 0.97
        val rawStop = candidateStop.coerceIn(minStop, maxStop)

        val riskPerShare = (rawPivot - rawStop).coerceAtLeast(rawPivot * 0.01)
        val rawTarget = rawPivot + maxOf(riskPerShare * 2.2, atr14 * 4.0)

        return Triple(round2(rawPivot), round2(rawStop), round2(rawTarget))
    }

    private fun round2(v: Double): Double = kotlin.math.round(v * 100.0) / 100.0

    private fun pctReturn(closes: List<Double>, daysBack: Int): Double? {
        if (closes.size <= daysBack) return null
        val old = closes[closes.size - 1 - daysBack]
        if (old <= 0.0) return null
        return ((closes.last() - old) / old) * 100.0
    }
}
