package com.example.data.local

import com.example.data.model.BacktestPoint
import com.example.data.model.BacktestResult
import com.example.data.model.Candle
import com.example.data.model.IndexTicker
import com.example.data.model.MarketBreadthSnapshot
import com.example.data.model.MarketRegime
import com.example.data.model.MarketUniverse
import com.example.data.model.QuarterlyMetric
import com.example.data.model.RrgQuadrant
import com.example.data.model.SectorRrgPoint
import com.example.data.model.SectorRrgTrailPoint
import com.example.data.model.StockItem
import com.example.data.model.StockStage
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

object MarketCatalog {

    val categorizedPatterns: Map<com.example.data.model.ScannerCategory, List<String>> = mapOf(
        com.example.data.model.ScannerCategory.MARKETLENS to listOf(
            "Growth at a Discount",
            "Income + Safety",
            "Momentum + Breakout",
            "Quality & Safety",
            "Value Growth",
            "High Dividend + Low P/E",
            "High Promoter + High EPS",
            "Low Debt Compounders",
            "20 DMA > 50 DMA",
            "High Dividend Cover"
        ),
        com.example.data.model.ScannerCategory.PATTERNS to listOf(
            "VCP",
            "VCP Coiling",
            "Darvas Box",
            "Cup & Handle",
            "High Tight Flag",
            "Flat Base",
            "Rounding Bottom",
            "IPO Base",
            "Base Formation",
            "Structural Breakout",
            "Near Pivot",
            "Weekly Breakout",
            "52W High Breakout",
            "Demand Zone"
        ),
        com.example.data.model.ScannerCategory.MOMENTUM to listOf(
            "Minervini 8-Pt",
            "Stage 2 Uptrend",
            "RS Acceleration",
            "RS Line New High",
            "52-Week High Leaders",
            "Momentum Continuation",
            "Momentum Buildup",
            "Early Momentum",
            "50 EMA Pullback",
            "Pullback Retest",
            "Golden Cross",
            "Weekly CPR Breakout",
            "MFI Crossover"
        ),
        com.example.data.model.ScannerCategory.INTRADAY to listOf(
            "Pocket Pivot",
            "Episodic Pivot",
            "Intraday EP",
            "Delayed EP",
            "Volume Surge",
            "Fresh Breakouts Today",
            "Gap & Range",
            "Intraday RS Movers",
            "Price-Vol Participation",
            "Opening Range Context",
            "Downside Risk Monitor"
        ),
        com.example.data.model.ScannerCategory.CANDLES to listOf(
            "Bullish Engulfing",
            "Hammer",
            "Inside Bar",
            "Doji",
            "Shooting Star"
        )
    )

    val allPatternTags: List<String> = categorizedPatterns.values.flatten().distinct()

    fun patternsForCategory(category: com.example.data.model.ScannerCategory): List<String> =
        if (category == com.example.data.model.ScannerCategory.ALL) allPatternTags
        else categorizedPatterns[category].orEmpty()

    val strategyNames = listOf(
        "VCP Breakout",
        "Stage 2 + RS ≥ 85",
        "Darvas Box",
        "Pocket Pivot",
        "50 EMA Pullback",
        "Golden Cross"
    )

    fun breadthSnapshot(market: MarketUniverse): MarketBreadthSnapshot = when (market) {
        MarketUniverse.NSE -> MarketBreadthSnapshot(
            market = MarketUniverse.NSE,
            asOfLabel = "EOD Research Dataset",
            healthScore = 71,
            regime = MarketRegime.RISK_ON,
            indices = listOf(
                IndexTicker("NIFTY 50", 24865.4, 0.84, "Uptrend"),
                IndexTicker("NIFTY 500", 22940.1, 1.12, "Stage 2"),
                IndexTicker("BANK NIFTY", 52418.7, 0.46, "Basing"),
                IndexTicker("INDIA VIX", 13.42, -4.18, "Low Vol")
            ),
            pctAbove20Ema = 64,
            pctAbove50Ema = 68,
            pctAbove200Ema = 74,
            advances = 312,
            declines = 188,
            new52wHighs = 46,
            new52wLows = 9,
            distributionDays = 2,
            stage1Pct = 18,
            stage2Pct = 51,
            stage3Pct = 14,
            stage4Pct = 17,
            up4PctToday = 28,
            down4PctToday = 7,
            breadthHistory = listOf(48f, 51f, 50f, 54f, 57f, 56f, 60f, 62f, 59f, 63f, 65f, 64f, 66f, 68f, 67f, 69f, 70f, 68f, 70f, 71f),
            pctAbove10Ema = 61
        )
        MarketUniverse.US -> MarketBreadthSnapshot(
            market = MarketUniverse.US,
            asOfLabel = "EOD Research Dataset",
            healthScore = 62,
            regime = MarketRegime.CAUTION,
            indices = listOf(
                IndexTicker("S&P 500", 5948.2, 0.31, "Consolidating"),
                IndexTicker("NASDAQ 100", 21104.5, 0.67, "Stage 2"),
                IndexTicker("RUSSELL 2000", 2284.9, -0.42, "Pullback"),
                IndexTicker("VIX", 16.85, 2.15, "Moderate")
            ),
            pctAbove20Ema = 52,
            pctAbove50Ema = 57,
            pctAbove200Ema = 65,
            advances = 812,
            declines = 688,
            new52wHighs = 84,
            new52wLows = 31,
            distributionDays = 4,
            stage1Pct = 22,
            stage2Pct = 42,
            stage3Pct = 19,
            stage4Pct = 17,
            up4PctToday = 41,
            down4PctToday = 24,
            breadthHistory = listOf(66f, 67f, 64f, 62f, 60f, 58f, 61f, 63f, 59f, 57f, 58f, 60f, 62f, 61f, 59f, 60f, 63f, 61f, 61f, 62f),
            pctAbove10Ema = 47
        )
    }

    fun sectors(market: MarketUniverse): List<SectorRrgPoint> = when (market) {
        MarketUniverse.NSE -> listOf(
            rrg("Defence & Aero", market, 104.8f, 102.6f, 1.9, 4.4, 11.2, 24.8, 86, 78,
                listOf(101.2f to 100.8f, 102.4f to 101.4f, 103.5f to 102.0f, 104.8f to 102.6f)),
            rrg("Capital Goods", market, 103.1f, 101.7f, 1.4, 3.1, 8.6, 18.4, 79, 71,
                listOf(100.4f to 100.2f, 101.3f to 100.9f, 102.2f to 101.3f, 103.1f to 101.7f)),
            rrg("Pharma & Health", market, 101.9f, 103.2f, 1.1, 2.7, 7.9, 14.5, 74, 68,
                listOf(98.9f to 100.9f, 99.8f to 101.8f, 100.9f to 102.5f, 101.9f to 103.2f)),
            rrg("IT Services", market, 98.4f, 102.3f, 0.9, 2.2, 5.1, 9.2, 62, 64,
                listOf(95.9f to 99.1f, 96.7f to 100.4f, 97.6f to 101.4f, 98.4f to 102.3f)),
            rrg("Auto & EV", market, 102.4f, 99.1f, -0.3, 0.4, 3.2, 13.7, 61, 52,
                listOf(103.1f to 101.6f, 103.0f to 100.8f, 102.7f to 99.9f, 102.4f to 99.1f)),
            rrg("Power & Energy", market, 101.1f, 98.6f, -0.6, -0.8, 1.9, 11.4, 58, 47,
                listOf(102.3f to 100.9f, 102.0f to 100.0f, 101.5f to 99.3f, 101.1f to 98.6f)),
            rrg("PSU Banks", market, 97.2f, 97.8f, -1.2, -2.5, -3.9, 2.1, 38, 34,
                listOf(99.4f to 99.3f, 98.7f to 98.8f, 97.9f to 98.3f, 97.2f to 97.8f)),
            rrg("Metals & Mining", market, 96.4f, 101.5f, 0.7, 1.6, 2.8, 6.4, 54, 59,
                listOf(94.8f to 98.1f, 95.3f to 99.4f, 95.8f to 100.5f, 96.4f to 101.5f)),
            rrg("FMCG", market, 96.9f, 96.8f, -0.8, -1.4, -2.7, -1.2, 33, 31,
                listOf(98.3f to 98.0f, 97.8f to 97.6f, 97.3f to 97.2f, 96.9f to 96.8f)),
            rrg("Realty", market, 103.8f, 100.7f, 1.2, 2.9, 7.1, 19.6, 72, 65,
                listOf(102.1f to 101.9f, 102.8f to 101.4f, 103.3f to 101.0f, 103.8f to 100.7f))
        )
        MarketUniverse.US -> listOf(
            rrg("Semiconductors", market, 104.2f, 102.1f, 1.6, 3.8, 9.7, 22.1, 76, 72,
                listOf(101.1f to 100.3f, 102.2f to 101.0f, 103.3f to 101.6f, 104.2f to 102.1f)),
            rrg("Software & AI", market, 102.6f, 102.8f, 1.3, 3.0, 8.2, 16.9, 71, 69,
                listOf(99.2f to 100.6f, 100.4f to 101.5f, 101.5f to 102.2f, 102.6f to 102.8f)),
            rrg("Industrials", market, 101.4f, 99.4f, -0.2, 0.7, 3.1, 10.5, 63, 54,
                listOf(101.9f to 101.1f, 101.8f to 100.5f, 101.6f to 99.9f, 101.4f to 99.4f)),
            rrg("Financials", market, 102.1f, 100.8f, 0.6, 1.5, 5.4, 14.2, 69, 61,
                listOf(100.4f to 100.0f, 101.0f to 100.3f, 101.6f to 100.6f, 102.1f to 100.8f)),
            rrg("Healthcare", market, 97.6f, 101.9f, 0.8, 1.9, 4.1, 6.8, 56, 62,
                listOf(95.6f to 98.7f, 96.3f to 99.9f, 97.0f to 101.0f, 97.6f to 101.9f)),
            rrg("Energy", market, 96.8f, 97.4f, -1.1, -2.3, -4.6, -2.9, 34, 30,
                listOf(98.9f to 99.1f, 98.1f to 98.4f, 97.4f to 97.9f, 96.8f to 97.4f)),
            rrg("Consumer Disc.", market, 100.9f, 98.8f, -0.5, -0.3, 1.7, 7.6, 52, 46,
                listOf(101.6f to 100.4f, 101.4f to 99.8f, 101.1f to 99.3f, 100.9f to 98.8f)),
            rrg("Utilities", market, 98.2f, 102.4f, 0.5, 1.8, 4.3, 8.9, 59, 63,
                listOf(96.0f to 99.6f, 96.8f to 100.6f, 97.5f to 101.5f, 98.2f to 102.4f)),
            rrg("Materials", market, 96.1f, 98.2f, -0.7, -1.2, -2.1, 1.4, 41, 38,
                listOf(97.7f to 99.4f, 97.1f to 99.0f, 96.6f to 98.6f, 96.1f to 98.2f))
        )
    }

    private fun rrg(
        name: String,
        market: MarketUniverse,
        ratio: Float,
        momentum: Float,
        r1d: Double,
        r1w: Double,
        r1m: Double,
        r3m: Double,
        b50: Int,
        adv: Int,
        trailPairs: List<Pair<Float, Float>>
    ): SectorRrgPoint {
        val quad = when {
            ratio >= 100f && momentum >= 100f -> RrgQuadrant.LEADING
            ratio >= 100f && momentum < 100f -> RrgQuadrant.WEAKENING
            ratio < 100f && momentum < 100f -> RrgQuadrant.LAGGING
            else -> RrgQuadrant.IMPROVING
        }
        return SectorRrgPoint(
            name = name,
            market = market,
            rsRatio = ratio,
            rsMomentum = momentum,
            quadrant = quad,
            return1D = r1d,
            return1W = r1w,
            return1M = r1m,
            return3M = r3m,
            breadthAbove50EmaPct = b50,
            advancingPct = adv,
            trail = trailPairs.map { SectorRrgTrailPoint(it.first, it.second) }
        )
    }

    val allStocks: List<StockItem> by lazy { buildStocks() }

    fun stocksFor(market: MarketUniverse): List<StockItem> = allStocks.filter { it.market == market }

    fun findStock(symbol: String): StockItem? = allStocks.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }

    /**
     * Computes live market breadth metrics directly from live-refreshed stocks so UI & risk
     * auditors never rely on stale hardcoded breadth snapshots when live data is available.
     */
    fun computeLiveBreadth(
        market: MarketUniverse,
        stocks: List<StockItem>,
        liveIndices: List<IndexTicker>? = null,
        liveLabel: String? = null
    ): MarketBreadthSnapshot {
        val base = breadthSnapshot(market)
        val liveStocks = stocks.filter { it.market == market && it.isLiveData }
        if (liveStocks.isEmpty()) {
            return if (liveIndices != null && liveLabel != null) {
                base.copy(
                    indices = liveIndices,
                    asOfLabel = liveLabel,
                    isLiveData = liveLabel.startsWith("Live") || liveLabel.startsWith("NSE MCP") || liveLabel.startsWith("Yahoo")
                )
            } else base
        }

        val n = liveStocks.size.toDouble()
        val above20 = ((liveStocks.count { it.price > it.ema20 } / n) * 100.0).roundToInt().coerceIn(0, 100)
        val above50 = ((liveStocks.count { it.price > it.ema50 } / n) * 100.0).roundToInt().coerceIn(0, 100)
        val above200 = ((liveStocks.count { it.price > it.ema200 } / n) * 100.0).roundToInt().coerceIn(0, 100)
        val adv = liveStocks.count { it.changePct > 0.0 }
        val dec = liveStocks.count { it.changePct < 0.0 }
        val highs52 = liveStocks.count { it.distanceFrom52wHighPct >= -3.0 }
        val lows52 = liveStocks.count { it.distanceFrom52wHighPct <= -30.0 }
        val s1 = ((liveStocks.count { it.stage == StockStage.STAGE_1 } / n) * 100.0).roundToInt()
        val s2 = ((liveStocks.count { it.stage == StockStage.STAGE_2 } / n) * 100.0).roundToInt()
        val s3 = ((liveStocks.count { it.stage == StockStage.STAGE_3 } / n) * 100.0).roundToInt()
        val s4 = (100 - s1 - s2 - s3).coerceAtLeast(0)
        val up4 = liveStocks.count { it.changePct >= 4.0 }
        val down4 = liveStocks.count { it.changePct <= -4.0 }
        val advPct = ((adv.toDouble() / (adv + dec).coerceAtLeast(1)) * 100.0).roundToInt()
        val health = (above50 * 0.40 + above200 * 0.25 + s2 * 0.20 + advPct * 0.15).roundToInt().coerceIn(0, 100)
        val regime = when {
            health >= 62 && above50 >= 55 -> MarketRegime.RISK_ON
            health >= 40 -> MarketRegime.CAUTION
            else -> MarketRegime.RISK_OFF
        }
        val effectiveLabel = liveLabel ?: liveStocks.first().lastUpdatedLabel
        return base.copy(
            asOfLabel = effectiveLabel,
            healthScore = health,
            regime = regime,
            indices = liveIndices ?: base.indices,
            pctAbove10Ema = above20,
            pctAbove20Ema = above20,
            pctAbove50Ema = above50,
            pctAbove200Ema = above200,
            advances = adv,
            declines = dec,
            new52wHighs = highs52,
            new52wLows = lows52,
            stage1Pct = s1,
            stage2Pct = s2,
            stage3Pct = s3,
            stage4Pct = s4,
            up4PctToday = up4,
            down4PctToday = down4,
            isLiveData = true
        )
    }

    /** Updates sector returns, breadth, and advancing % from live constituent stocks when refreshed. */
    fun computeLiveSectors(market: MarketUniverse, stocks: List<StockItem>): List<SectorRrgPoint> {
        val baseSectors = sectors(market)
        val liveStocks = stocks.filter { it.market == market && it.isLiveData }
        if (liveStocks.isEmpty()) return baseSectors
        return baseSectors.map { sec ->
            val group = liveStocks.filter { it.sector.equals(sec.name, ignoreCase = true) }
            if (group.isEmpty()) sec else {
                val n = group.size.toDouble()
                val avg1d = group.map { it.changePct }.average()
                val avg1w = group.map { it.return1W }.average()
                val avg1m = group.map { it.return1M }.average()
                val avg3m = group.map { it.return3M }.average()
                val b50 = ((group.count { it.price > it.ema50 } / n) * 100.0).roundToInt()
                val adv = ((group.count { it.changePct >= 0.0 } / n) * 100.0).roundToInt()
                sec.copy(
                    return1D = (avg1d * 100.0).roundToInt() / 100.0,
                    return1W = (avg1w * 100.0).roundToInt() / 100.0,
                    return1M = (avg1m * 100.0).roundToInt() / 100.0,
                    return3M = (avg3m * 100.0).roundToInt() / 100.0,
                    breadthAbove50EmaPct = b50,
                    advancingPct = adv
                )
            }
        }
    }

    private fun buildStocks(): List<StockItem> = listOf(
        makeStock("HAL", "Hindustan Aeronautics", "Defence & Aero", "Aerospace", MarketUniverse.NSE,
            4682.5, 3.12, 2.4, 845.0, 96, 95, 92, StockStage.STAGE_2, -1.8, 4490.0, 4285.0, 3810.0,
            66.4, 28.5, 4710.0, 4410.0, 5350.0, listOf("VCP", "Stage 2", "52W High Breakout", "Pocket Pivot"),
            34.2, 21.8, 4.9, 12.6, 26.4, 48.2, 91.5, 96, 94, 90, 92, 88, 101),
        makeStock("BEL", "Bharat Electronics", "Defence & Aero", "Electronics", MarketUniverse.NSE,
            318.4, 2.45, 1.9, 612.0, 93, 91, 89, StockStage.STAGE_2, -2.9, 304.2, 291.8, 254.0,
            63.1, 4.2, 322.0, 298.0, 372.0, listOf("Darvas Box", "Stage 2", "Flat Base"),
            28.7, 19.4, 3.8, 9.4, 21.8, 42.1, 84.3, 92, 89, 86, 88, 85, 102),
        makeStock("TRENT", "Trent Ltd", "Realty", "Retail Growth", MarketUniverse.NSE,
            7248.0, 1.88, 1.6, 920.0, 97, 98, 94, StockStage.STAGE_2, -1.2, 6990.0, 6510.0, 5240.0,
            69.2, 41.0, 7310.0, 6820.0, 8290.0, listOf("High Tight Flag", "Stage 2", "52W High Breakout"),
            62.5, 48.1, 5.1, 14.2, 32.0, 61.5, 128.4, 98, 97, 89, 94, 93, 103),
        makeStock("DIXON", "Dixon Technologies", "Capital Goods", "EMS Mfg", MarketUniverse.NSE,
            15420.0, 4.15, 2.8, 780.0, 98, 97, 95, StockStage.STAGE_2, -0.8, 14680.0, 13840.0, 11220.0,
            71.4, 92.6, 15510.0, 14480.0, 17650.0, listOf("Episodic Pivot", "VCP", "Stage 2", "52W High Breakout"),
            54.8, 61.2, 7.6, 16.9, 36.2, 72.4, 142.8, 98, 98, 95, 92, 91, 104),
        makeStock("CGPOWER", "CG Power & Industrial", "Capital Goods", "Heavy Elec", MarketUniverse.NSE,
            764.2, 1.54, 1.5, 390.0, 88, 86, 84, StockStage.STAGE_2, -4.6, 742.0, 718.0, 632.0,
            58.7, 3.8, 780.0, 724.0, 895.0, listOf("Cup & Handle", "50 EMA Pullback", "Stage 2"),
            22.4, 18.6, 2.3, 6.4, 15.1, 29.8, 64.2, 86, 84, 78, 88, 81, 105),
        makeStock("SUNPHARMA", "Sun Pharmaceutical", "Pharma & Health", "Specialty Pharma", MarketUniverse.NSE,
            1892.0, 1.21, 1.4, 510.0, 89, 88, 86, StockStage.STAGE_2, -2.1, 1848.0, 1790.0, 1605.0,
            62.0, 11.4, 1915.0, 1798.0, 2140.0, listOf("Flat Base", "Stage 2", "Golden Cross"),
            24.9, 14.3, 2.9, 7.8, 17.5, 33.4, 58.6, 90, 85, 80, 90, 84, 106),
        makeStock("DIVISLAB", "Divi's Laboratories", "Pharma & Health", "API & CRAMS", MarketUniverse.NSE,
            5985.0, 2.08, 2.1, 465.0, 91, 90, 88, StockStage.STAGE_2, -1.5, 5810.0, 5495.0, 4680.0,
            65.8, 34.2, 6040.0, 5660.0, 6820.0, listOf("VCP", "Pocket Pivot", "Stage 2"),
            31.6, 23.2, 4.1, 11.3, 24.7, 46.8, 69.3, 92, 91, 88, 89, 83, 107),
        makeStock("PERSISTENT", "Persistent Systems", "IT Services", "Digital Eng", MarketUniverse.NSE,
            5640.0, 1.76, 1.7, 418.0, 87, 89, 85, StockStage.STAGE_2, -3.4, 5480.0, 5190.0, 4410.0,
            61.2, 22.7, 5720.0, 5320.0, 6540.0, listOf("Rounding Bottom", "Stage 2", "Demand Zone"),
            21.8, 17.9, 3.2, 8.9, 19.6, 35.1, 61.8, 87, 88, 82, 84, 83, 108),
        makeStock("COFORGE", "Coforge Ltd", "IT Services", "Cloud & BFSI", MarketUniverse.NSE,
            7815.0, 2.89, 2.3, 492.0, 90, 92, 87, StockStage.STAGE_2, -2.0, 7510.0, 7090.0, 6020.0,
            64.9, 39.4, 7880.0, 7340.0, 8960.0, listOf("Darvas Box", "Episodic Pivot", "Stage 2"),
            27.4, 22.1, 4.7, 13.4, 28.2, 41.9, 52.4, 89, 92, 87, 86, 80, 109),
        makeStock("M&M", "Mahindra & Mahindra", "Auto & EV", "SUV & EV", MarketUniverse.NSE,
            3042.0, -0.45, 0.9, 588.0, 84, 79, 77, StockStage.STAGE_2, -5.8, 3010.0, 2948.0, 2580.0,
            52.4, -2.1, 3120.0, 2910.0, 3560.0, listOf("50 EMA Pullback", "Demand Zone"),
            19.5, 13.8, 0.4, 2.9, 11.2, 24.5, 72.1, 81, 74, 71, 79, 82, 110),
        makeStock("DLF", "DLF Limited", "Realty", "Real Estate", MarketUniverse.NSE,
            872.5, 1.32, 1.6, 360.0, 81, 78, 76, StockStage.STAGE_2, -7.2, 854.0, 839.0, 790.0,
            56.9, 4.6, 898.0, 830.0, 1045.0, listOf("Cup & Handle", "Demand Zone"),
            26.1, 16.5, 2.1, 5.8, 9.4, 15.2, 34.8, 78, 75, 79, 80, 77, 111),
        makeStock("NTPC", "NTPC Limited", "Power & Energy", "Power Gen", MarketUniverse.NSE,
            396.2, -0.62, 0.8, 495.0, 76, 70, 68, StockStage.STAGE_3, -10.4, 402.5, 406.0, 378.0,
            46.1, -3.4, 424.0, 384.0, 488.0, listOf("Demand Zone"),
            11.2, 7.8, -1.2, -2.4, 4.1, 12.6, 39.4, 65, 62, 66, 68, 72, 112),
        makeStock("TATASTEEL", "Tata Steel", "Metals & Mining", "Steel", MarketUniverse.NSE,
            154.8, 1.05, 1.5, 640.0, 67, 72, 66, StockStage.STAGE_1, -15.6, 152.1, 151.4, 148.2,
            53.8, 1.2, 162.0, 146.5, 192.0, listOf("Rounding Bottom", "Golden Cross"),
            14.0, 8.9, 2.4, 4.9, 6.2, 1.8, 18.5, 62, 68, 74, 67, 61, 113),
        makeStock("SBIN", "State Bank of India", "PSU Banks", "Banking", MarketUniverse.NSE,
            828.4, -1.14, 1.1, 890.0, 69, 64, 62, StockStage.STAGE_3, -9.1, 836.0, 829.5, 792.0,
            44.8, -5.8, 868.0, 804.0, 965.0, listOf("50 EMA Pullback"),
            15.6, 11.4, -2.1, -1.8, 2.9, 9.7, 29.3, 60, 58, 65, 64, 74, 114),
        makeStock("HYUNDAI", "Hyundai Motor India", "Auto & EV", "Automobiles", MarketUniverse.NSE,
            1918.0, 2.34, 2.2, 425.0, 82, 85, 81, StockStage.STAGE_1, -6.5, 1865.0, 1842.0, 1810.0,
            59.4, 12.1, 1965.0, 1815.0, 2240.0, listOf("IPO Base", "VCP", "Pocket Pivot"),
            16.8, 12.4, 3.6, 8.1, 6.4, 8.2, 8.2, 77, 83, 86, 84, 79, 115),
        makeStock("HINDUNILVR", "Hindustan Unilever", "FMCG", "Consumer Staples", MarketUniverse.NSE,
            2412.0, -1.35, 1.2, 340.0, 38, 32, 39, StockStage.STAGE_4, -20.4, 2480.0, 2565.0, 2610.0,
            34.2, -16.8, 2610.0, 2320.0, 2750.0, emptyList(),
            2.4, 1.9, -2.8, -6.9, -11.4, -8.2, -4.1, 31, 29, 44, 38, 55, 116),

        // US Universe
        makeStock("NVDA", "NVIDIA Corp", "Semiconductors", "AI Accelerators", MarketUniverse.US,
            142.65, 2.48, 1.8, 4200.0, 96, 95, 93, StockStage.STAGE_2, -2.2, 138.4, 131.2, 114.6,
            65.4, 2.15, 145.0, 133.5, 168.0, listOf("VCP", "Stage 2", "52W High Breakout", "Pocket Pivot"),
            84.2, 78.6, 4.4, 11.8, 27.9, 49.4, 118.2, 96, 95, 91, 93, 97, 201),
        makeStock("AVGO", "Broadcom Inc", "Semiconductors", "Networking AI", MarketUniverse.US,
            218.4, 3.19, 2.5, 2150.0, 95, 96, 92, StockStage.STAGE_2, -1.4, 204.6, 189.2, 162.8,
            68.9, 5.4, 222.0, 201.0, 264.0, listOf("Episodic Pivot", "High Tight Flag", "Stage 2"),
            38.5, 44.1, 6.8, 19.2, 34.1, 52.8, 96.4, 95, 96, 94, 90, 91, 202),
        makeStock("PLTR", "Palantir Tech", "Software & AI", "AI Platforms", MarketUniverse.US,
            76.8, 2.05, 2.1, 1890.0, 99, 98, 94, StockStage.STAGE_2, -1.9, 71.2, 62.4, 41.8,
            70.1, 1.9, 78.5, 69.8, 95.0, listOf("High Tight Flag", "Darvas Box", "Stage 2"),
            51.2, 31.4, 5.9, 22.6, 61.3, 148.0, 268.5, 99, 98, 93, 91, 88, 203),
        makeStock("CRWD", "CrowdStrike", "Software & AI", "Cybersecurity", MarketUniverse.US,
            372.1, 1.62, 1.5, 1120.0, 88, 87, 85, StockStage.STAGE_2, -4.1, 358.4, 336.0, 312.5,
            61.7, 6.8, 381.0, 349.0, 442.0, listOf("Cup & Handle", "Stage 2", "50 EMA Pullback"),
            26.4, 29.1, 2.8, 8.5, 21.4, 14.2, 46.8, 86, 85, 81, 88, 87, 204),
        makeStock("MSFT", "Microsoft Corp", "Software & AI", "Cloud & AI", MarketUniverse.US,
            446.8, 0.74, 1.1, 2980.0, 79, 76, 78, StockStage.STAGE_2, -4.5, 439.2, 428.5, 416.0,
            56.8, 2.9, 456.0, 426.0, 512.0, listOf("Flat Base", "Golden Cross"),
            14.2, 15.8, 1.6, 4.2, 8.9, 7.6, 22.4, 79, 74, 73, 83, 86, 205),
        makeStock("JPM", "JPMorgan Chase", "Financials", "Money Center Bank", MarketUniverse.US,
            246.3, 0.92, 1.3, 1450.0, 86, 83, 84, StockStage.STAGE_2, -1.7, 241.0, 232.4, 210.8,
            60.5, 2.2, 250.0, 234.0, 282.0, listOf("Flat Base", "Stage 2", "52W High Breakout"),
            18.1, 11.4, 1.9, 5.1, 14.8, 25.4, 48.9, 86, 82, 79, 89, 84, 206),
        makeStock("VST", "Vistra Corp", "Utilities", "Power & Nuclear", MarketUniverse.US,
            154.9, 1.84, 1.7, 940.0, 97, 94, 91, StockStage.STAGE_2, -5.2, 148.2, 138.6, 106.4,
            61.9, 3.1, 162.0, 141.0, 198.0, listOf("VCP", "50 EMA Pullback", "Stage 2"),
            46.8, 39.2, 3.4, 9.6, 38.4, 74.1, 214.0, 95, 93, 88, 88, 85, 207),
        makeStock("LLY", "Eli Lilly & Co", "Healthcare", "Biopharma", MarketUniverse.US,
            814.2, 1.15, 1.4, 1680.0, 82, 78, 80, StockStage.STAGE_1, -14.2, 802.0, 811.4, 804.0,
            51.9, 4.1, 845.0, 778.0, 960.0, listOf("Rounding Bottom", "Demand Zone"),
            42.6, 36.4, 2.2, 3.9, -4.2, 1.8, 38.5, 76, 74, 80, 82, 92, 208),
        makeStock("CAT", "Caterpillar Inc", "Industrials", "Heavy Machinery", MarketUniverse.US,
            394.6, -0.38, 0.9, 760.0, 77, 73, 74, StockStage.STAGE_2, -6.1, 391.2, 385.0, 356.2,
            49.6, -1.4, 412.0, 376.0, 468.0, listOf("50 EMA Pullback"),
            9.4, 6.2, -0.8, 2.1, 8.3, 16.5, 34.2, 74, 70, 69, 77, 75, 209),
        makeStock("XOM", "Exxon Mobil", "Energy", "Integrated Oil", MarketUniverse.US,
            111.4, -1.28, 1.3, 980.0, 44, 38, 45, StockStage.STAGE_4, -12.1, 115.2, 117.8, 116.4,
            38.2, -1.6, 121.0, 107.0, 129.0, emptyList(),
            -4.2, -2.8, -2.4, -5.8, -6.1, -1.9, 6.2, 39, 36, 48, 43, 52, 210)
    )

    @Suppress("LongParameterList")
    private fun makeStock(
        symbol: String,
        name: String,
        sector: String,
        industry: String,
        market: MarketUniverse,
        price: Double,
        changePct: Double,
        volumeRatio: Double,
        avgTurnoverCr: Double,
        rsRating: Int,
        momentumRank: Int,
        seiScore: Int,
        stage: StockStage,
        dist52w: Double,
        ema20: Double,
        ema50: Double,
        ema200: Double,
        rsi14: Double,
        macd: Double,
        pivot: Double,
        stop: Double,
        target: Double,
        patterns: List<String>,
        epsYoY: Double,
        salesYoY: Double,
        r1w: Double,
        r1m: Double,
        r3m: Double,
        r6m: Double,
        r1y: Double,
        pTrend: Int,
        pMom: Int,
        pVol: Int,
        pStruct: Int,
        pFund: Int,
        seed: Int
    ): StockItem {
        val candles = generateCandles(price, stage, seed)
        val qMetrics = generateQuarterly(epsYoY, salesYoY, seed)
        val fund = fundamentalProfile(symbol)
        val mfi = com.example.data.remote.TechnicalIndicators.mfi14(candles)
        val ema150 = (ema50 + ema200) / 2.0
        val high52w = price / (1.0 + dist52w / 100.0).coerceAtLeast(0.4)
        val low52w = minOf(ema200 * 0.85, price * 0.62)
        val minerviniChecks = com.example.data.remote.TechnicalIndicators.buildMinerviniChecks(
            price = price,
            ema50 = ema50,
            ema150 = ema150,
            ema200 = ema200,
            ema200Prev = ema200 * (if (stage == StockStage.STAGE_4) 1.02 else 0.985),
            low52w = low52w,
            high52w = high52w,
            rsRating = rsRating
        )
        val baseItem = StockItem(
            symbol = symbol,
            name = name,
            sector = sector,
            industry = industry,
            market = market,
            price = price,
            changePct = changePct,
            volumeRatio = volumeRatio,
            avgTurnoverCr = avgTurnoverCr,
            rsRating = rsRating,
            momentumRank = momentumRank,
            seiScore = seiScore,
            stage = stage,
            distanceFrom52wHighPct = dist52w,
            ema20 = ema20,
            ema50 = ema50,
            ema150 = ema150,
            ema200 = ema200,
            rsi14 = rsi14,
            mfi14 = mfi,
            macdHistogram = macd,
            pivotPrice = pivot,
            stopLossSuggestion = stop,
            targetSuggestion = target,
            patterns = patterns,
            epsGrowthYoY = epsYoY,
            salesGrowthYoY = salesYoY,
            return1W = r1w,
            return1M = r1m,
            return3M = r3m,
            return6M = r6m,
            return1Y = r1y,
            pillarTrend = pTrend,
            pillarMomentum = pMom,
            pillarVolume = pVol,
            pillarStructure = pStruct,
            pillarFundamentals = pFund,
            quarterlyMetrics = qMetrics,
            candles = candles,
            isLiveData = false,
            lastUpdatedLabel = "EOD Research Snapshot",
            minerviniChecks = minerviniChecks,
            peRatio = fund.pe,
            pbRatio = fund.pb,
            roePct = fund.roe,
            debtToEquity = fund.de,
            dividendYieldPct = fund.divYield,
            promoterHoldingPct = fund.promoter,
            payoutRatioPct = fund.payout,
            marketCapCr = fund.mcapCr
        )
        return baseItem.copy(
            patterns = com.example.data.remote.TechnicalIndicators.enrichPatterns(baseItem)
        )
    }

    private data class FundamentalProfile(
        val pe: Double,
        val pb: Double,
        val roe: Double,
        val de: Double,
        val divYield: Double,
        val promoter: Double,
        val payout: Double,
        val mcapCr: Double
    )

    private fun fundamentalProfile(symbol: String): FundamentalProfile = when (symbol) {
        // NSE (Market Cap in ₹ Cr; realistic approximate reference bands)
        "HAL" -> FundamentalProfile(36.4, 9.8, 28.4, 0.01, 0.85, 71.6, 28.0, 313_200.0)
        "BEL" -> FundamentalProfile(44.2, 11.2, 26.8, 0.00, 0.78, 51.1, 34.0, 232_800.0)
        "TRENT" -> FundamentalProfile(138.0, 48.0, 31.2, 0.14, 0.06, 37.0, 12.0, 257_400.0)
        "DIXON" -> FundamentalProfile(122.0, 41.5, 29.6, 0.19, 0.04, 33.2, 10.0, 92_400.0)
        "CGPOWER" -> FundamentalProfile(96.5, 31.0, 32.1, 0.03, 0.21, 58.1, 18.0, 116_800.0)
        "SUNPHARMA" -> FundamentalProfile(39.2, 6.8, 17.9, 0.05, 0.74, 54.5, 31.0, 454_000.0)
        "DIVISLAB" -> FundamentalProfile(74.8, 11.4, 15.2, 0.00, 0.56, 51.9, 44.0, 158_900.0)
        "PERSISTENT" -> FundamentalProfile(64.5, 16.2, 25.4, 0.04, 0.52, 30.7, 36.0, 86_900.0)
        "COFORGE" -> FundamentalProfile(56.0, 12.6, 22.8, 0.12, 1.05, 0.0, 52.0, 52_100.0)
        "M&M" -> FundamentalProfile(27.8, 5.4, 19.6, 0.62, 0.72, 18.6, 22.0, 378_500.0)
        "DLF" -> FundamentalProfile(49.2, 5.2, 10.8, 0.13, 0.58, 74.1, 30.0, 215_900.0)
        "NTPC" -> FundamentalProfile(17.9, 2.3, 13.4, 1.48, 2.08, 51.1, 37.0, 384_200.0)
        "TATASTEEL" -> FundamentalProfile(22.4, 2.1, 8.2, 0.94, 2.35, 33.2, 46.0, 193_200.0)
        "SBIN" -> FundamentalProfile(10.8, 1.8, 17.4, 0.78, 1.82, 57.5, 19.0, 739_400.0)
        "HYUNDAI" -> FundamentalProfile(25.6, 11.9, 46.2, 0.07, 1.15, 82.5, 35.0, 155_800.0)
        "HINDUNILVR" -> FundamentalProfile(54.2, 11.1, 20.4, 0.03, 1.76, 61.9, 88.0, 566_800.0)
        // US (Market Cap in $B-scaled display)
        "NVDA" -> FundamentalProfile(51.4, 52.0, 91.5, 0.17, 0.03, 4.1, 1.0, 3_490.0)
        "AVGO" -> FundamentalProfile(42.8, 14.5, 33.2, 0.98, 1.08, 2.1, 46.0, 1_018.0)
        "PLTR" -> FundamentalProfile(188.0, 38.0, 16.8, 0.06, 0.00, 11.2, 0.0, 174.0)
        "CRWD" -> FundamentalProfile(92.4, 29.6, 18.2, 0.28, 0.00, 3.8, 0.0, 91.0)
        "MSFT" -> FundamentalProfile(34.6, 11.8, 35.4, 0.29, 0.74, 0.1, 25.0, 3_320.0)
        "JPM" -> FundamentalProfile(13.8, 2.1, 16.2, 0.84, 2.04, 0.5, 28.0, 695.0)
        "VST" -> FundamentalProfile(28.4, 9.4, 24.8, 1.65, 0.58, 0.4, 17.0, 52.0)
        "LLY" -> FundamentalProfile(62.1, 51.0, 68.4, 1.82, 0.64, 10.4, 41.0, 773.0)
        "CAT" -> FundamentalProfile(18.6, 9.8, 52.1, 1.88, 1.44, 0.3, 26.0, 191.0)
        "XOM" -> FundamentalProfile(13.9, 1.9, 13.8, 0.18, 3.48, 0.1, 48.0, 492.0)
        else -> FundamentalProfile(24.0, 4.2, 16.0, 0.35, 0.8, 52.0, 25.0, 50_000.0)
    }

    private fun generateCandles(endPrice: Double, stage: StockStage, seed: Int): List<Candle> {
        val rng = Random(seed)
        val count = 60
        val startFactor = when (stage) {
            StockStage.STAGE_2 -> 0.78
            StockStage.STAGE_1 -> 0.94
            StockStage.STAGE_3 -> 0.96
            StockStage.STAGE_4 -> 1.18
        }
        val closes = MutableList(count) { 0.0 }
        var cur = endPrice * startFactor
        val stepTrend = (endPrice - cur) / count
        for (i in 0 until count) {
            val noise = (rng.nextDouble() - 0.48) * endPrice * 0.022
            val wave = kotlin.math.sin(i * 0.28 + seed) * endPrice * 0.015
            cur = (cur + stepTrend + noise + wave * 0.2).coerceAtLeast(endPrice * 0.5)
            closes[i] = cur
        }
        val ratio = endPrice / closes.last()
        var bench = 100f
        return closes.mapIndexed { idx, rawClose ->
            val close = (rawClose * ratio).toFloat()
            val prev = if (idx == 0) close * 0.995f else (closes[idx - 1] * ratio).toFloat()
            val bodyRange = abs(close - prev).coerceAtLeast(close * 0.004f)
            val open = prev + (rng.nextFloat() - 0.5f) * bodyRange * 0.4f
            val high = maxOf(open, close) + rng.nextFloat() * close * 0.012f
            val low = minOf(open, close) - rng.nextFloat() * close * 0.012f
            val volBase = 50f + rng.nextFloat() * 75f
            val volSpike = if (abs(close - prev) / prev > 0.018f) 1.7f else 1.0f
            bench *= (1f + 0.0018f + (rng.nextFloat() - 0.49f) * 0.011f)
            Candle(idx, open, high, low, close, volBase * volSpike, bench)
        }
    }

    private fun generateQuarterly(epsYoY: Double, salesYoY: Double, seed: Int): List<QuarterlyMetric> {
        val rng = Random(seed + 77)
        val quarters = listOf("Q1", "Q2", "Q3", "Q4")
        return quarters.mapIndexed { i, q ->
            val factor = 0.65f + (i * 0.12f) + (rng.nextFloat() - 0.5f) * 0.14f
            QuarterlyMetric(
                quarter = q,
                epsGrowthPct = ((epsYoY * factor) * 10.0).roundToInt() / 10f,
                salesGrowthPct = ((salesYoY * factor) * 10.0).roundToInt() / 10f
            )
        }
    }

    /**
     * Real backtesting lives in HistoricalBacktestEngine and requires actual OHLCV candle series.
     * Kept only as a safe honest stub so no hardcoded/simulated win-rate table remains in the codebase.
     */
    fun runBacktest(strategy: String, lookbackYears: Int): BacktestResult =
        com.example.data.remote.HistoricalBacktestEngine.emptyError(
            strategy = strategy,
            lookbackYears = lookbackYears,
            reason = "Fetching real historical OHLCV candles from Yahoo Finance…"
        )
}
