package com.example.data.local

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Market-microstructure regime detected from the live option chain. */
enum class ApexRegime(val shortLabel: String, val detail: String) {
    CALL_SQUEEZE("CALL SQUEEZE", "Spot pressing Call Wall with supportive put writing & flat skew"),
    PUT_FLUSH("PUT FLUSH", "Spot pressing Put Wall with heavy call writing & elevated fear skew"),
    VOL_EXPANSION("LOW-IV BREAK", "Low IV Rank favors defined-risk directional option buys"),
    VOL_PREMIUM("HIGH-IV SPREAD", "Elevated IV/weekly decay favors vertical debit spreads"),
    THETA_PIN("THETA PIN", "Spot pinned near Max Pain with balanced OI — avoid naked buys"),
    BALANCED("BALANCED", "No extreme dealer skew — wait for breakout past OI wall")
}

data class ApexOptionSignalAnalysis(
    val symbol: String,
    val opiScore: Int,              // -100 (strongly bearish) .. +100 (strongly bullish)
    val convictionScore: Int,       // 0..100 setup quality score (penalizes pins/low headroom)
    val weightedPcr: Double,        // Gaussian gamma-weighted near-ATM Put/Call OI ratio
    val ivSkewPct: Double,          // OTM Put IV minus OTM Call IV (percentage points)
    val expectedMove: Double,       // ~0.85 * ATM straddle (implied expiry move in spot points)
    val expectedMovePct: Double,    // Expected move as % of spot
    val corridorPos: Double,        // 0.0 = Put Wall, 1.0 = Call Wall
    val maxPainDistPct: Double,     // (maxPain - spot) / spot * 100
    val headroomRatio: Double,      // Distance to opposing OI wall / expectedMove
    val regime: ApexRegime,
    val recommendedStrategy: FnoStrategy,
    val isBullish: Boolean,
    val isBearish: Boolean,
    val isActionable: Boolean,
    val edgeReasons: List<String>,
    val riskWarnings: List<String>,
    val compactBadge: String
)

/**
 * SwingPulse APEX Options Edge Engine (OPI — Options Pressure Index).
 *
 * Pure deterministic derivatives methodology derived strictly from real option-chain
 * fields (no simulated inputs). Unlike naive retail PCR checks, APEX combines 6 pillars:
 * 1. Gamma-Weighted Near-ATM OI Asymmetry (W-PCR): prioritizes strikes near spot where
 *    dealer hedging actually moves price over far-OTM lottery hedges.
 * 2. IV Skew / Fear-vs-Greed Tilt: compares OTM Put IV vs Call IV to spot hidden
 *    institutional hedging or aggressive call chasing before spot breaks.
 * 3. Put-Wall / Call-Wall Dealer Corridor & Max-Pain Gravity.
 * 4. Expected-Move Breakeven Efficiency (EME): compares wall headroom against the
 *    market-implied ATM straddle move so buyers don't overpay into a brick wall.
 * 5. Pin / Gamma-Squeeze Detector: flags Call Squeeze, Put Flush, and Theta Pin traps.
 * 6. Volatility-Regime Strategy Selector: switches cleanly to Bull Call Spread or
 *    Bear Put Spread when IV Rank is high, expiry is weekly, or wall headroom is tight.
 */
object ApexOptionsEngine {

    private const val NEAR_SPOT_SIGMA_PCT = 0.025 // 2.5% Gaussian weighting around spot

    fun analyze(snap: FnoSnapshot): ApexOptionSignalAnalysis {
        val spot = snap.spotPrice.coerceAtLeast(1.0)
        val strikes = snap.strikes.sortedBy { it.strike }
        val atm = strikes.firstOrNull { it.isAtm }
            ?: strikes.minByOrNull { abs(it.strike - spot) }

        // 1. Gaussian Gamma-Weighted Near-ATM Put/Call OI Ratio (W-PCR)
        var weightedPutOi = 0.0
        var weightedCallOi = 0.0
        for (row in strikes) {
            val distPct = (row.strike - spot) / spot
            val weight = exp(-((distPct / NEAR_SPOT_SIGMA_PCT) * (distPct / NEAR_SPOT_SIGMA_PCT)))
            weightedPutOi += max(0.0, row.putOiLakhs.toDouble()) * weight
            weightedCallOi += max(0.0, row.callOiLakhs.toDouble()) * weight
        }
        val weightedPcr = when {
            weightedCallOi > 1e-4 -> (weightedPutOi / weightedCallOi).coerceIn(0.25, 3.0)
            weightedPutOi > 0.0 -> 2.5
            else -> snap.pcr.coerceIn(0.25, 3.0)
        }
        val wPcrScore = when {
            weightedPcr >= 1.35 -> 30
            weightedPcr >= 1.15 -> 22
            weightedPcr >= 1.03 -> 10
            weightedPcr <= 0.65 -> -30
            weightedPcr <= 0.80 -> -22
            weightedPcr <= 0.94 -> -10
            else -> 0
        }

        // 2. OTM IV Skew (Put IV minus Call IV)
        val otmPuts = strikes.filter { it.strike < spot && it.putIv > 0.5 }
        val otmCalls = strikes.filter { it.strike > spot && it.callIv > 0.5 }
        val avgOtmPutIv = if (otmPuts.isNotEmpty()) otmPuts.map { it.putIv }.average() else (atm?.putIv ?: 0.0)
        val avgOtmCallIv = if (otmCalls.isNotEmpty()) otmCalls.map { it.callIv }.average() else (atm?.callIv ?: 0.0)
        val ivSkewPct = if (avgOtmPutIv > 0.0 && avgOtmCallIv > 0.0) avgOtmPutIv - avgOtmCallIv else 0.0
        val skewScore = when {
            ivSkewPct <= -0.5 -> 16   // Inverted skew: aggressive call bidding / squeeze risk
            ivSkewPct <= 0.8 -> 8     // Flat/bullish skew
            ivSkewPct >= 4.0 -> -16   // Steep fear skew: heavy downside hedging
            ivSkewPct >= 2.6 -> -9
            else -> 0
        }

        // 3. Put-Wall / Call-Wall Dealer Corridor & Max-Pain Gravity
        val putWall = min(snap.putWall, spot * 0.999)
        val callWall = max(snap.callWall, spot * 1.001)
        val corridorWidth = max(1.0, callWall - putWall)
        val corridorPos = ((spot - putWall) / corridorWidth).coerceIn(0.0, 1.0)
        val maxPainDistPct = if (snap.maxPain > 0.0) ((snap.maxPain - spot) / spot) * 100.0 else 0.0

        val corridorScore = when {
            corridorPos <= 0.28 && weightedPcr >= 1.05 -> 16   // Coiled spring near Put Wall
            corridorPos <= 0.22 && weightedPcr <= 0.85 -> -14  // Put Wall breaking down
            corridorPos >= 0.78 && weightedPcr <= 0.95 -> -16  // Rejected near Call Wall
            corridorPos >= 0.78 && weightedPcr >= 1.15 -> 10   // Call Wall breakout pressure
            else -> 0
        }

        // 4. Expected-Move Breakeven Efficiency (EME) via ATM straddle
        val straddle = if (atm != null && (atm.callLtp > 0.0 || atm.putLtp > 0.0)) {
            max(1.0, atm.callLtp + atm.putLtp)
        } else {
            spot * 0.015
        }
        val expectedMove = max(1.0, straddle * 0.85) // Classic 1-sigma straddle approximation
        val expectedMovePct = (expectedMove / spot) * 100.0

        // 5. Futures Basis / Institutional Carry
        val basisScore = when {
            snap.futuresBasisPct >= 0.30 -> 10
            snap.futuresBasisPct >= 0.12 -> 5
            snap.futuresBasisPct <= -0.20 -> -10
            snap.futuresBasisPct <= -0.05 -> -5
            else -> 0
        }

        // Align slightly with explicit chain buildup text if present
        val buildupLow = snap.buildupLabel.lowercase()
        val buildupScore = when {
            "long buildup" in buildupLow -> 12
            "short covering" in buildupLow -> 8
            "short buildup" in buildupLow -> -12
            "long unwinding" in buildupLow -> -8
            else -> 0
        }

        // Blend base raw bias lightly so chain summary and OPI stay consistent
        val biasAnchor = when (snap.bias) {
            FnoBias.BULLISH -> 10
            FnoBias.BEARISH -> -10
            FnoBias.NEUTRAL -> 0
        }

        val opiScore = (wPcrScore + skewScore + corridorScore + basisScore + buildupScore + biasAnchor)
            .coerceIn(-100, 100)

        val isBullish = opiScore >= 20
        val isBearish = opiScore <= -20

        val callDistPct = ((callWall - spot) / spot) * 100.0
        val putDistPct = ((spot - putWall) / spot) * 100.0
        val roomToWall = when {
            isBullish -> max(0.0, callWall - spot)
            isBearish -> max(0.0, spot - putWall)
            else -> min(max(0.0, callWall - spot), max(0.0, spot - putWall))
        }
        val headroomRatio = (roomToWall / expectedMove).coerceIn(0.0, 5.0)
        val isWeekly = snap.expiryLabel.contains("Weekly", ignoreCase = true)

        // 6. Regime / Pin / Squeeze Detection
        val regime = when {
            isBullish && callDistPct in 0.0..1.25 && weightedPcr >= 1.12 && ivSkewPct <= 1.2 ->
                ApexRegime.CALL_SQUEEZE
            isBearish && putDistPct in 0.0..1.25 && weightedPcr <= 0.88 && ivSkewPct >= 2.2 ->
                ApexRegime.PUT_FLUSH
            abs(maxPainDistPct) <= 0.45 && abs(opiScore) < 22 ->
                ApexRegime.THETA_PIN
            (isBullish || isBearish) && (isWeekly || snap.ivRank >= 35 || headroomRatio < 1.05) ->
                ApexRegime.VOL_PREMIUM
            (isBullish || isBearish) && snap.ivRank < 35 && headroomRatio >= 1.10 ->
                ApexRegime.VOL_EXPANSION
            else -> ApexRegime.BALANCED
        }

        // Smart Volatility-Regime & Headroom-Aware Strategy Selector
        val recommendedStrategy = when {
            isBullish -> when {
                regime == ApexRegime.VOL_EXPANSION && headroomRatio >= 1.15 && !isWeekly -> FnoStrategy.BUY_CALL
                else -> FnoStrategy.BULL_CALL_SPREAD
            }
            isBearish -> when {
                regime == ApexRegime.VOL_EXPANSION && headroomRatio >= 1.15 && !isWeekly -> FnoStrategy.BUY_PUT
                else -> FnoStrategy.BEAR_PUT_SPREAD
            }
            else -> if (weightedPcr >= 1.0) FnoStrategy.FUTURES_LONG else FnoStrategy.FUTURES_SHORT
        }

        // Conviction Score (0..100): rewards aligned pillars + real EME headroom; punishes pins & walls
        var conviction = 46 + (abs(opiScore) * 0.48).roundToInt()
        if (headroomRatio >= 1.25) conviction += 10
        else if (headroomRatio >= 1.0) conviction += 4
        else if (isBullish || isBearish) conviction -= 12

        if (recommendedStrategy.isDefinedRisk) conviction += 6
        if (regime == ApexRegime.THETA_PIN) conviction -= 18
        if (regime == ApexRegime.CALL_SQUEEZE || regime == ApexRegime.PUT_FLUSH) conviction += 6
        if (isWeekly && !recommendedStrategy.name.contains("SPREAD")) conviction -= 8
        conviction = conviction.coerceIn(25, 96)

        val edgeReasons = buildList {
            add("W-PCR ${"%.2f".format(weightedPcr)} (gamma-weighted near-ATM OI; raw PCR ${"%.2f".format(snap.pcr)})")
            add("IV Skew ${"%+.1f".format(ivSkewPct)}pp (${if (ivSkewPct <= 0.5) "call chase / bullish" else if (ivSkewPct >= 2.6) "fear hedge / bearish" else "balanced"})")
            add("EME ${"%.2f".format(headroomRatio)}x (wall room vs ±${"%.1f".format(expectedMovePct)}% implied move)")
            if (regime == ApexRegime.CALL_SQUEEZE) add("Gamma squeeze pressure pressing Call Wall (${callWall.toInt()})")
            if (regime == ApexRegime.PUT_FLUSH) add("Breakdown pressure pressing Put Wall (${putWall.toInt()})")
            if (corridorPos <= 0.30 && isBullish) add("Coiled support near Put Wall (${putWall.toInt()})")
            if (corridorPos >= 0.72 && isBearish) add("Overhead rejection near Call Wall (${callWall.toInt()})")
        }

        val riskWarnings = buildList {
            if (regime == ApexRegime.THETA_PIN) {
                add("Theta Pin zone: spot within ${"%.2f".format(abs(maxPainDistPct))}% of Max Pain — wait for breakout.")
            }
            if ((isBullish || isBearish) && headroomRatio < 0.85) {
                add("Tight wall headroom (${"%.2f".format(headroomRatio)}x expected move) — spread preferred over naked buy.")
            }
            if (isWeekly && recommendedStrategy.name.contains("SPREAD")) {
                add("Weekly expiry theta: vertical spread chosen to cut time decay.")
            }
            if (snap.ivRank >= 50) {
                add("Elevated IV Rank (${snap.ivRank}%): avoid naked option buys due to IV crush risk.")
            }
            if (!recommendedStrategy.isDefinedRisk) {
                add("No strong option edge (|OPI| ${abs(opiScore)}): wait for clear breakout past Put/Call Wall.")
            }
        }

        val isActionable = (isBullish || isBearish) && regime != ApexRegime.THETA_PIN && conviction >= 62
        val stratShort = when (recommendedStrategy) {
            FnoStrategy.BULL_CALL_SPREAD -> "BCS"
            FnoStrategy.BEAR_PUT_SPREAD -> "BPS"
            FnoStrategy.BUY_CALL -> "CE"
            FnoStrategy.BUY_PUT -> "PE"
            FnoStrategy.FUTURES_LONG -> "FUT+"
            FnoStrategy.FUTURES_SHORT -> "FUT-"
        }
        val badge = "OPI ${if (opiScore >= 0) "+$opiScore" else "$opiScore"} • EME ${"%.1f".format(headroomRatio)}x • $stratShort"

        return ApexOptionSignalAnalysis(
            symbol = snap.symbol,
            opiScore = opiScore,
            convictionScore = conviction,
            weightedPcr = weightedPcr,
            ivSkewPct = ivSkewPct,
            expectedMove = expectedMove,
            expectedMovePct = expectedMovePct,
            corridorPos = corridorPos,
            maxPainDistPct = maxPainDistPct,
            headroomRatio = headroomRatio,
            regime = regime,
            recommendedStrategy = recommendedStrategy,
            isBullish = isBullish,
            isBearish = isBearish,
            isActionable = isActionable,
            edgeReasons = edgeReasons,
            riskWarnings = riskWarnings,
            compactBadge = badge
        )
    }
}
