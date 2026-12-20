package com.example.data.remote

import com.example.data.model.AuditVerdict
import com.example.data.model.MarketBreadthSnapshot
import com.example.data.model.MarketRegime
import com.example.data.model.RiskProfile
import com.example.data.model.SignalDirection
import com.example.data.model.StockItem
import kotlin.math.abs
import kotlin.math.floor

data class ParsedSignal(
    val symbol: String,
    val direction: SignalDirection,
    val entryPrice: Double,
    val stopLoss: Double,
    val target1: Double,
    val target2: Double,
    val timeframe: String
)

data class QuantRiskAudit(
    val riskRewardRatio: Double,
    val recommendedQty: Int,
    val estimatedRiskAmount: Double,
    val riskPctOfCapital: Double,
    val stopDistancePct: Double,
    val positionValue: Double,
    val positionAllocationPct: Double,
    val score: Int,
    val verdict: AuditVerdict,
    val redFlags: List<String>,
    val summary: String,
    val marketAlignment: String
)

object SignalParser {
    private val buyKeywords = Regex("""\b(BUY|LONG|ACCUMULATE|BREAKOUT|CALL|BULLISH)\b""", RegexOption.IGNORE_CASE)
    private val sellKeywords = Regex("""\b(SELL|SHORT|PUT|BEARISH|EXIT\s+LONG)\b""", RegexOption.IGNORE_CASE)
    private val hypeKeywords = Regex(
        """\b(GUARANTEED|100%|JACKPOT|SURE\s*SHOT|MULTIBAGGER|NO\s*RISK|ALL\s*IN|URGENT|MOON|ROCKET|INSIDER)\b""",
        RegexOption.IGNORE_CASE
    )
    private val stopRegex = Regex(
        """(?i)(?:SL|STOP\s*LOSS|STOP|S/L)\s*[:=@\-]?\s*(?:₹|\$|RS\.?|INR|USD)?\s*(\d+(?:[.,]\d+)?)"""
    )
    private val entryRegex = Regex(
        """(?i)(?:ENTRY|BUY\s*AT|SELL\s*AT|CMP|ABOVE|BELOW|PRICE|AT|@)\s*[:=@\-]?\s*(?:₹|\$|RS\.?|INR|USD)?\s*(\d+(?:[.,]\d+)?)"""
    )
    private val targetRegex = Regex(
        """(?i)(?:TP\s*1?|TGT\s*1?|TARGET\s*1?|T1)\s*[:=@\-]?\s*(?:₹|\$|RS\.?|INR|USD)?\s*(\d+(?:[.,]\d+)?)"""
    )
    private val target2Regex = Regex(
        """(?i)(?:TP\s*2|TGT\s*2|TARGET\s*2|T2)\s*[:=@\-]?\s*(?:₹|\$|RS\.?|INR|USD)?\s*(\d+(?:[.,]\d+)?)"""
    )
    private val timeframeRegex = Regex(
        """(?i)\b(INTRADAY|BTST|STBT|SWING|POSITIONAL|SHORT\s*TERM|MEDIUM\s*TERM|DAILY|WEEKLY|4H|1H|15M)\b"""
    )
    private val tickerHashRegex = Regex("""[#\$]([A-Z][A-Z0-9&\-]{1,12})\b""")
    private val tickerLabelRegex = Regex(
        """(?i)\b(?:BUY|SELL|LONG|SHORT|STOCK|SYMBOL|TICKER)\s*[:\-]?\s*([A-Z][A-Z0-9&\-]{1,12})\b"""
    )
    private val excludedWords = setOf(
        "BUY", "SELL", "LONG", "SHORT", "AT", "ABOVE", "BELOW", "CMP", "ENTRY",
        "SL", "STOP", "LOSS", "TGT", "TARGET", "TP", "SWING", "INTRADAY", "CALL",
        "PUT", "NOW", "ONLY", "FOR", "THE", "AND", "WITH", "HIGH", "RISK", "RS", "INR", "USD"
    )

    fun looksLikeTradingSignal(text: String): Boolean {
        val hasDir = buyKeywords.containsMatchIn(text) || sellKeywords.containsMatchIn(text)
        val hasPrice = Regex("""\d{2,6}(?:\.\d+)?""").containsMatchIn(text)
        val hasLevels = stopRegex.containsMatchIn(text) || targetRegex.containsMatchIn(text) || entryRegex.containsMatchIn(text)
        return (hasDir && hasPrice) || (hasLevels && hasPrice)
    }

    fun parse(rawText: String): ParsedSignal {
        val direction = when {
            sellKeywords.containsMatchIn(rawText) && !buyKeywords.containsMatchIn(rawText) -> SignalDirection.SHORT
            buyKeywords.containsMatchIn(rawText) -> SignalDirection.LONG
            else -> SignalDirection.UNKNOWN
        }

        val symbol = extractSymbol(rawText)
        val entry = entryRegex.find(rawText)?.groupValues?.getOrNull(1)?.cleanNumber() ?: 0.0
        val stop = stopRegex.find(rawText)?.groupValues?.getOrNull(1)?.cleanNumber() ?: 0.0
        val tp1 = targetRegex.find(rawText)?.groupValues?.getOrNull(1)?.cleanNumber() ?: 0.0
        val tp2 = target2Regex.find(rawText)?.groupValues?.getOrNull(1)?.cleanNumber() ?: 0.0
        val tf = timeframeRegex.find(rawText)?.groupValues?.getOrNull(1)?.uppercase() ?: "SWING"

        return ParsedSignal(
            symbol = symbol,
            direction = direction,
            entryPrice = entry,
            stopLoss = stop,
            target1 = tp1,
            target2 = tp2,
            timeframe = tf
        )
    }

    private fun extractSymbol(text: String): String {
        tickerHashRegex.findAll(text).forEach { m ->
            val candidate = m.groupValues[1].uppercase()
            if (candidate !in excludedWords) return candidate
        }
        tickerLabelRegex.findAll(text).forEach { m ->
            val candidate = m.groupValues[1].uppercase()
            if (candidate !in excludedWords) return candidate
        }
        Regex("""\b([A-Z]{2,10}(?:&[A-Z]{1,4})?)\b""").findAll(text).forEach { m ->
            val candidate = m.groupValues[1]
            if (candidate !in excludedWords) return candidate
        }
        return "UNKNOWN"
    }

    private fun String.cleanNumber(): Double = replace(",", "").toDoubleOrNull() ?: 0.0

    fun computeQuantRisk(
        rawMessage: String,
        parsed: ParsedSignal,
        riskProfile: RiskProfile,
        breadth: MarketBreadthSnapshot,
        matchedStock: StockItem?
    ): QuantRiskAudit {
        val redFlags = mutableListOf<String>()
        var score = 88

        if (parsed.symbol == "UNKNOWN") {
            redFlags.add("Ticker symbol could not be verified.")
            score -= 22
        }
        if (parsed.direction == SignalDirection.UNKNOWN) {
            redFlags.add("Trade direction (LONG/SHORT) is ambiguous.")
            score -= 18
        }
        if (hypeKeywords.containsMatchIn(rawMessage)) {
            redFlags.add("Promotional / FOMO hype language detected.")
            score -= 28
        }

        val entry = parsed.entryPrice
        val sl = parsed.stopLoss
        val tp1 = parsed.target1

        if (entry <= 0.0) {
            redFlags.add("Missing valid entry price.")
            score -= 25
        }
        if (sl <= 0.0) {
            redFlags.add("CRITICAL: No Stop-Loss provided.")
            score -= 40
        }
        if (tp1 <= 0.0) {
            redFlags.add("Missing profit target (TP1).")
            score -= 15
        }

        // Price geometry validation
        if (entry > 0.0 && sl > 0.0) {
            if (parsed.direction == SignalDirection.LONG && sl >= entry) {
                redFlags.add("Invalid geometry: Stop-Loss is at/above Entry for LONG.")
                score -= 45
            }
            if (parsed.direction == SignalDirection.SHORT && sl <= entry) {
                redFlags.add("Invalid geometry: Stop-Loss is at/below Entry for SHORT.")
                score -= 45
            }
        }
        if (entry > 0.0 && tp1 > 0.0) {
            if (parsed.direction == SignalDirection.LONG && tp1 <= entry) {
                redFlags.add("Invalid geometry: Target is at/below Entry for LONG.")
                score -= 35
            }
            if (parsed.direction == SignalDirection.SHORT && tp1 >= entry) {
                redFlags.add("Invalid geometry: Target is at/above Entry for SHORT.")
                score -= 35
            }
        }

        val riskPerShare = if (entry > 0.0 && sl > 0.0) abs(entry - sl) else 0.0
        val rewardPerShare = if (entry > 0.0 && tp1 > 0.0) abs(tp1 - entry) else 0.0
        val rr = if (riskPerShare > 0.0001 && rewardPerShare > 0.0) rewardPerShare / riskPerShare else 0.0
        val stopDistPct = if (entry > 0.0 && riskPerShare > 0.0) (riskPerShare / entry) * 100.0 else 0.0

        if (stopDistPct > 12.0) {
            redFlags.add("Wide Stop-Loss (${"%.1f".format(stopDistPct)}% away from entry).")
            score -= 18
        }
        if (rr > 0.0 && rr < riskProfile.minRewardRiskRatio) {
            redFlags.add("R:R ${"%.2f".format(rr)} below minimum ${"%.1f".format(riskProfile.minRewardRiskRatio)}.")
            score -= 20
        } else if (rr >= 2.5) {
            score += 6
        }

        // Regime sizing factor
        val regimeScale = when (breadth.regime) {
            MarketRegime.RISK_ON -> 1.0
            MarketRegime.CAUTION -> 0.65
            MarketRegime.RISK_OFF -> 0.4
        }
        val maxRiskBudget = riskProfile.accountCapital * (riskProfile.maxRiskPctPerTrade / 100.0) * regimeScale
        val rawQty = if (riskPerShare > 0.0001) floor(maxRiskBudget / riskPerShare).toInt() else 0
        val maxPosCapital = riskProfile.accountCapital * (riskProfile.maxSinglePositionPct / 100.0)
        val cappedQty = if (entry > 0.0) {
            minOf(rawQty, floor(maxPosCapital / entry).toInt()).coerceAtLeast(0)
        } else 0

        val actualRiskAmt = cappedQty * riskPerShare
        val actualRiskPct = if (riskProfile.accountCapital > 0) (actualRiskAmt / riskProfile.accountCapital) * 100.0 else 0.0
        val posValue = cappedQty * entry
        val allocPct = if (riskProfile.accountCapital > 0) (posValue / riskProfile.accountCapital) * 100.0 else 0.0

        val marketAlign = buildString {
            append("${breadth.market.label} is ${breadth.regime.label} (Health ${breadth.healthScore}).")
            if (matchedStock != null) {
                append(" ${matchedStock.symbol}: RS ${matchedStock.rsRating}, ${matchedStock.stage.label}, SEI ${matchedStock.seiScore}.")
                if (parsed.direction == SignalDirection.LONG && matchedStock.rsRating >= 80) {
                    score += 6
                } else if (parsed.direction == SignalDirection.LONG && matchedStock.rsRating < 55) {
                    redFlags.add("Weak relative strength (RS ${matchedStock.rsRating}) for LONG setup.")
                    score -= 14
                }
            }
            if (parsed.direction == SignalDirection.LONG && breadth.regime == MarketRegime.RISK_OFF) {
                redFlags.add("Counter-regime LONG during Risk-Off breadth.")
                score -= 12
            }
        }

        val finalScore = score.coerceIn(0, 100)
        val verdict = when {
            finalScore >= 72 && redFlags.none { it.startsWith("CRITICAL") || it.startsWith("Invalid geometry") } -> AuditVerdict.PASS
            finalScore >= 45 && redFlags.none { it.startsWith("Invalid geometry") } -> AuditVerdict.CAUTION
            else -> AuditVerdict.REJECT
        }

        val summary = when (verdict) {
            AuditVerdict.PASS -> "Disciplined setup with valid risk geometry and ${"%.2f".format(rr)}:1 R:R. Sized to ${riskProfile.currencySymbol}${"%.0f".format(actualRiskAmt)} max loss."
            AuditVerdict.CAUTION -> "Tradeable only with reduced sizing (${redFlags.size} risk check warning${if (redFlags.size == 1) "" else "s"})."
            AuditVerdict.REJECT -> "Blocked by risk audit: ${redFlags.firstOrNull() ?: "insufficient risk definition"}."
        }

        return QuantRiskAudit(
            riskRewardRatio = rr,
            recommendedQty = cappedQty,
            estimatedRiskAmount = actualRiskAmt,
            riskPctOfCapital = actualRiskPct,
            stopDistancePct = stopDistPct,
            positionValue = posValue,
            positionAllocationPct = allocPct,
            score = finalScore,
            verdict = verdict,
            redFlags = redFlags,
            summary = summary,
            marketAlignment = marketAlign
        )
    }

    val sampleSignals = listOf(
        "Breakout Alert #HAL\nBUY HAL @ 4695\nSL: 4480\nTP1: 5150\nTP2: 5380\nTimeframe: Swing\nTight VCP contraction on 2.4x volume." to "Alpha Swing Channel",
        "LONG #NVDA\nEntry: 143.00\nStop Loss: 135.00\nTarget 1: 162.00\nTarget 2: 174.00\nStage 2 breakout with strong RS." to "US Momentum Desk",
        "URGENT JACKPOT!! BUY XYZ NOW AT 520!! 100% GUARANTEED MULTIBAGGER 🚀 ALL IN!! Target 900!!" to "Hype Calls Group",
        "SELL #SBIN\nEntry: 825\nSL: 810\nTGT: 790\nIntraday breakdown" to "Misformatted Desk"
    )
}
