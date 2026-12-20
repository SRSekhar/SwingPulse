package com.example.data.local

import com.example.data.model.MarketBreadthSnapshot
import com.example.data.model.MarketRegime
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.data.model.RrgQuadrant
import com.example.data.model.SectorRrgPoint
import com.example.data.model.SectorRrgTrailPoint
import com.example.data.model.StockItem
import com.example.data.model.StockStage
import com.example.data.model.TradeJournalEntity
import kotlin.math.abs
import kotlin.math.max

data class ConvictionPillar(
    val title: String,
    val detail: String,
    val passed: Boolean,
    val score: Int,
    val maxScore: Int
)

enum class ConvictionGrade(val badge: String, val sizingLabel: String) {
    A_PLUS("A+ HIGH CONVICTION", "1.0× Full Size"),
    B_SELECTIVE("B SELECTIVE", "0.5× Half Size"),
    WAIT("WAIT / AVOID", "0× Pass / Watch")
}

data class PreTradeConviction(
    val grade: ConvictionGrade,
    val totalScore: Int,
    val pillars: List<ConvictionPillar>,
    val summary: String,
    val rewardRisk: Double
)

enum class HeatStatus(val label: String) {
    SAFE("GREEN LIGHT"),
    ELEVATED("TRIM NEW RISK"),
    MAXED("MAX HEAT — STOP ADDING")
}

data class PortfolioHeatReport(
    val openTradesCount: Int,
    val openRiskAmount: Double,
    val openRiskPct: Double,
    val maxOpenRiskPct: Double,
    val remainingBudgetAmount: Double,
    val remainingBudgetPct: Double,
    val utilizationFraction: Float,
    val status: HeatStatus
)

data class SetupOdds(
    val setup: String,
    val winRatePct: Int,
    val avgR: Double,
    val note: String
)

enum class TradeAction(val badge: String, val sizingLabel: String) {
    TRADE_NOW("TRADE NOW", "1.0× Full Size"),
    HALF_SIZE("HALF SIZE", "0.5× Selective"),
    WAIT_TIMING("WAIT TIMING", "0× Hold Off")
}

enum class InvestAction(val badge: String, val horizonLabel: String) {
    CORE_HOLD("CORE HOLD", "Multi-Year Quality"),
    ACCUMULATE("ACCUMULATE DIPS", "Fair-to-Good Compounder"),
    SPECULATIVE("SPECULATIVE", "High Risk / Valuation")
}

data class DualScoreReport(
    val tradeScore: Int,
    val tradeAction: TradeAction,
    val tradeSummary: String,
    val tradePillars: List<ConvictionPillar>,
    val investScore: Int,
    val investAction: InvestAction,
    val investSummary: String,
    val investPillars: List<ConvictionPillar>,
    val archetypeTag: String,
    val rewardRisk: Double
)

/**
 * Pure-Kotlin institutional trading & investing rules engine inspired by Minervini,
 * O'Neil, Weinstein, Buffett, and Lynch. Explicitly separates:
 * - TRADE SCORE (0..100): Swing timing, regime, trend, RS, volume & R:R.
 * - INVEST SCORE (0..100): Business quality, balance sheet, valuation, growth & promoter/dividend.
 */
object ProTradeDesk {

    fun evaluateDualScores(
        stock: StockItem,
        breadth: MarketBreadthSnapshot,
        profile: RiskProfile
    ): DualScoreReport {
        val riskPerShare = abs(stock.pivotPrice - stock.stopLossSuggestion)
        val rewardPerShare = abs(stock.targetSuggestion - stock.pivotPrice)
        val rr = if (riskPerShare > 0.001) rewardPerShare / riskPerShare else 0.0

        // ---- TRADE SCORE (0..100): Timing, momentum & risk-reward ----
        val regimeScore = when (breadth.regime) {
            MarketRegime.RISK_ON -> 20
            MarketRegime.CAUTION -> 11
            MarketRegime.RISK_OFF -> 3
        }
        val trendPass = stock.stage == StockStage.STAGE_2 && stock.price >= stock.ema50 && stock.ema50 >= stock.ema200
        val trendScore = when {
            trendPass && stock.minerviniPassedCount >= 7 -> 25
            trendPass -> 18
            stock.price >= stock.ema50 -> 10
            else -> 2
        }
        val rsScore = when {
            stock.rsRating >= 90 -> 20
            stock.rsRating >= 80 -> 15
            stock.rsRating >= 70 -> 9
            else -> 3
        }
        val volScore = when {
            stock.volumeRatio >= 1.5 && stock.mfi14 >= 55 -> 15
            stock.volumeRatio >= 1.1 && stock.mfi14 >= 48 -> 10
            else -> 4
        }
        val rrPass = rr >= profile.minRewardRiskRatio
        val rrScore = when {
            rr >= 3.0 -> 20
            rrPass -> 15
            rr >= 1.5 -> 8
            else -> 2
        }

        val tradePillars = listOf(
            ConvictionPillar("Market Regime", "${breadth.regime.label} (${breadth.healthScore})", breadth.regime == MarketRegime.RISK_ON, regimeScore, 20),
            ConvictionPillar("Trend & Stage", "${stock.stage.code} • Minervini ${stock.minerviniPassedCount}/8", trendPass, trendScore, 25),
            ConvictionPillar("Relative Strength", "RS ${stock.rsRating} • Mom ${stock.momentumRank}", stock.rsRating >= 80, rsScore, 20),
            ConvictionPillar("Volume & Flow", "Vol ${"%.1f".format(stock.volumeRatio)}x • MFI ${stock.mfi14.toInt()}", stock.volumeRatio >= 1.2 && stock.mfi14 >= 50, volScore, 15),
            ConvictionPillar("Reward / Risk", "${"%.2f".format(rr)}R (min ${"%.1f".format(profile.minRewardRiskRatio)}R)", rrPass, rrScore, 20)
        )
        val tradeScore = tradePillars.sumOf { it.score }.coerceIn(0, 100)
        val tradeAction = when {
            tradeScore >= 76 && breadth.regime != MarketRegime.RISK_OFF && rr >= 1.8 -> TradeAction.TRADE_NOW
            tradeScore >= 56 && stock.price >= stock.ema50 -> TradeAction.HALF_SIZE
            else -> TradeAction.WAIT_TIMING
        }
        val tradeSummary = when (tradeAction) {
            TradeAction.TRADE_NOW -> "Strong timing, trend & R:R. Execute near pivot with planned stop."
            TradeAction.HALF_SIZE -> "Tradable setup, but trim size until breadth or volume confirms."
            TradeAction.WAIT_TIMING -> "Weak short-term timing or R:R. Wait for tighter base or breakout."
        }

        // ---- INVEST SCORE (0..100): Quality, safety, growth & valuation ----
        val roeScore = when {
            stock.roePct >= 20.0 -> 25
            stock.roePct >= 15.0 -> 19
            stock.roePct >= 10.0 -> 11
            else -> 4
        }
        val debtScore = when {
            stock.debtToEquity <= 0.25 -> 20
            stock.debtToEquity <= 0.6 -> 15
            stock.debtToEquity <= 1.0 -> 9
            else -> 3
        }
        val valScore = when {
            stock.peRatio in 1.0..24.0 && stock.pbRatio <= 4.5 -> 20
            stock.peRatio in 1.0..38.0 && stock.pbRatio <= 7.0 -> 14
            stock.peRatio in 1.0..55.0 -> 8
            else -> 3
        }
        val growthScore = when {
            stock.epsGrowthYoY >= 25.0 && stock.salesGrowthYoY >= 15.0 -> 20
            stock.epsGrowthYoY >= 12.0 && stock.salesGrowthYoY >= 8.0 -> 14
            stock.epsGrowthYoY >= 5.0 -> 8
            else -> 3
        }
        val govScore = when {
            stock.promoterHoldingPct >= 55.0 && stock.dividendYieldPct >= 1.0 -> 15
            stock.promoterHoldingPct >= 45.0 || stock.dividendYieldPct >= 1.5 -> 11
            else -> 6
        }

        val investPillars = listOf(
            ConvictionPillar("Return on Equity", "ROE ${"%.1f".format(stock.roePct)}%", stock.roePct >= 15.0, roeScore, 25),
            ConvictionPillar("Balance Sheet", "D/E ${"%.2f".format(stock.debtToEquity)}", stock.debtToEquity <= 0.6, debtScore, 20),
            ConvictionPillar("Valuation", "P/E ${"%.1f".format(stock.peRatio)} • P/B ${"%.1f".format(stock.pbRatio)}", stock.peRatio in 1.0..35.0, valScore, 20),
            ConvictionPillar("Earnings Growth", "EPS ${if (stock.epsGrowthYoY >= 0) "+" else ""}${"%.0f".format(stock.epsGrowthYoY)}% • Sales ${"%.0f".format(stock.salesGrowthYoY)}%", stock.epsGrowthYoY >= 12.0, growthScore, 20),
            ConvictionPillar("Ownership & Yield", "Prom ${"%.0f".format(stock.promoterHoldingPct)}% • Div ${"%.1f".format(stock.dividendYieldPct)}%", stock.promoterHoldingPct >= 45.0 || stock.dividendYieldPct >= 1.5, govScore, 15)
        )
        val investScore = investPillars.sumOf { it.score }.coerceIn(0, 100)
        val investAction = when {
            investScore >= 75 && stock.debtToEquity <= 0.7 -> InvestAction.CORE_HOLD
            investScore >= 56 -> InvestAction.ACCUMULATE
            else -> InvestAction.SPECULATIVE
        }
        val investSummary = when (investAction) {
            InvestAction.CORE_HOLD -> "High-quality compounder with healthy balance sheet & returns."
            InvestAction.ACCUMULATE -> "Solid fundamentals — stagger buys on dips or valuation resets."
            InvestAction.SPECULATIVE -> "Rich valuation, leverage, or soft profitability — treat strictly as a trade."
        }

        val archetype = when {
            tradeScore >= 72 && investScore >= 72 -> "DUAL LEADER"
            tradeScore >= 70 && tradeScore - investScore >= 8 -> "TRADING PLAY"
            investScore >= 70 && investScore - tradeScore >= 8 -> "LONG-TERM COMPOUNDER"
            tradeScore >= 60 || investScore >= 60 -> "SELECTIVE WATCH"
            else -> "LOW CONVICTION"
        }

        return DualScoreReport(
            tradeScore = tradeScore,
            tradeAction = tradeAction,
            tradeSummary = tradeSummary,
            tradePillars = tradePillars,
            investScore = investScore,
            investAction = investAction,
            investSummary = investSummary,
            investPillars = investPillars,
            archetypeTag = archetype,
            rewardRisk = rr
        )
    }

    fun evaluateConviction(
        stock: StockItem,
        breadth: MarketBreadthSnapshot,
        profile: RiskProfile
    ): PreTradeConviction {
        val dual = evaluateDualScores(stock, breadth, profile)
        val grade = when (dual.tradeAction) {
            TradeAction.TRADE_NOW -> ConvictionGrade.A_PLUS
            TradeAction.HALF_SIZE -> ConvictionGrade.B_SELECTIVE
            TradeAction.WAIT_TIMING -> ConvictionGrade.WAIT
        }
        return PreTradeConviction(
            grade = grade,
            totalScore = dual.tradeScore,
            pillars = dual.tradePillars,
            summary = dual.tradeSummary,
            rewardRisk = dual.rewardRisk
        )
    }

    fun calculatePortfolioHeat(
        trades: List<TradeJournalEntity>,
        profile: RiskProfile
    ): PortfolioHeatReport {
        val openTrades = trades.filter { it.isOpen }
        val openRiskAmount = openTrades.sumOf { t ->
            val riskPerShare = if (t.direction.equals("SHORT", ignoreCase = true)) {
                max(0.0, t.stopLoss - t.entryPrice)
            } else {
                max(0.0, t.entryPrice - t.stopLoss)
            }
            riskPerShare * t.quantity
        }
        val capital = max(1.0, profile.accountCapital)
        val openRiskPct = (openRiskAmount / capital) * 100.0
        val maxPct = max(0.5, profile.maxOpenRiskPct)
        val remainingPct = (maxPct - openRiskPct).coerceAtLeast(0.0)
        val remainingAmt = (remainingPct / 100.0) * capital
        val fraction = (openRiskPct / maxPct).toFloat().coerceIn(0f, 1f)
        val status = when {
            openRiskPct >= maxPct -> HeatStatus.MAXED
            openRiskPct >= maxPct * 0.70 -> HeatStatus.ELEVATED
            else -> HeatStatus.SAFE
        }
        return PortfolioHeatReport(
            openTradesCount = openTrades.size,
            openRiskAmount = openRiskAmount,
            openRiskPct = openRiskPct,
            maxOpenRiskPct = maxPct,
            remainingBudgetAmount = remainingAmt,
            remainingBudgetPct = remainingPct,
            utilizationFraction = fraction,
            status = status
        )
    }

    fun setupOddsFor(regime: MarketRegime): List<SetupOdds> {
        val deltaWin = when (regime) {
            MarketRegime.RISK_ON -> 0
            MarketRegime.CAUTION -> -7
            MarketRegime.RISK_OFF -> -16
        }
        val deltaR = when (regime) {
            MarketRegime.RISK_ON -> 0.0
            MarketRegime.CAUTION -> -0.3
            MarketRegime.RISK_OFF -> -0.7
        }
        return listOf(
            SetupOdds("VCP Breakout", (52 + deltaWin).coerceIn(25, 68), max(0.5, 2.4 + deltaR), "Tight volatility contraction"),
            SetupOdds("Intraday EP", (48 + deltaWin).coerceIn(22, 65), max(0.6, 2.8 + deltaR), "Earnings/catalyst gap + vol"),
            SetupOdds("Delayed EP", (54 + deltaWin).coerceIn(26, 70), max(0.6, 2.3 + deltaR), "Day 2-10 low-risk flag"),
            SetupOdds("50 EMA Pullback", (56 + deltaWin).coerceIn(28, 72), max(0.5, 1.9 + deltaR), "Leaders resting on support"),
            SetupOdds("Cup & Handle", (50 + deltaWin).coerceIn(24, 66), max(0.5, 2.2 + deltaR), "Institutional accumulation")
        )
    }

    fun themes(market: MarketUniverse): List<SectorRrgPoint> = when (market) {
        MarketUniverse.NSE -> listOf(
            theme("Defence & Indigenisation", market, 105.2f, 102.9f, 2.1, 4.9, 12.6, 27.4, 88, 81, 6,
                listOf(101.4f to 100.6f, 102.6f to 101.5f, 103.9f to 102.2f, 105.2f to 102.9f)),
            theme("Data Centers & AI", market, 103.4f, 103.6f, 1.7, 3.8, 10.4, 21.3, 81, 74, 4,
                listOf(99.6f to 100.8f, 100.9f to 101.9f, 102.1f to 102.8f, 103.4f to 103.6f)),
            theme("EMS & Manufacturing", market, 102.8f, 101.4f, 1.2, 2.8, 8.1, 17.5, 76, 69, 5,
                listOf(100.2f to 100.1f, 101.1f to 100.6f, 101.9f to 101.0f, 102.8f to 101.4f)),
            theme("Railways & Infra", market, 101.6f, 99.2f, -0.4, 0.3, 2.9, 14.2, 60, 49, 2,
                listOf(102.7f to 101.8f, 102.4f to 100.9f, 102.0f to 100.0f, 101.6f to 99.2f)),
            theme("Renewable & Grid", market, 98.8f, 102.5f, 0.9, 2.4, 6.2, 11.8, 67, 65, 3,
                listOf(96.1f to 99.2f, 97.0f to 100.4f, 97.9f to 101.5f, 98.8f to 102.5f)),
            theme("Capital Market Plays", market, 104.1f, 100.9f, 1.5, 3.3, 9.2, 23.1, 79, 72, 7,
                listOf(101.9f to 102.0f, 102.6f to 101.6f, 103.4f to 101.2f, 104.1f to 100.9f))
        )
        MarketUniverse.US -> listOf(
            theme("AI Compute & DC", market, 104.8f, 102.4f, 1.8, 4.1, 11.2, 25.0, 82, 76, 6,
                listOf(101.2f to 100.4f, 102.5f to 101.1f, 103.6f to 101.8f, 104.8f to 102.4f)),
            theme("Power & Grid", market, 102.7f, 103.1f, 1.1, 2.9, 7.8, 18.6, 74, 70, 4,
                listOf(99.3f to 100.7f, 100.5f to 101.6f, 101.6f to 102.4f, 102.7f to 103.1f)),
            theme("Cybersecurity", market, 101.9f, 101.3f, 0.9, 2.1, 6.4, 15.1, 70, 66, 3,
                listOf(99.8f to 99.9f, 100.5f to 100.4f, 101.2f to 100.9f, 101.9f to 101.3f)),
            theme("GLP-1 & BioPharma", market, 98.1f, 102.2f, 0.7, 1.7, 4.5, 9.2, 58, 61, 2,
                listOf(96.0f to 99.1f, 96.7f to 100.2f, 97.4f to 101.2f, 98.1f to 102.2f)),
            theme("Aerospace & Defense", market, 102.0f, 99.3f, -0.3, 0.5, 2.8, 11.4, 62, 53, 2,
                listOf(102.9f to 101.5f, 102.7f to 100.7f, 102.4f to 99.9f, 102.0f to 99.3f)),
            theme("Clean Energy", market, 96.5f, 97.6f, -1.0, -2.1, -4.2, -3.5, 35, 31, 5,
                listOf(98.7f to 99.0f, 98.0f to 98.5f, 97.2f to 98.0f, 96.5f to 97.6f))
        )
    }

    private fun theme(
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
        weeks: Int,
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
            trail = trailPairs.map { SectorRrgTrailPoint(it.first, it.second) },
            weeksInQuadrant = weeks
        )
    }
}
