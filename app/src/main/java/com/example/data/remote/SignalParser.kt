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
        """(?i)\b(?:SL|STOP\s*LOSS|STOP|S/L)\s*[:=@\-]?\s*(?:₹|\$|RS\.?|INR|USD)?\s*(\d+(?:[.,]\d+)?)"""
    )
    private val entryRegex = Regex(
        """(?i)\b(?:ENTRY|BUY\s*AT|SELL\s*AT|CMP|ABOVE|BELOW|PRICE|AT)\s*[:=@\-]?\s*(?:₹|\$|RS\.?|INR|USD)?\s*(\d+(?:[.,]\d+)?)|@\s*(?:₹|\$|RS\.?|INR|USD)?\s*(\d+(?:[.,]\d+)?)"""
    )
    private val targetRegex = Regex(
        """(?i)\b(?:TP\s*1?|TGT\s*1?|TARGET\s*1?|T1)\s*[:=@\-]?\s*(?:₹|\$|RS\.?|INR|USD)?\s*(\d+(?:[.,]\d+)?)"""
    )
    private val target2Regex = Regex(
        """(?i)\b(?:TP\s*2|TGT\s*2|TARGET\s*2|T2)\s*[:=@\-]?\s*(?:₹|\$|RS\.?|INR|USD)?\s*(\d+(?:[.,]\d+)?)"""
    )
    private val trailingNonPriceUnitRegex = Regex(
        """^\s*(?:%|PCT\b|PERCENT\b|CR\b|CRORES?\b|LAKHS?\b|MN\b|BN\b|MILLIONS?\b|BILLIONS?\b|TONNES?\b|ACRES?\b|BPS\b|X\b|YEARS?\b|YRS?\b|MONTHS?\b|DAYS?\b|HRS?\b|FY\s*\d|Q[1-4]\b)""",
        RegexOption.IGNORE_CASE
    )
    private val proseMetricPrefixRegex = Regex(
        """(?:REVENUE|PROFIT|PAT|EPS|EBITDA|MARGIN|CAGR|GROWTH|CAPACITY|GUIDANCE|SALES|CAPEX|ORDER|INCOME|DEBT|SHARE|VOLUMES?|FY\s*2\d|HIGHER|LOWER|MANAGEMENT|APPROXIMATELY|APPROX\.?|EPR|TAX|GST|DUTY|OBLIGATION|RECYCLING|RECYCLED|ALLOCATION|TARGETING)\s+$""",
        RegexOption.IGNORE_CASE
    )
    private val strictStopLabelRegex = Regex(
        """(?i)\b(?:SL|STOP\s*LOSS|S/L)\s*[:=@\-]?\s*(?:₹|\$|RS\.?|INR|USD)?\s*\d+(?:[.,]\d+)?"""
    )
    private val strictEntryLabelRegex = Regex(
        """(?i)(?:\b(?:ENTRY|BUY\s*AT|SELL\s*AT|CMP)\s*[:=@\-]?\s*(?:₹|\$|RS\.?|INR|USD)?\s*\d+(?:[.,]\d+)?|\b(?:BUY|SELL|LONG|SHORT)\s+[#\$]?[A-Z][A-Z0-9&\-]{1,12}\s*(?:@|AT)\s*(?:₹|\$|RS\.?|INR|USD)?\s*\d+(?:[.,]\d+)?)"""
    )
    private val researchIndicatorRegexes = listOf(
        Regex("""\bINDUSTRY\s+OVERVIEW\b""", RegexOption.IGNORE_CASE),
        Regex("""\bBUSINESS\s+MODEL\b""", RegexOption.IGNORE_CASE),
        Regex("""\bFINANCIAL\s+PERFORMANCE\b""", RegexOption.IGNORE_CASE),
        Regex("""\bMANAGEMENT\s+GUIDANCE\b""", RegexOption.IGNORE_CASE),
        Regex("""\bINVESTMENT\s+THESIS\b""", RegexOption.IGNORE_CASE),
        Regex("""\bKEY\s+RISKS\b""", RegexOption.IGNORE_CASE),
        Regex("""\bPRODUCT\s+SEGMENTS?\b""", RegexOption.IGNORE_CASE),
        Regex("""\bGROWTH\s+DRIVERS?\b""", RegexOption.IGNORE_CASE),
        Regex("""\bREGULATORY\s+(?:TAILWINDS?|CHANGES?)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bCAPITAL\s+REQUIREMENTS?\b""", RegexOption.IGNORE_CASE),
        Regex("""\bPROJECT\s+DELAYS?\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:REVENUE|PROFIT|EBITDA|MARGIN)\s+(?:TARGET|TARGETS|GUIDANCE|GROWTH|CAGR)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bCONSOLIDATED\s+(?:REVENUE|EPS|PAT|EBITDA|RESULTS?)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:EBITDA|PAT|EPS|CAGR|CAPEX|PBT)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:Q[1-4]|H[12])\s*FY\s*\d{2,4}\b""", RegexOption.IGNORE_CASE),
        Regex("""\bFY\s*2\d\s+TARGETS?\b""", RegexOption.IGNORE_CASE),
        Regex("""\bVISION\s+20\d{2}\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:ANNUAL\s+REPORT|CONCALL|INVESTOR\s+PRESENTATION|EQUITY\s+RESEARCH|VALUATION)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:CRORES?|TONNES?|ACRES?)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bEND-OF-LIFE\b""", RegexOption.IGNORE_CASE)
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
        "SL", "STOP", "LOSS", "TGT", "TARGET", "TARGETS", "TP", "SWING", "INTRADAY",
        "CALL", "PUT", "NOW", "ONLY", "FOR", "THE", "AND", "WITH", "HIGH", "RISK",
        "RS", "INR", "USD", "NEW", "ALL", "OLD", "OUT", "NOT", "BUT", "CAN", "MAY",
        // Common uppercase prose / fundamental research headings
        "VISION", "OVERVIEW", "MODEL", "INDIA", "INDIAN", "GLOBAL", "INDUSTRY",
        "BUSINESS", "FINANCIAL", "PERFORMANCE", "MANAGEMENT", "GUIDANCE", "KEY",
        "RISKS", "RISK", "CHALLENGES", "NEXT", "GROWTH", "DRIVERS", "REGULATORY",
        "TAILWINDS", "POTENTIAL", "CHANGES", "PROJECT", "DELAYS", "CAPITAL",
        "REQUIREMENTS", "INVESTMENT", "THESIS", "PRODUCT", "SEGMENTS", "SEGMENT",
        "REVENUE", "PROFIT", "MARGIN", "EBITDA", "PAT", "EPS", "PBT", "CAGR",
        "CAPEX", "YOY", "QOQ", "EPR", "BIS", "GST", "CR", "CRORE", "CRORES",
        "LAKH", "LAKHS", "CAPACITY", "DOMESTIC", "IMPORTED", "ANNUAL", "REPORT",
        "UPDATE", "SUMMARY", "RESULT", "RESULTS", "CONCALL", "NOTE", "ALERT",
        "NEWS", "FLASH", "TOTAL", "NET", "GROSS", "DEBT", "EQUITY", "CASH", "FLOW",
        "CONSOLIDATED", "PREVIOUS", "YEAR", "HIGHER", "LOWER", "COMMERCIAL",
        "APPROVALS", "EXECUTION", "EXPOSURE", "COMPLEX", "INTEGRATED", "PLANT",
        "UNITS", "BATCH", "ONLINE", "FORMAL", "STATUS", "DATE", "TIME", "WEEK",
        "MONTH", "DAILY", "WEEKLY", "MONTHLY", "QUARTERLY", "STOCK", "MARKET",
        "TRADE", "TRADING", "POSITION", "SIGNAL", "SETUP", "BULL", "BEAR", "INDEX",
        "OPPORTUNITY", "RECYCLING", "RUBBER", "TYRE", "TYRES", "WASTE", "OMAN",
        "SOUTH", "AFRICA", "SAUDI", "ARABIA", "ANDHRA", "PRADESH", "VARALE",
        "FY", "FY24", "FY25", "FY26", "FY27", "FY28", "FY29", "FY30", "H1", "H2",
        "Q1", "Q2", "Q3", "Q4", "UPTO", "FROM", "INTO", "OVER", "UNDER", "ABOUT",
        "AFTER", "BEFORE", "DURING", "BETWEEN", "AMONG", "PLAN", "PLANS", "EXPECTED",
        "BREAKOUT", "BULLISH", "BEARISH", "ACCUMULATE", "EXIT", "MORE", "LESS", "THAN",
        "URGENT", "JACKPOT", "MULTIBAGGER", "GUARANTEED", "SURE", "SHOT", "INSIDER"
    )

    /** Returns true when a message looks like a fundamental research note / earnings summary rather than a trade call. */
    fun isFundamentalOrResearchPost(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val hasExplicitExecution = hasExplicitTradeExecution(trimmed)
        if (hasExplicitExecution) return false
        val hitCount = researchIndicatorRegexes.count { it.containsMatchIn(trimmed) }
        return hitCount >= 2 || (trimmed.length > 500 && hitCount >= 1)
    }

    private fun hasExplicitTradeExecution(text: String): Boolean {
        val hasStop = strictStopLabelRegex.containsMatchIn(text)
        val hasEntry = strictEntryLabelRegex.containsMatchIn(text)
        val hasDir = buyKeywords.containsMatchIn(text) || sellKeywords.containsMatchIn(text)
        return (hasEntry && hasStop) || (hasDir && hasStop && targetRegex.findAll(text).any { isValidPriceMatch(text, it, 1) })
    }

    private fun isValidPriceMatch(fullText: String, match: MatchResult, groupIndex: Int): Boolean {
        val valueGroup = match.groups[groupIndex] ?: return false
        val rawNum = valueGroup.value
        val number = rawNum.cleanNumber()
        if (number <= 0.0) return false

        // Reject values immediately followed by %, Cr, tonnes, acres, years, etc.
        val after = fullText.substring(valueGroup.range.last + 1, minOf(fullText.length, valueGroup.range.last + 20))
        if (trailingNonPriceUnitRegex.containsMatchIn(after)) return false

        // Reject matches preceded by financial-report metric nouns (e.g., "Revenue target: ₹1,000", "CAGR Above 25")
        val beforeStart = (match.range.first - 28).coerceAtLeast(0)
        val before = fullText.substring(beforeStart, match.range.first)
        if (proseMetricPrefixRegex.containsMatchIn(before)) return false

        // Reject bare 4-digit calendar years (1990..2035) when not preceded by currency symbol
        val matchedSnippet = match.value
        val hasCurrency = Regex("""(?:₹|\$|RS\.?|INR|USD)""", RegexOption.IGNORE_CASE).containsMatchIn(matchedSnippet)
        if (!hasCurrency && rawNum.matches(Regex("""(?:199\d|20[0-3]\d)"""))) return false

        return true
    }

    private fun findFirstValidPrice(text: String, regex: Regex): Double {
        for (match in regex.findAll(text)) {
            val groupIdx = if (match.groups[1] != null) 1 else if (match.groups.size > 2 && match.groups[2] != null) 2 else continue
            if (isValidPriceMatch(text, match, groupIdx)) {
                return match.groups[groupIdx]!!.value.cleanNumber()
            }
        }
        return 0.0
    }

    fun looksLikeTradingSignal(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (isFundamentalOrResearchPost(trimmed)) return false

        val hasDir = buyKeywords.containsMatchIn(trimmed) || sellKeywords.containsMatchIn(trimmed)
        val entry = findFirstValidPrice(trimmed, entryRegex)
        val stop = findFirstValidPrice(trimmed, stopRegex)
        val tp1 = findFirstValidPrice(trimmed, targetRegex)
        val hasValidLevel = entry > 0.0 || stop > 0.0 || tp1 > 0.0

        val hasTickerCue = tickerHashRegex.containsMatchIn(trimmed) || tickerLabelRegex.containsMatchIn(trimmed)
        return when {
            hasValidLevel && (hasDir || (stop > 0.0 && (entry > 0.0 || tp1 > 0.0))) -> true
            hasDir && hasTickerCue && hasValidLevel -> true
            else -> false
        }
    }

    fun parse(rawText: String): ParsedSignal {
        val direction = when {
            sellKeywords.containsMatchIn(rawText) && !buyKeywords.containsMatchIn(rawText) -> SignalDirection.SHORT
            buyKeywords.containsMatchIn(rawText) -> SignalDirection.LONG
            else -> SignalDirection.UNKNOWN
        }

        val symbol = extractSymbol(rawText)
        val entry = findFirstValidPrice(rawText, entryRegex)
        val stop = findFirstValidPrice(rawText, stopRegex)
        val tp1 = findFirstValidPrice(rawText, targetRegex)
        val tp2 = findFirstValidPrice(rawText, target2Regex)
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
            if (candidate in excludedWords) return@forEach
            // Ignore uppercase headings immediately followed by a year (e.g. "VISION 2029")
            val after = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 8))
            if (Regex("""^\s+20\d{2}\b""").containsMatchIn(after)) return@forEach
            return candidate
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
