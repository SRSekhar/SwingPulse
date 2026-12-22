package com.example.data.remote

import android.util.Log
import com.example.data.model.AuditVerdict
import com.example.data.model.MarketBreadthSnapshot
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.data.model.ScreenerFilter
import com.example.data.model.SectorRrgPoint
import com.example.data.model.StockItem
import com.example.data.model.StockStage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "SwingPulseAI"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("""\b(?:429|503|504)\b""")
private val NON_TRANSIENT_HTTP_REGEX = Regex("""\b(?:400|401|403)\b""")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class AiSignalAuditResult(
    val symbol: String,
    val direction: String,
    val entryPrice: Double,
    val stopLoss: Double,
    val target1: Double,
    val target2: Double,
    val verdict: AuditVerdict,
    val auditScore: Int,
    val redFlags: List<String>,
    val auditSummary: String,
    val marketAlignment: String
)

data class ExtractedTradeSignal(
    val symbol: String,
    val direction: String,
    val entryPrice: Double,
    val stopLoss: Double,
    val target1: Double,
    val target2: Double,
    val timeframe: String,
    val rationale: String
)

class AiRepository {

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) {
                Log.e(TAG, "Primary model non-transient error (${e.javaClass.simpleName}): ${e.message?.take(180)}")
                throw e
            }
            Log.w(TAG, "Primary model transient error (${e.javaClass.simpleName}: ${e.message?.take(120)}); failing over to $FALLBACK_MODEL", e)
        }
        return try {
            withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Fallback model $FALLBACK_MODEL failed (${e.javaClass.simpleName}): ${e.message?.take(180)}", e)
            throw e
        }
    }

    // 1. General streaming text models (Ask AI, Market Pulse Brief, Rotation Commentary)
    private fun textModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryTextModel by lazy { textModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackTextModel by lazy { textModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    // 2. Structured JSON Screener Schema
    private val screenerSchema = Schema.obj(
        properties = mapOf(
            "minRsRating" to Schema.integer(description = "Minimum RS rating 1 to 99"),
            "minSeiScore" to Schema.integer(description = "Minimum SwingEdge Indicator score 0 to 100"),
            "maxDistanceFromHighPct" to Schema.double(description = "Max percent below 52-week high, e.g. 10.0"),
            "minVolumeRatio" to Schema.double(description = "Minimum volume spike ratio, e.g. 1.5"),
            "minEpsGrowthPct" to Schema.double(description = "Minimum YoY EPS growth percent"),
            "stages" to Schema.array(
                items = Schema.enumeration(listOf("STAGE_1", "STAGE_2", "STAGE_3", "STAGE_4")),
                description = "Matching Stan Weinstein stages"
            ),
            "patterns" to Schema.array(
                items = Schema.string(),
                description = "Matching setup patterns from allowed list"
            ),
            "sector" to Schema.string(description = "Optional sector keyword if explicitly requested", nullable = true),
            "explanation" to Schema.string(description = "Short 1-sentence summary of applied filters")
        ),
        optionalProperties = listOf("sector")
    )

    private fun screenerModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = screenerSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryScreenerModel by lazy { screenerModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackScreenerModel by lazy { screenerModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    // 3. Structured JSON Signal Auditor Schema
    private val signalAuditSchema = Schema.obj(
        properties = mapOf(
            "symbol" to Schema.string(description = "Extracted ticker symbol uppercase or UNKNOWN"),
            "direction" to Schema.enumeration(listOf("LONG", "SHORT", "UNKNOWN")),
            "entryPrice" to Schema.double(description = "Numeric entry price or 0"),
            "stopLoss" to Schema.double(description = "Numeric stop loss price or 0"),
            "target1" to Schema.double(description = "First profit target price or 0"),
            "target2" to Schema.double(description = "Second profit target price or 0"),
            "verdict" to Schema.enumeration(listOf("PASS", "CAUTION", "REJECT")),
            "auditScore" to Schema.integer(description = "0 to 100 risk quality score"),
            "redFlags" to Schema.array(
                items = Schema.string(),
                description = "Specific risk issues, hype language, or geometry errors"
            ),
            "auditSummary" to Schema.string(description = "Concise 1-2 sentence audit verdict and sizing note"),
            "marketAlignment" to Schema.string(description = "1 sentence assessing fit with current market regime")
        )
    )

    private fun auditModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = signalAuditSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryAuditModel by lazy { auditModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackAuditModel by lazy { auditModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    // 4. Multimodal File / Screenshot / PDF / Multi-Signal Extractor Schema
    private val multiSignalSchema = Schema.obj(
        properties = mapOf(
            "documentSummary" to Schema.string(description = "Brief 1-sentence summary of what the message or file contains"),
            "signals" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "symbol" to Schema.string(description = "Ticker symbol uppercase, e.g. HAL, NVDA, RELIANCE"),
                        "direction" to Schema.enumeration(listOf("LONG", "SHORT", "UNKNOWN")),
                        "entryPrice" to Schema.double(description = "Numeric entry price or 0 if omitted"),
                        "stopLoss" to Schema.double(description = "Numeric stop-loss price or 0 if omitted"),
                        "target1" to Schema.double(description = "First target price or 0 if omitted"),
                        "target2" to Schema.double(description = "Second target price or 0 if omitted"),
                        "timeframe" to Schema.string(description = "SWING, INTRADAY, POSITIONAL, BTST, or DAILY"),
                        "rationale" to Schema.string(description = "Short setup note from the file/message")
                    )
                ),
                description = "All actionable trade setups found (max 8; empty if purely news/chat)"
            )
        )
    )

    private fun extractorModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = multiSignalSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryExtractorModel by lazy { extractorModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackExtractorModel by lazy { extractorModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    suspend fun extractSignalsFromAttachment(
        captionOrText: String,
        attachmentName: String?,
        mimeType: String?,
        fileBytes: ByteArray?,
        decodedText: String? = null
    ): Pair<String, List<ExtractedTradeSignal>> {
        val promptText = buildString {
            appendLine("You are Agent 1 (Signal Reader & File Extractor) for a disciplined swing-trading desk.")
            appendLine("Read the message text, caption, and any attached file (PDF, chart screenshot, tip card, CSV, or text note).")
            appendLine("Extract every distinct actionable stock/F&O trade setup (up to 8). If no trade idea is present, return an empty signals array.")
            appendLine("STRICT RULE: Ignore fundamental analysis posts, industry overviews, earnings summaries, management guidance, capex plans, investment theses, revenue/EBITDA/PAT/CAGR/FY targets, and 'Vision 20XX' projections. Never convert revenue, margin, EPS, capacity, or percentage figures into entry/stop/target prices.")
            appendLine("Only extract a signal when there is a real actionable trade call (ticker + direction or explicit trade entry/stop-loss/target levels). Never invent prices; use 0 for missing values.")
            if (!attachmentName.isNullOrBlank()) {
                appendLine("Attachment name: $attachmentName (${mimeType.orEmpty()})")
            }
            if (captionOrText.isNotBlank()) {
                appendLine("Message/Caption:")
                appendLine(captionOrText.take(4000))
            }
            if (!decodedText.isNullOrBlank()) {
                appendLine("File Text Content:")
                appendLine(decodedText.take(16000))
            }
        }

        val inputContent = content {
            if (fileBytes != null && !mimeType.isNullOrBlank() &&
                (mimeType.startsWith("image/") || mimeType == "application/pdf")
            ) {
                inlineData(fileBytes, mimeType)
            }
            text(promptText)
        }

        val rawJson = runWithFallback(primaryExtractorModel, fallbackExtractorModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Empty AI response from extractor model")
        }
        val json = JSONObject(rawJson)
        val summary = json.optString("documentSummary", "Analyzed message content.")
        val arr = json.optJSONArray("signals")
        val extracted = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val symbol = obj.optString("symbol").trim().uppercase()
                    if (symbol.isBlank() || symbol == "UNKNOWN") continue
                    add(
                        ExtractedTradeSignal(
                            symbol = symbol,
                            direction = obj.optString("direction", "UNKNOWN").uppercase(),
                            entryPrice = obj.optDouble("entryPrice", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
                            stopLoss = obj.optDouble("stopLoss", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
                            target1 = obj.optDouble("target1", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
                            target2 = obj.optDouble("target2", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
                            timeframe = obj.optString("timeframe", "SWING").uppercase().ifBlank { "SWING" },
                            rationale = obj.optString("rationale", "").trim()
                        )
                    )
                }
            }
        }
        return summary to extracted.take(8)
    }

    suspend fun parseAiScreener(
        naturalQuery: String,
        allowedPatterns: List<String>,
        availableSectors: List<String>
    ): Pair<ScreenerFilter, String> {
        val prompt = """
            Convert this swing trader's plain-English stock screener request into structured filters.
            Query: "$naturalQuery"
            Allowed patterns: ${allowedPatterns.joinToString(", ")}
            Available sectors: ${availableSectors.joinToString(", ")}
            Rules:
            - Default minRsRating to 1, minSeiScore to 0, maxDistanceFromHighPct to 100.0, minVolumeRatio to 0.0, minEpsGrowthPct to -100.0 if not implied.
            - "near 52w high" means maxDistanceFromHighPct <= 6.0.
            - "high volume" or "volume surge" means minVolumeRatio >= 1.5.
            - Only return pattern names verbatim from the allowed patterns list.
            - Only return sector if the query names one of the available sectors; otherwise null.
        """.trimIndent()

        val rawJson = runWithFallback(primaryScreenerModel, fallbackScreenerModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Empty AI response from screener model")
        }
        val json = JSONObject(rawJson)
        val stagesArray = json.optJSONArray("stages")
        val stages = mutableSetOf<StockStage>()
        if (stagesArray != null) {
            for (i in 0 until stagesArray.length()) {
                runCatching { StockStage.valueOf(stagesArray.getString(i)) }.getOrNull()?.let(stages::add)
            }
        }
        val patternsArray = json.optJSONArray("patterns")
        val patterns = mutableSetOf<String>()
        if (patternsArray != null) {
            for (i in 0 until patternsArray.length()) {
                val p = patternsArray.getString(i)
                if (allowedPatterns.any { it.equals(p, ignoreCase = true) }) {
                    patterns.add(allowedPatterns.first { it.equals(p, ignoreCase = true) })
                }
            }
        }
        val sectorRaw = if (json.isNull("sector")) null else json.optString("sector").takeIf { it.isNotBlank() }
        val matchedSector = sectorRaw?.let { req ->
            availableSectors.firstOrNull { it.contains(req, ignoreCase = true) || req.contains(it, ignoreCase = true) }
        }

        val filter = ScreenerFilter(
            query = "",
            selectedPatterns = patterns,
            minRsRating = json.optInt("minRsRating", 1).coerceIn(1, 99),
            minSeiScore = json.optInt("minSeiScore", 0).coerceIn(0, 100),
            stages = stages,
            maxDistanceFromHighPct = json.optDouble("maxDistanceFromHighPct", 100.0).coerceIn(1.0, 100.0),
            minVolumeRatio = json.optDouble("minVolumeRatio", 0.0).coerceIn(0.0, 10.0),
            minEpsGrowthPct = json.optDouble("minEpsGrowthPct", -100.0),
            selectedSector = matchedSector
        )
        return filter to json.optString("explanation", "Filters applied from your prompt.")
    }

    suspend fun auditTelegramSignal(
        rawMessage: String,
        parsed: ParsedSignal,
        quant: QuantRiskAudit,
        riskProfile: RiskProfile,
        breadth: MarketBreadthSnapshot,
        matchedStock: StockItem?
    ): AiSignalAuditResult {
        val stockContext = matchedStock?.let {
            "Matched Stock Context: ${it.symbol} (${it.sector}), Price=${it.price}, RS=${it.rsRating}, Stage=${it.stage.label}, SEI=${it.seiScore}, Dist52wH=${it.distanceFrom52wHighPct}%, Patterns=${it.patterns.joinToString(", ")}"
        } ?: "No local catalog match for ticker ${parsed.symbol}."

        val prompt = """
            You are a strict institutional swing-trading risk auditor reviewing an incoming Telegram trading signal.
            Raw Telegram message:
            <<<
            $rawMessage
            >>>

            Initial parsed fields: symbol=${parsed.symbol}, direction=${parsed.direction}, entry=${parsed.entryPrice}, SL=${parsed.stopLoss}, TP1=${parsed.target1}, TP2=${parsed.target2}
            Quant Risk Check: R:R=${"%.2f".format(quant.riskRewardRatio)}, StopDist=${"%.1f".format(quant.stopDistancePct)}%, SuggestedQty=${quant.recommendedQty}, RedFlags=${quant.redFlags.joinToString("; ")}
            Trader Risk Profile: Capital=${riskProfile.currencySymbol}${riskProfile.accountCapital}, MaxRiskPerTrade=${riskProfile.maxRiskPctPerTrade}%, MinRR=${riskProfile.minRewardRiskRatio}
            Market Context: ${breadth.market.label}, Regime=${breadth.regime.label}, HealthScore=${breadth.healthScore}/100, Above50EMA=${breadth.pctAbove50Ema}%
            $stockContext

            Audit strictly for:
            1. Missing or invalid stop-loss/target price geometry
            2. Hype/scam/FOMO/guaranteed-return red flags
            3. Risk-to-reward adequacy and stop width
            4. Alignment with current market regime and stock stage/RS
            Be blunt, concise, and educational (not investment advice).
        """.trimIndent()

        val rawJson = runWithFallback(primaryAuditModel, fallbackAuditModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                sb.append(chunk.text.orEmpty())
            }
            sb.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("Empty AI response from auditor model")
        }
        val json = JSONObject(rawJson)
        val flagsArr = json.optJSONArray("redFlags")
        val flags = buildList {
            if (flagsArr != null) {
                for (i in 0 until flagsArr.length()) {
                    flagsArr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }
        val verdict = runCatching { AuditVerdict.valueOf(json.optString("verdict", quant.verdict.name)) }
            .getOrDefault(quant.verdict)

        return AiSignalAuditResult(
            symbol = json.optString("symbol", parsed.symbol).uppercase().ifBlank { parsed.symbol },
            direction = json.optString("direction", parsed.direction.name),
            entryPrice = json.optDouble("entryPrice", parsed.entryPrice),
            stopLoss = json.optDouble("stopLoss", parsed.stopLoss),
            target1 = json.optDouble("target1", parsed.target1),
            target2 = json.optDouble("target2", parsed.target2),
            verdict = verdict,
            auditScore = json.optInt("auditScore", quant.score).coerceIn(0, 100),
            redFlags = flags.ifEmpty { quant.redFlags },
            auditSummary = json.optString("auditSummary", quant.summary),
            marketAlignment = json.optString("marketAlignment", quant.marketAlignment)
        )
    }

    suspend fun streamStockResearch(
        stock: StockItem,
        question: String,
        breadth: MarketBreadthSnapshot,
        onChunk: (String) -> Unit
    ): String {
        val prompt = """
            You are a concise swing-trading research analyst. Answer strictly based on the provided technical and fundamental context for educational research (not financial advice).
            Stock: ${stock.symbol} (${stock.name}) • ${stock.sector} / ${stock.industry} (${stock.market.label})
            Price: ${stock.market.currencySymbol}${stock.price} (${stock.changePct}%) | 52W High Dist: ${stock.distanceFrom52wHighPct}%
            EMAs: 20=${stock.ema20}, 50=${stock.ema50}, 200=${stock.ema200}
            Ratings: RS=${stock.rsRating}/99, MomRank=${stock.momentumRank}/99, SEI=${stock.seiScore}/100, Stage=${stock.stage.label}
            Indicators: RSI(14)=${stock.rsi14}, MACD Hist=${stock.macdHistogram}, VolRatio=${stock.volumeRatio}x
            Model Levels: Pivot=${stock.pivotPrice}, SL=${stock.stopLossSuggestion}, Target=${stock.targetSuggestion}
            Patterns: ${stock.patterns.joinToString(", ").ifBlank { "None active" }}
            Growth YoY: EPS=${stock.epsGrowthYoY}%, Sales=${stock.salesGrowthYoY}%
            Returns: 1W=${stock.return1W}%, 1M=${stock.return1M}%, 3M=${stock.return3M}%, 1Y=${stock.return1Y}%
            Market Breadth: Regime=${breadth.regime.label}, Health=${breadth.healthScore}/100, %Above50EMA=${breadth.pctAbove50Ema}%

            Trader's Question: "$question"
            Format cleanly with short bullet points covering setup quality, key risk levels, and what invalidates the thesis. Keep under 160 words.
        """.trimIndent()

        return streamText(prompt, onChunk)
    }

    suspend fun streamMarketPulseBrief(
        breadth: MarketBreadthSnapshot,
        topSectors: List<SectorRrgPoint>,
        onChunk: (String) -> Unit
    ): String {
        val sectorSummary = topSectors.take(5).joinToString("; ") {
            "${it.name} (${it.quadrant.label}, 1M ${it.return1M}%, B50=${it.breadthAbove50EmaPct}%)"
        }
        val prompt = """
            Provide a sharp, concise swing-trader Market Pulse brief based on this EOD breadth snapshot (educational research only).
            Market: ${breadth.market.label} | Regime: ${breadth.regime.label} | Health Score: ${breadth.healthScore}/100
            % > 20EMA: ${breadth.pctAbove20Ema}% | % > 50EMA: ${breadth.pctAbove50Ema}% | % > 200EMA: ${breadth.pctAbove200Ema}%
            A/D: ${breadth.advances}/${breadth.declines} | 52W High/Low: ${breadth.new52wHighs}/${breadth.new52wLows} | Dist Days: ${breadth.distributionDays}
            Stage Dist: S1=${breadth.stage1Pct}%, S2=${breadth.stage2Pct}%, S3=${breadth.stage3Pct}%, S4=${breadth.stage4Pct}%
            Sectors: $sectorSummary
            Respond in 4 crisp bullet points: Regime Verdict, Recommended Exposure, Where to Focus, Key Risk. Keep under 120 words.
        """.trimIndent()

        return streamText(prompt, onChunk)
    }

    suspend fun streamRotationBrief(
        sectors: List<SectorRrgPoint>,
        market: MarketUniverse,
        onChunk: (String) -> Unit
    ): String {
        val detail = sectors.joinToString("\n") {
            "- ${it.name}: ${it.quadrant.label} (RS-Ratio=${it.rsRatio}, RS-Mom=${it.rsMomentum}, 1W=${it.return1W}%, 1M=${it.return1M}%, Breadth50=${it.breadthAbove50EmaPct}%)"
        }
        val prompt = """
            Analyze this ${market.label} Relative Rotation Graph (RRG) snapshot in under 110 words for a swing trader:
            $detail
            Highlight: (1) Strongest leading sectors, (2) Early improving rotation candidates, (3) Weakening/lagging sectors to avoid. Keep bullet points crisp.
        """.trimIndent()

        return streamText(prompt, onChunk)
    }

    private suspend fun streamText(prompt: String, onChunk: (String) -> Unit): String {
        return runWithFallback(primaryTextModel, fallbackTextModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    sb.append(delta)
                    onChunk(sb.toString())
                }
            }
            sb.toString()
        }
    }
}
