package com.example.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.local.AppDatabase
import com.example.data.local.AppPreferences
import com.example.data.local.EventRiskLevel
import com.example.data.local.MarketCatalog
import com.example.data.local.PreferencesRepository
import com.example.data.local.SignalDeduper
import com.example.data.local.TradeCostsAndEvents
import com.example.data.model.AuditVerdict
import com.example.data.model.MarketUniverse
import com.example.data.model.SignalDirection
import com.example.data.model.TelegramMetaEntity
import com.example.data.model.TelegramSignalEntity
import com.example.security.AppCheckStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import java.nio.charset.Charset

private const val DESK_TAG = "MultiAgentDesk"

enum class AgentStage(val shortName: String) {
    READER("Reader"),
    ANALYST("Analyst"),
    RISK_AUDITOR("Risk"),
    COMMANDER("Commander")
}

data class AgentSyncReport(
    val messagesScanned: Int = 0,
    val attachmentsAnalyzed: Int = 0,
    val signalsCreated: Int = 0,
    val lastError: String? = null,
    val agentTrace: String = ""
)

data class NseAutoScanReport(
    val stocksCreated: Int = 0,
    val fnoCreated: Int = 0,
    val liveRefreshSummary: LiveRefreshSummary? = null,
    val lastNote: String? = null,
    val skippedBusy: Boolean = false
) {
    val totalCreated: Int get() = stocksCreated + fnoCreated
}

data class AttachmentPayload(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray
)

/**
 * Autonomous 4-Agent Signal Desk:
 * - Agent 1 (Reader): Parses raw text, captions, CSV/TXT files, PDFs, and chart screenshots (multimodal Gemini).
 * - Agent 2 (Analyst): Cross-checks extracted ticker against MarketCatalog, Regime, RS, Stage & Event Risk.
 * - Agent 3 (Risk Auditor): Enforces SL/TP geometry, Net R:R, hype checks, position sizing & AI strict audit.
 * - Agent 4 (Commander): Finalizes verdict, persists to Room, records 4-agent trace & fires alerts.
 */
object MultiAgentSignalDesk {

    private val textExtensions = setOf("txt", "csv", "md", "tsv", "log", "json")
    private val syncMutex = Mutex()
    private val nseGenMutex = Mutex()

    /** True for temporary network/doze/overlap failures where Telegram should stay Connected and retry. */
    fun isTransientTelegramError(error: Throwable): Boolean {
        if (error is UnknownHostException ||
            error is SocketTimeoutException ||
            error is ConnectException ||
            error is SSLException ||
            error is TimeoutCancellationException ||
            error is IOException
        ) return true
        val msg = error.message.orEmpty().lowercase()
        return isTransientTelegramErrorMessage(msg)
    }

    fun isTransientTelegramErrorMessage(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val low = message.lowercase()
        return "unable to resolve host" in low ||
            "cannot resolve" in low ||
            "timed out" in low ||
            "connection refused" in low ||
            "connection reset" in low ||
            "network error" in low ||
            "tls/ssl" in low ||
            "terminated by other getupdates" in low ||
            "http 429" in low ||
            "rate limited" in low ||
            "http 5" in low ||
            "bad gateway" in low ||
            "service unavailable" in low
    }

    /** True only when the Bot Token/webhook itself needs user action to fix. */
    fun isFatalTelegramErrorMessage(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        if (isTransientTelegramErrorMessage(message)) return false
        val low = message.lowercase()
        return "http 401" in low ||
            "unauthorized" in low ||
            "http 404" in low ||
            "not found" in low ||
            "no telegram bot token" in low ||
            "webhook is active" in low ||
            "can't use getupdates method while webhook" in low
    }

    fun inferMimeType(fileName: String?, explicitMime: String?): String {
        val cleanMime = explicitMime?.trim()?.lowercase().orEmpty()
        if (cleanMime.isNotBlank() && cleanMime != "application/octet-stream") return cleanMime
        val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return when (ext) {
            "pdf" -> "application/pdf"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "csv" -> "text/csv"
            "md" -> "text/markdown"
            "json" -> "application/json"
            "txt", "tsv", "log" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    fun isSupportedAttachment(fileName: String?, mimeType: String?): Boolean {
        val mime = inferMimeType(fileName, mimeType)
        val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return mime == "application/pdf" ||
            mime.startsWith("image/") ||
            mime.startsWith("text/") ||
            mime == "application/json" ||
            ext in textExtensions
    }

    fun isTextLikeAttachment(fileName: String?, mimeType: String?): Boolean {
        val mime = inferMimeType(fileName, mimeType)
        val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return mime.startsWith("text/") || mime == "application/json" || ext in textExtensions
    }

    fun shouldDownloadAttachmentsOnNetwork(
        allowAttachments: Boolean,
        wifiOnly: Boolean,
        isUnmeteredNetwork: Boolean
    ): Boolean = allowAttachments && (!wifiOnly || isUnmeteredNetwork)

    fun isUnmeteredNetwork(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    /** Formats a deterministic 4-agent execution trace stored with each audited signal. */
    fun buildAgentTrace(
        readerNote: String,
        analystMatched: Boolean,
        riskScore: Int,
        verdict: AuditVerdict,
        aiUsed: Boolean
    ): String {
        val mode = if (aiUsed) "AI" else "Quant"
        return "A1 Reader($readerNote) -> A2 Analyst(${if (analystMatched) "Matched" else "Unlisted"}) -> A3 Risk($riskScore/100 $mode) -> A4 Cmd(${verdict.name})"
    }

    private val apiKeyRedactionRegex = Regex("""AIza[0-9A-Za-z_-]{10,}""")
    private val botTokenRedactionRegex = Regex("""bot\d+:[0-9A-Za-z_-]{10,}""")
    private val httpStatusRegex = Regex("""\b(4\d\d|5\d\d)\b""")

    /** Formats a concise, user-safe reason for a Firebase AI failure without leaking tokens. */
    fun formatAiFailureReason(
        error: Throwable,
        appCheckHint: String? = AppCheckStatus.diagnosticHint
    ): String {
        val rawMsg = error.message.orEmpty()
            .replace(apiKeyRedactionRegex, "[redacted]")
            .replace(botTokenRedactionRegex, "[redacted]")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val low = rawMsg.lowercase()

        return when {
            "app check" in low || "appcheck" in low || "attestation" in low -> {
                val hint = appCheckHint?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                "App Check 403$hint"
            }
            error is UnknownHostException || error is ConnectException || "unable to resolve host" in low ->
                "no network / DNS error"
            error is TimeoutCancellationException || error is SocketTimeoutException || "timed out" in low || "deadline exceeded" in low ->
                "AI timed out"
            "quota" in low || "resource_exhausted" in low || "resource exhausted" in low || "429" in low || "too many requests" in low ->
                "rate limit / quota (429)"
            "empty ai response" in low ->
                "empty AI response"
            error.javaClass.simpleName == "JSONException" ->
                "invalid JSON from AI"
            "403" in low -> {
                val hint = appCheckHint?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                "HTTP 403 denied$hint"
            }
            "401" in low -> "HTTP 401 unauthorized"
            "404" in low -> "HTTP 404 model/endpoint not found"
            "503" in low || "unavailable" in low || "overloaded" in low -> "AI overloaded (503)"
            error is IOException -> "network error (${error.javaClass.simpleName})"
            else -> {
                val status = httpStatusRegex.find(rawMsg)?.value
                val snippet = rawMsg.take(72)
                when {
                    status != null && snippet.isNotBlank() -> "HTTP $status: $snippet"
                    snippet.isNotBlank() -> "${error.javaClass.simpleName}: $snippet"
                    else -> error.javaClass.simpleName
                }
            }
        }
    }

    /** Formats a signal card into clean plain text suitable for Copy or Android Share. */
    fun formatSignalForShare(signal: TelegramSignalEntity, currency: String): String = buildString {
        val ts = if (signal.receivedAtMillis > 0L) {
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(signal.receivedAtMillis))
        } else ""
        appendLine("SwingPulse Signal — ${signal.direction} ${signal.symbol} (${signal.timeframe})")
        appendLine("Verdict: ${signal.verdict} (${signal.auditScore}/100) • ${if (signal.isAiAudited) "AI Audited" else "Local Quant"}")
        appendLine("Source: ${signal.sourceChat}${if (ts.isNotBlank()) " • $ts" else ""}")
        if (signal.entryPrice > 0 || signal.stopLoss > 0 || signal.target1 > 0) {
            append("Entry: ${if (signal.entryPrice > 0) "$currency${"%.2f".format(signal.entryPrice)}" else "—"}")
            append(" | SL: ${if (signal.stopLoss > 0) "$currency${"%.2f".format(signal.stopLoss)}" else "MISSING"}")
            append(" | TP1: ${if (signal.target1 > 0) "$currency${"%.2f".format(signal.target1)}" else "—"}")
            if (signal.target2 > 0) append(" | TP2: $currency${"%.2f".format(signal.target2)}")
            if (signal.riskRewardRatio > 0) append(" | R:R ${"%.2f".format(signal.riskRewardRatio)}:1")
            appendLine()
        }
        if (signal.recommendedQty > 0 || signal.estimatedRiskAmount > 0) {
            appendLine("Sizing: Qty ${signal.recommendedQty} | Max Risk $currency${"%.0f".format(signal.estimatedRiskAmount)} (${"%.2f".format(signal.riskPctOfCapital)}% cap)")
        }
        if (signal.auditSummary.isNotBlank()) {
            appendLine()
            appendLine("Summary: ${signal.auditSummary}")
        }
        if (signal.marketAlignment.isNotBlank()) {
            appendLine("Alignment: ${signal.marketAlignment}")
        }
        if (signal.redFlags.isNotBlank()) {
            appendLine("Red Flags: ${signal.redFlags}")
        }
        if (signal.rawMessage.isNotBlank()) {
            appendLine()
            appendLine("Raw Message:")
            appendLine(signal.rawMessage.trim())
        }
    }.trim()

    /** Extracts a human-friendly fallback signal list from multi-line text/CSV when AI is unavailable. */
    fun fallbackExtractSignals(rawText: String): List<ExtractedTradeSignal> {
        if (SignalParser.isFundamentalOrResearchPost(rawText)) return emptyList()
        val blocks = rawText.split(Regex("""\n\s*\n+"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val candidates = if (blocks.size > 1) blocks else rawText.lines().map { it.trim() }.filter { it.isNotBlank() }
        val fromChunks = candidates.mapNotNull { chunk ->
            if (!SignalParser.looksLikeTradingSignal(chunk)) return@mapNotNull null
            val p = SignalParser.parse(chunk)
            if (p.symbol == "UNKNOWN" && p.direction == SignalDirection.UNKNOWN) return@mapNotNull null
            if (p.symbol == "UNKNOWN" && p.entryPrice <= 0.0 && p.stopLoss <= 0.0) return@mapNotNull null
            ExtractedTradeSignal(
                symbol = p.symbol,
                direction = p.direction.name,
                entryPrice = p.entryPrice,
                stopLoss = p.stopLoss,
                target1 = p.target1,
                target2 = p.target2,
                timeframe = p.timeframe,
                rationale = ""
            )
        }
        if (fromChunks.isNotEmpty()) return fromChunks.take(8)
        if (!SignalParser.looksLikeTradingSignal(rawText)) return emptyList()
        val single = SignalParser.parse(rawText)
        if (single.symbol == "UNKNOWN" && single.direction == SignalDirection.UNKNOWN) return emptyList()
        return listOf(
            ExtractedTradeSignal(
                symbol = single.symbol,
                direction = single.direction.name,
                entryPrice = single.entryPrice,
                stopLoss = single.stopLoss,
                target1 = single.target1,
                target2 = single.target2,
                timeframe = single.timeframe,
                rationale = ""
            )
        )
    }

    /** Runs the full 4-Agent pipeline on a text message and/or attachment and saves resulting signals. */
    suspend fun analyzeAndPersist(
        context: Context,
        rawText: String,
        sourceChat: String,
        telegramUpdateId: Long,
        attachment: AttachmentPayload?,
        prefs: AppPreferences,
        defaultMarket: MarketUniverse,
        aiRepo: AiRepository,
        useAi: Boolean,
        stocksOverride: List<com.example.data.model.StockItem>? = null
    ): Pair<Int, String?> = withContext(Dispatchers.IO) {
        val db = AppDatabase.getInstance(context)
        val signalDao = db.signalDao()

        val textBody = if (attachment != null && isTextLikeAttachment(attachment.fileName, attachment.mimeType)) {
            attachment.bytes.toString(Charset.forName("UTF-8")).take(16_000)
        } else null

        val combinedRaw = buildString {
            if (attachment != null) appendLine("[FILE: ${attachment.fileName}]")
            if (rawText.isNotBlank()) appendLine(rawText.trim())
            if (!textBody.isNullOrBlank()) appendLine(textBody.take(4000))
        }.trim()

        if (combinedRaw.isBlank() && attachment == null) return@withContext 0 to null

        // ---- AGENT 1: READER & EXTRACTOR ----
        var docSummary = ""
        var readerWarning: String? = null
        var extractionAiUsed = false
        val extractedSignals: List<ExtractedTradeSignal> = if (useAi && (attachment != null || rawText.length > 180)) {
            try {
                val (summary, list) = aiRepo.extractSignalsFromAttachment(
                    captionOrText = rawText,
                    attachmentName = attachment?.fileName,
                    mimeType = attachment?.let { inferMimeType(it.fileName, it.mimeType) },
                    fileBytes = attachment?.bytes,
                    decodedText = textBody
                )
                docSummary = summary
                extractionAiUsed = true
                list
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = formatAiFailureReason(e)
                Log.e(DESK_TAG, "Agent 1 extraction fallback ($reason)", e)
                readerWarning = "Agent 1 AI offline ($reason); ran local parser."
                val fallbackSource = listOfNotNull(rawText, textBody).joinToString("\n")
                fallbackExtractSignals(fallbackSource)
            }
        } else {
            val fallbackSource = listOfNotNull(rawText, textBody).joinToString("\n")
            fallbackExtractSignals(fallbackSource)
        }

        if (extractedSignals.isEmpty()) {
            return@withContext 0 to readerWarning
        }

        var savedCount = 0
        var lastError: String? = readerWarning

        val isResearchPost = attachment == null && SignalParser.isFundamentalOrResearchPost(combinedRaw)
        for ((idx, item) in extractedSignals.withIndex()) {
            // Build normalized signal text for Agent 3 & storage
            val parsed = ParsedSignal(
                symbol = item.symbol.uppercase().ifBlank { "UNKNOWN" },
                direction = runCatching { SignalDirection.valueOf(item.direction.uppercase()) }
                    .getOrDefault(SignalDirection.UNKNOWN),
                entryPrice = item.entryPrice,
                stopLoss = item.stopLoss,
                target1 = item.target1,
                target2 = item.target2,
                timeframe = item.timeframe.uppercase().ifBlank { "SWING" }
            )
            // Never save bogus UNKNOWN / incomplete hits from fundamental analysis posts
            if (isResearchPost && (parsed.symbol == "UNKNOWN" || parsed.entryPrice <= 0.0 || parsed.stopLoss <= 0.0)) {
                continue
            }
            if (parsed.symbol == "UNKNOWN" && parsed.direction == SignalDirection.UNKNOWN && parsed.entryPrice <= 0.0 && parsed.stopLoss <= 0.0) {
                continue
            }

            // ---- AGENT 2: ANALYST ----
            val matchedStock = stocksOverride?.firstOrNull { it.symbol.equals(parsed.symbol, ignoreCase = true) }
                ?: MarketCatalog.findStock(parsed.symbol)
            val targetMarket = matchedStock?.market ?: defaultMarket
            val relevantBreadth = if (!stocksOverride.isNullOrEmpty()) {
                MarketCatalog.computeLiveBreadth(targetMarket, stocksOverride)
            } else {
                MarketCatalog.breadthSnapshot(targetMarket)
            }
            val eventRisk = matchedStock?.let { TradeCostsAndEvents.eventRiskForStock(it) }
            val eventNote = if (eventRisk != null && eventRisk.level == EventRiskLevel.HIGH) {
                "Event Risk: ${eventRisk.title}."
            } else ""

            // ---- AGENT 3: RISK AUDITOR ----
            val auditSourceText = buildString {
                if (item.rationale.isNotBlank()) appendLine(item.rationale)
                appendLine(combinedRaw.take(2500))
            }
            val quant = SignalParser.computeQuantRisk(
                rawMessage = auditSourceText,
                parsed = parsed,
                riskProfile = prefs.riskProfile,
                breadth = relevantBreadth,
                matchedStock = matchedStock
            )

            var finalSymbol = parsed.symbol
            var finalDir = parsed.direction.name
            var finalEntry = parsed.entryPrice
            var finalSl = parsed.stopLoss
            var finalTp1 = parsed.target1
            var finalTp2 = parsed.target2
            var finalVerdict = quant.verdict
            var finalScore = quant.score
            val finalFlags = quant.redFlags.toMutableList()
            var finalSummary = quant.summary
            var finalAlignment = quant.marketAlignment
            var auditAiUsed = extractionAiUsed

            if (eventRisk != null && eventRisk.level == EventRiskLevel.HIGH) {
                finalFlags.add("Event Guard: ${eventRisk.title}")
            }

            if (useAi && extractedSignals.size <= 3) {
                try {
                    val aiAudit = aiRepo.auditTelegramSignal(
                        rawMessage = auditSourceText,
                        parsed = parsed,
                        quant = quant,
                        riskProfile = prefs.riskProfile,
                        breadth = relevantBreadth,
                        matchedStock = matchedStock
                    )
                    finalSymbol = aiAudit.symbol
                    finalDir = aiAudit.direction
                    if (aiAudit.entryPrice > 0) finalEntry = aiAudit.entryPrice
                    if (aiAudit.stopLoss > 0) finalSl = aiAudit.stopLoss
                    if (aiAudit.target1 > 0) finalTp1 = aiAudit.target1
                    if (aiAudit.target2 > 0) finalTp2 = aiAudit.target2
                    finalVerdict = aiAudit.verdict
                    finalScore = aiAudit.auditScore
                    finalFlags.clear()
                    finalFlags.addAll(aiAudit.redFlags)
                    if (eventRisk != null && eventRisk.level == EventRiskLevel.HIGH) {
                        finalFlags.add("Event Guard: ${eventRisk.title}")
                    }
                    finalSummary = aiAudit.auditSummary
                    finalAlignment = aiAudit.marketAlignment
                    auditAiUsed = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val reason = formatAiFailureReason(e)
                    Log.w(DESK_TAG, "Agent 3 AI audit fallback ($reason)", e)
                    lastError = "Gemini audit unavailable ($reason); saved local quant audit."
                }
            }

            // ---- AGENT 4: COMMANDER ----
            val readerLabel = when {
                attachment != null && extractionAiUsed -> "AI File"
                attachment != null -> "File"
                extractionAiUsed -> "AI Text"
                else -> "Text"
            }
            val trace = buildAgentTrace(
                readerNote = readerLabel,
                analystMatched = matchedStock != null,
                riskScore = finalScore,
                verdict = finalVerdict,
                aiUsed = auditAiUsed
            )
            val fullSummary = buildString {
                if (docSummary.isNotBlank() && idx == 0 && attachment != null) {
                    append(docSummary).append(" ")
                }
                append(finalSummary)
            }
            val fullAlignment = listOf(finalAlignment, eventNote, trace)
                .filter { it.isNotBlank() }
                .joinToString(" | ")

            val riskPerShare = if (finalEntry > 0 && finalSl > 0) kotlin.math.abs(finalEntry - finalSl) else 0.0
            val rewardPerShare = if (finalEntry > 0 && finalTp1 > 0) kotlin.math.abs(finalTp1 - finalEntry) else 0.0
            val finalRr = if (riskPerShare > 0.0001 && rewardPerShare > 0) rewardPerShare / riskPerShare else 0.0

            val shouldAlert = when (finalVerdict) {
                AuditVerdict.PASS -> prefs.alertOnPass
                AuditVerdict.CAUTION -> prefs.alertOnCaution
                AuditVerdict.REJECT -> prefs.alertOnReject
            }

            val generatedAt = System.currentTimeMillis()
            val dayStart = SignalDeduper.startOfLocalDay(generatedAt)
            val isDuplicateByUpdate = telegramUpdateId > 0L &&
                signalDao.countByUpdateAndSymbol(telegramUpdateId, finalSymbol, finalDir) > 0
            val sameDayExisting = if (!isDuplicateByUpdate) {
                signalDao.getSignalsSince(dayStart)
            } else {
                emptyList()
            }
            val isDuplicate = isDuplicateByUpdate || sameDayExisting.any {
                SignalDeduper.isDuplicateCandidate(
                    existing = it,
                    telegramUpdateId = telegramUpdateId,
                    symbol = finalSymbol,
                    direction = finalDir,
                    entryPrice = finalEntry,
                    stopLoss = finalSl,
                    sourceChat = if (attachment != null) "$sourceChat • ${attachment.fileName}" else sourceChat,
                    nowMillis = generatedAt
                )
            }
            if (isDuplicate) {
                Log.i(DESK_TAG, "Skipped duplicate signal for $finalSymbol ($finalDir)")
                continue
            }

            val entity = TelegramSignalEntity(
                telegramUpdateId = telegramUpdateId,
                sourceChat = if (attachment != null) "$sourceChat • ${attachment.fileName}" else sourceChat,
                rawMessage = combinedRaw.take(3500),
                receivedAtMillis = generatedAt,
                symbol = finalSymbol,
                direction = finalDir,
                entryPrice = finalEntry,
                stopLoss = finalSl,
                target1 = finalTp1,
                target2 = finalTp2,
                timeframe = parsed.timeframe,
                riskRewardRatio = finalRr,
                recommendedQty = quant.recommendedQty,
                estimatedRiskAmount = quant.estimatedRiskAmount,
                riskPctOfCapital = quant.riskPctOfCapital,
                verdict = finalVerdict.name,
                auditScore = finalScore,
                redFlags = finalFlags.distinct().joinToString(" | "),
                auditSummary = fullSummary,
                marketAlignment = fullAlignment,
                isAiAudited = auditAiUsed,
                isRead = false,
                alertSent = shouldAlert
            )

            val insertedId = signalDao.insertSignal(entity)
            LiveSignalGrader.recordTelegramSignal(
                context = context,
                symbol = finalSymbol,
                direction = finalDir,
                entryPrice = finalEntry,
                stopLoss = finalSl,
                target1 = finalTp1,
                target2 = finalTp2,
                verdict = finalVerdict.name,
                auditScore = finalScore,
                sourceChat = entity.sourceChat,
                market = targetMarket,
                reasoning = "$fullSummary | $fullAlignment",
                generatedAtMillis = generatedAt,
                telegramUpdateId = telegramUpdateId,
                telegramSignalId = insertedId
            )
            if (shouldAlert) {
                SignalAlertNotifier.sendSignalAlert(context, entity.copy(id = insertedId), prefs.riskProfile.currencySymbol)
            }
            savedCount++
        }

        return@withContext savedCount to lastError
    }

    /**
     * Fetches new Telegram updates (text, captions, PDFs, TXT/CSV files, chart screenshots)
     * and runs the 4-Agent pipeline autonomously. Safe to invoke from both foreground ViewModel
     * and background JobService.
     */
    suspend fun syncTelegramAndRunAgents(
        context: Context,
        tokenOverride: String? = null,
        chatIdFilterOverride: String? = null,
        allowAttachmentsOverride: Boolean? = null,
        wifiOnlyOverride: Boolean? = null,
        defaultMarket: MarketUniverse = MarketUniverse.NSE,
        aiRepo: AiRepository = AiRepository(),
        useAi: Boolean = true,
        stocksOverride: List<com.example.data.model.StockItem>? = null,
        skipIfBusy: Boolean = false,
        runNseGenerators: Boolean = false
    ): AgentSyncReport = withContext(Dispatchers.IO) {
        if (skipIfBusy && !syncMutex.tryLock()) {
            return@withContext AgentSyncReport(agentTrace = "Sync already active")
        }
        if (!skipIfBusy) {
            syncMutex.lock()
        }
        try {
            val prefs = PreferencesRepository(context).preferencesFlow.first()
            val token = tokenOverride?.takeIf { it.isNotBlank() } ?: prefs.telegramBotToken
            if (token.isBlank()) return@withContext AgentSyncReport(lastError = "No Telegram Bot Token configured.")

            val filterRaw = chatIdFilterOverride ?: prefs.telegramChatIdFilter
            val allowAttachments = allowAttachmentsOverride ?: prefs.analyzeAttachments
            val wifiOnly = wifiOnlyOverride ?: prefs.wifiOnlySync
            val unmetered = isUnmeteredNetwork(context)
            val canDownloadFiles = shouldDownloadAttachmentsOnNetwork(allowAttachments, wifiOnly, unmetered)
            val db = AppDatabase.getInstance(context)
            val metaDao = db.telegramMetaDao()
            val offset = metaDao.getLastOffset()

            val response = TelegramClient.getUpdates(
                token = token,
                offset = offset?.let { it + 1L },
                limit = 25,
                timeout = 0
            )
            if (!response.ok) {
                return@withContext AgentSyncReport(lastError = response.description ?: "getUpdates failed")
            }

            val updates = response.result.orEmpty()
            val allowedChats = filterRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            var maxOffset = offset ?: 0L
            var scanned = 0
            var attachmentsCount = 0
            var skippedFilesOnMobile = 0
            var created = 0
            var lastError: String? = null

            for (upd in updates) {
                if (upd.updateId > maxOffset) maxOffset = upd.updateId
                val msg = upd.effectiveMessage()
                if (msg == null) {
                    metaDao.saveMeta(TelegramMetaEntity(id = 1, lastUpdateOffset = maxOffset))
                    continue
                }
                scanned++

                val chatIdStr = msg.chat?.id?.toString().orEmpty()
                val chatTitle = msg.chat?.title ?: msg.chat?.username?.let { "@$it" }
                    ?: msg.chat?.firstName ?: "Telegram Chat"

                if (allowedChats.isNotEmpty() && allowedChats.none {
                        chatIdStr.equals(it, ignoreCase = true) ||
                            msg.chat?.username.equals(it.removePrefix("@"), ignoreCase = true)
                    }
                ) {
                    metaDao.saveMeta(TelegramMetaEntity(id = 1, lastUpdateOffset = maxOffset))
                    continue
                }

                val text = (msg.text ?: msg.caption).orEmpty().trim()
                val hasSupportedMedia = (msg.document != null && isSupportedAttachment(msg.document.fileName, msg.document.mimeType)) ||
                    msg.bestPhotoUnder() != null
                val attachment: AttachmentPayload? = if (canDownloadFiles) {
                    downloadAttachmentIfSupported(token, msg)
                } else {
                    if (allowAttachments && wifiOnly && !unmetered && hasSupportedMedia) {
                        skippedFilesOnMobile++
                    }
                    null
                }
                if (attachment != null) attachmentsCount++

                if (attachment != null || (text.isNotBlank() && SignalParser.looksLikeTradingSignal(text))) {
                    val (added, err) = analyzeAndPersist(
                        context = context,
                        rawText = text,
                        sourceChat = chatTitle,
                        telegramUpdateId = upd.updateId,
                        attachment = attachment,
                        prefs = prefs,
                        defaultMarket = defaultMarket,
                        aiRepo = aiRepo,
                        useAi = useAi,
                        stocksOverride = stocksOverride
                    )
                    created += added
                    if (!err.isNullOrBlank()) lastError = err
                }
                // Checkpoint offset after EVERY update so a mid-batch kill cannot duplicate earlier signals.
                metaDao.saveMeta(TelegramMetaEntity(id = 1, lastUpdateOffset = maxOffset))
            }

            if (runNseGenerators && (prefs.autoGenerateSignals || prefs.autoGenerateFnoSignals)) {
                val nseReport = runNseAutoGenerators(
                    context = context,
                    defaultMarket = defaultMarket,
                    prefsOverride = prefs,
                    stocksOverride = stocksOverride,
                    aiRepo = aiRepo,
                    useAiEnrichment = false,
                    highConvictionOnly = true,
                    skipIfBusy = true
                )
                created += nseReport.totalCreated
                if (!nseReport.lastNote.isNullOrBlank() && lastError.isNullOrBlank()) {
                    lastError = nseReport.lastNote
                }
            }

            if (created > 0 && prefs.signalRetentionCap > 0) {
                db.signalDao().pruneOldReadSignals(prefs.signalRetentionCap)
            }

            val traceNote = if (skippedFilesOnMobile > 0) {
                "Scanned $scanned msgs • $attachmentsCount files ($skippedFilesOnMobile skipped: Wi-Fi only) • $created signals"
            } else {
                "Scanned $scanned msgs • $attachmentsCount files • $created signals"
            }

            AgentSyncReport(
                messagesScanned = scanned,
                attachmentsAnalyzed = attachmentsCount,
                signalsCreated = created,
                lastError = lastError,
                agentTrace = traceNote
            )
        } finally {
            syncMutex.unlock()
        }
    }

    /**
     * Standalone NSE / US live market & APEX Options auto-scanner.
     * Completely independent of Telegram — never requires a bot token or Telegram connectivity.
     */
    suspend fun runNseAutoGenerators(
        context: Context,
        defaultMarket: MarketUniverse = MarketUniverse.NSE,
        prefsOverride: com.example.data.local.AppPreferences? = null,
        stocksOverride: List<com.example.data.model.StockItem>? = null,
        aiRepo: AiRepository? = null,
        useAiEnrichment: Boolean = false,
        highConvictionOnly: Boolean = true,
        skipIfBusy: Boolean = true,
        provider: MarketDataProvider = NseMcpWithYahooFallbackProvider()
    ): NseAutoScanReport = withContext(Dispatchers.IO) {
        if (skipIfBusy && !nseGenMutex.tryLock()) {
            return@withContext NseAutoScanReport(skippedBusy = true, lastNote = "NSE scan already running")
        }
        if (!skipIfBusy) {
            nseGenMutex.lock()
        }
        try {
            val prefs = prefsOverride ?: PreferencesRepository(context).preferencesFlow.first()
            if (!prefs.autoGenerateSignals && !prefs.autoGenerateFnoSignals) {
                return@withContext NseAutoScanReport()
            }

            var stocksCreated = 0
            var fnoCreated = 0
            var refreshSummary: LiveRefreshSummary? = null
            var lastNote: String? = null

            if (prefs.autoGenerateSignals) {
                val baseMarketStocks = (stocksOverride ?: MarketCatalog.allStocks).filter { it.market == defaultMarket }
                val summary = runCatching {
                    provider.refreshMarket(
                        market = defaultMarket,
                        currentStocks = baseMarketStocks,
                        fallbackIndices = MarketCatalog.breadthSnapshot(defaultMarket).indices
                    )
                }.getOrNull()
                refreshSummary = summary
                val livePool = summary?.updatedStocks ?: stocksOverride
                val (genCount, genNote) = AppSignalGenerator.generateAndPersistSignals(
                    context = context,
                    market = defaultMarket,
                    prefs = prefs,
                    maxCount = 3,
                    aiRepo = aiRepo,
                    useAiEnrichment = useAiEnrichment,
                    stocksOverride = livePool,
                    highConvictionOnly = highConvictionOnly
                )
                stocksCreated = genCount
                if (!genNote.isNullOrBlank()) lastNote = genNote
            }

            if (prefs.autoGenerateFnoSignals) {
                val (fnoCount, fnoNote) = FnoSignalGenerator.generateAndPersistFnoSignals(
                    context = context,
                    market = defaultMarket,
                    prefs = prefs,
                    maxCount = 3,
                    provider = provider,
                    highConvictionOnly = highConvictionOnly
                )
                fnoCreated = fnoCount
                if (!fnoNote.isNullOrBlank() && lastNote.isNullOrBlank()) {
                    lastNote = fnoNote
                }
            }

            if (stocksCreated + fnoCreated > 0 && prefs.signalRetentionCap > 0) {
                AppDatabase.getInstance(context).signalDao().pruneOldReadSignals(prefs.signalRetentionCap)
            }

            NseAutoScanReport(
                stocksCreated = stocksCreated,
                fnoCreated = fnoCreated,
                liveRefreshSummary = refreshSummary,
                lastNote = lastNote
            )
        } finally {
            nseGenMutex.unlock()
        }
    }

    private suspend fun downloadAttachmentIfSupported(token: String, msg: TgMessage): AttachmentPayload? {
        // 1. Document (PDF, CSV, TXT, MD, JSON, or image sent as file)
        val doc = msg.document
        if (doc != null && doc.fileId.isNotBlank() && isSupportedAttachment(doc.fileName, doc.mimeType)) {
            if (doc.fileSize <= 0L || doc.fileSize <= TelegramClient.MAX_ATTACHMENT_BYTES) {
                return runCatching {
                    val fileResp = TelegramClient.getFile(token, doc.fileId)
                    val path = fileResp.result?.filePath ?: return null
                    val bytes = TelegramClient.downloadFileBytes(token, path)
                    AttachmentPayload(
                        fileName = doc.fileName ?: "attachment",
                        mimeType = inferMimeType(doc.fileName, doc.mimeType),
                        bytes = bytes
                    )
                }.onFailure {
                    Log.w(DESK_TAG, "Document download failed: ${it.javaClass.simpleName}")
                }.getOrNull()
            }
        }

        // 2. Photo / chart screenshot
        val photo = msg.bestPhotoUnder()
        if (photo != null) {
            return runCatching {
                val fileResp = TelegramClient.getFile(token, photo.fileId)
                val path = fileResp.result?.filePath ?: return null
                val bytes = TelegramClient.downloadFileBytes(token, path)
                val ext = path.substringAfterLast('.', "jpg").lowercase()
                val mime = if (ext == "png") "image/png" else "image/jpeg"
                AttachmentPayload(
                    fileName = "chart_${msg.messageId}.$ext",
                    mimeType = mime,
                    bytes = bytes
                )
            }.onFailure {
                Log.w(DESK_TAG, "Photo download failed: ${it.javaClass.simpleName}")
            }.getOrNull()
        }

        return null
    }
}
