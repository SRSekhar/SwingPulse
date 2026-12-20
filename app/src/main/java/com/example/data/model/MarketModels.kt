package com.example.data.model

enum class MarketUniverse(val label: String, val indexName: String, val currencySymbol: String) {
    NSE("India (NSE)", "NIFTY 500", "₹"),
    US("US (S&P/NDX)", "S&P 1500", "$")
}

enum class StockStage(val code: String, val label: String) {
    STAGE_1("S1", "Basing"),
    STAGE_2("S2", "Advancing"),
    STAGE_3("S3", "Topping"),
    STAGE_4("S4", "Declining")
}

enum class RrgQuadrant(val label: String) {
    LEADING("Leading"),
    WEAKENING("Weakening"),
    LAGGING("Lagging"),
    IMPROVING("Improving")
}

enum class SignalDirection(val label: String) {
    LONG("LONG"),
    SHORT("SHORT"),
    UNKNOWN("NEUTRAL")
}

enum class AuditVerdict(val label: String) {
    PASS("PASS"),
    CAUTION("CAUTION"),
    REJECT("REJECT")
}

enum class MarketRegime(val label: String, val guidance: String) {
    RISK_ON("RISK-ON • UPTREND", "Full position sizing favored. Focus on Stage 2 breakouts & VCP pivots."),
    CAUTION("CAUTION • CHOPPY", "Half position sizing. Tighten stops and demand RS ≥ 85 setups."),
    RISK_OFF("RISK-OFF • DEFENSIVE", "Preserve capital. Avoid chasing breakouts; monitor leaders forming bases.")
}

data class Candle(
    val dayIndex: Int,
    val open: Float,
    val high: Float,
    val low: Float,
    val close: Float,
    val volume: Float,
    val benchmarkClose: Float
)

data class QuarterlyMetric(
    val quarter: String,
    val epsGrowthPct: Float,
    val salesGrowthPct: Float
)

enum class ScannerCategory(val label: String) {
    ALL("All"),
    MARKETLENS("MarketLens"),
    PATTERNS("Patterns"),
    MOMENTUM("Trend & RS"),
    INTRADAY("Volume & Flow"),
    CANDLES("Candles")
}

enum class ScreenerViewMode(val label: String) {
    LIST("List"),
    CONVERGENCE("Convergence"),
    SECTOR_LENS("Sector Lens")
}

data class MinerviniCheck(
    val label: String,
    val passed: Boolean
)

data class StockItem(
    val symbol: String,
    val name: String,
    val sector: String,
    val industry: String,
    val market: MarketUniverse,
    val price: Double,
    val changePct: Double,
    val volumeRatio: Double,
    val avgTurnoverCr: Double,
    val rsRating: Int, // 1..99
    val momentumRank: Int, // 1..99
    val seiScore: Int, // SwingEdge Indicator 0..100
    val stage: StockStage,
    val distanceFrom52wHighPct: Double, // negative or 0
    val ema20: Double,
    val ema50: Double,
    val ema150: Double = 0.0,
    val ema200: Double,
    val rsi14: Double,
    val mfi14: Double = 58.0,
    val macdHistogram: Double,
    val pivotPrice: Double,
    val stopLossSuggestion: Double,
    val targetSuggestion: Double,
    val patterns: List<String>,
    val epsGrowthYoY: Double,
    val salesGrowthYoY: Double,
    val return1W: Double,
    val return1M: Double,
    val return3M: Double,
    val return6M: Double,
    val return1Y: Double,
    val pillarTrend: Int,
    val pillarMomentum: Int,
    val pillarVolume: Int,
    val pillarStructure: Int,
    val pillarFundamentals: Int,
    val quarterlyMetrics: List<QuarterlyMetric>,
    val candles: List<Candle>,
    val isLiveData: Boolean = false,
    val lastUpdatedLabel: String = "EOD Research Snapshot",
    val minerviniChecks: List<MinerviniCheck> = emptyList(),
    // NSE MarketLens Fundamental & Valuation fields
    val peRatio: Double = 24.0,
    val pbRatio: Double = 4.2,
    val roePct: Double = 16.0,
    val debtToEquity: Double = 0.35,
    val dividendYieldPct: Double = 0.8,
    val promoterHoldingPct: Double = 52.0,
    val payoutRatioPct: Double = 25.0,
    val marketCapCr: Double = 50_000.0
) {
    val minerviniPassedCount: Int get() = minerviniChecks.count { it.passed }
    val passesMinervini8: Boolean get() = minerviniChecks.size >= 8 && minerviniChecks.all { it.passed }
}

data class SectorRrgTrailPoint(
    val rsRatio: Float,
    val rsMomentum: Float
)

data class SectorRrgPoint(
    val name: String,
    val market: MarketUniverse,
    val rsRatio: Float, // centered at 100
    val rsMomentum: Float, // centered at 100
    val quadrant: RrgQuadrant,
    val return1D: Double,
    val return1W: Double,
    val return1M: Double,
    val return3M: Double,
    val breadthAbove50EmaPct: Int,
    val advancingPct: Int,
    val trail: List<SectorRrgTrailPoint>,
    val weeksInQuadrant: Int = 3
)

data class IndexTicker(
    val name: String,
    val value: Double,
    val changePct: Double,
    val trend: String
)

data class MarketBreadthSnapshot(
    val market: MarketUniverse,
    val asOfLabel: String,
    val isLiveData: Boolean = false,
    val healthScore: Int,
    val regime: MarketRegime,
    val indices: List<IndexTicker>,
    val pctAbove20Ema: Int,
    val pctAbove50Ema: Int,
    val pctAbove200Ema: Int,
    val advances: Int,
    val declines: Int,
    val new52wHighs: Int,
    val new52wLows: Int,
    val distributionDays: Int,
    val stage1Pct: Int,
    val stage2Pct: Int,
    val stage3Pct: Int,
    val stage4Pct: Int,
    val up4PctToday: Int,
    val down4PctToday: Int,
    val breadthHistory: List<Float>, // last 20 sessions health score
    val pctAbove10Ema: Int = 58
)

data class RiskProfile(
    val accountCapital: Double = 500_000.0,
    val maxRiskPctPerTrade: Double = 1.0,
    val maxOpenRiskPct: Double = 6.0,
    val minRewardRiskRatio: Double = 2.0,
    val maxSinglePositionPct: Double = 20.0,
    val currencySymbol: String = "₹"
)

data class ScreenerFilter(
    val query: String = "",
    val selectedPatterns: Set<String> = emptySet(), // Multi-screener combiner!
    val minRsRating: Int = 1,
    val maxRsRating: Int = 99,
    val minSeiScore: Int = 0,
    val minRsi: Double = 0.0,
    val maxRsi: Double = 100.0,
    val minMfi: Double = 0.0,
    val minTurnoverCr: Double = 0.0,
    val minerviniOnly: Boolean = false,
    val stages: Set<StockStage> = emptySet(),
    val maxDistanceFromHighPct: Double = 100.0,
    val minVolumeRatio: Double = 0.0,
    val minEpsGrowthPct: Double = -100.0,
    val selectedSector: String? = null,
    val watchlistOnly: Boolean = false,
    val formulaQuery: String = ""
)

data class BacktestPoint(
    val stepLabel: String,
    val equityValue: Float,
    val drawdownPct: Float
)

data class BacktestResult(
    val strategyName: String,
    val lookbackLabel: String,
    val totalReturnPct: Double,
    val cagrPct: Double,
    val maxDrawdownPct: Double,
    val winRatePct: Double,
    val profitFactor: Double,
    val avgRMultiple: Double,
    val expectancyR: Double,
    val totalTrades: Int,
    val winningTrades: Int,
    val avgHoldingDays: Int,
    val curve: List<BacktestPoint>,
    val isRealHistorical: Boolean = false,
    val symbolsTested: Int = 0,
    val barsEvaluated: Int = 0,
    val errorNote: String? = null
)
