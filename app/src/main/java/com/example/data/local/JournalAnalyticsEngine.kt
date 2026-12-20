package com.example.data.local

import com.example.data.model.TradeJournalEntity
import kotlin.math.abs

data class JournalAnalytics(
    val totalClosed: Int,
    val openCount: Int,
    val wins: Int,
    val losses: Int,
    val winRatePct: Double,
    val profitFactor: Double,
    val avgWinR: Double,
    val avgLossR: Double,
    val expectancyR: Double,
    val realizedPnl: Double,
    val maxDrawdownAbs: Double,
    val bestSetup: String?,
    val topLeakTag: String?,
    val equityCurve: List<Float>
)

data class SourceScorecardEntry(
    val sourceName: String,
    val closedCount: Int,
    val wins: Int,
    val winRatePct: Double,
    val avgR: Double,
    val totalPnl: Double
)

object JournalAnalyticsEngine {

    val executionTags = listOf(
        "A+ Execution",
        "FOMO",
        "Moved Stop",
        "Oversized",
        "Early Exit",
        "Chased Gap"
    )

    private val tagRegex = Regex("""\[TAG:([^\]]+)]\s*""")
    private val sourceRegex = Regex("""\[SRC:([^\]]+)]\s*""")

    fun attachTag(tag: String?, notes: String): String {
        val cleanNotes = notes.replace(tagRegex, "").trim()
        val cleanTag = tag?.trim().orEmpty()
        return if (cleanTag.isBlank()) cleanNotes else "[TAG:$cleanTag] $cleanNotes".trim()
    }

    fun attachSource(source: String?, notes: String): String {
        val cleanNotes = notes.replace(sourceRegex, "").trim()
        val cleanSrc = source?.trim()?.replace("]", "")?.take(48).orEmpty()
        return if (cleanSrc.isBlank()) cleanNotes else "[SRC:$cleanSrc] $cleanNotes".trim()
    }

    fun extractTag(notes: String): String? = tagRegex.find(notes)?.groupValues?.getOrNull(1)?.trim()

    fun extractSource(notes: String): String? = sourceRegex.find(notes)?.groupValues?.getOrNull(1)?.trim()

    fun stripTag(notes: String): String = notes.replace(tagRegex, "").replace(sourceRegex, "").trim()

    fun computeSourceScorecard(trades: List<TradeJournalEntity>): List<SourceScorecardEntry> {
        val closed = trades.filter { !it.isOpen }
        if (closed.isEmpty()) return emptyList()
        return closed
            .groupBy { t ->
                extractSource(t.notes)?.takeIf { it.isNotBlank() }
                    ?: t.setupTag.ifBlank { "Manual" }
            }
            .map { (src, list) ->
                val wins = list.count { it.pnl > 0.0 }
                SourceScorecardEntry(
                    sourceName = src,
                    closedCount = list.size,
                    wins = wins,
                    winRatePct = (wins.toDouble() / list.size.toDouble()) * 100.0,
                    avgR = list.map { it.rMultiple }.average(),
                    totalPnl = list.sumOf { it.pnl }
                )
            }
            .sortedWith(
                compareByDescending<SourceScorecardEntry> { it.totalPnl }
                    .thenByDescending { it.avgR }
            )
    }

    fun exportToCsv(trades: List<TradeJournalEntity>): String {
        fun esc(v: String): String = "\"${v.replace("\"", "\"\"")}\""
        val header = "Symbol,Direction,Entry,StopLoss,Exit,Qty,Status,Setup,Source,ExecTag,PnL,RMultiple,Regime,Notes"
        val rows = trades.map { t ->
            val src = extractSource(t.notes).orEmpty()
            val tag = extractTag(t.notes).orEmpty()
            val cleanNotes = stripTag(t.notes)
            listOf(
                esc(t.symbol),
                esc(t.direction),
                "%.2f".format(t.entryPrice),
                "%.2f".format(t.stopLoss),
                t.exitPrice?.let { "%.2f".format(it) } ?: "",
                t.quantity.toString(),
                if (t.isOpen) "OPEN" else "CLOSED",
                esc(t.setupTag),
                esc(src),
                esc(tag),
                if (t.isOpen) "" else "%.2f".format(t.pnl),
                if (t.isOpen) "" else "%.2f".format(t.rMultiple),
                esc(t.marketRegime),
                esc(cleanNotes)
            ).joinToString(",")
        }
        return (listOf(header) + rows).joinToString("\n")
    }

    fun analyze(trades: List<TradeJournalEntity>): JournalAnalytics {
        val openCount = trades.count { it.isOpen }
        val closed = trades.filter { !it.isOpen }.sortedBy { it.closedAtMillis ?: it.openedAtMillis }
        if (closed.isEmpty()) {
            return JournalAnalytics(0, openCount, 0, 0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, null, null, emptyList())
        }

        val winsList = closed.filter { it.pnl > 0.0 }
        val lossesList = closed.filter { it.pnl <= 0.0 }
        val grossWin = winsList.sumOf { it.pnl }
        val grossLoss = lossesList.sumOf { abs(it.pnl) }
        val pf = when {
            grossLoss > 0.01 -> grossWin / grossLoss
            grossWin > 0.01 -> 9.99
            else -> 0.0
        }

        val avgWinR = if (winsList.isNotEmpty()) winsList.map { it.rMultiple }.average() else 0.0
        val avgLossR = if (lossesList.isNotEmpty()) lossesList.map { abs(it.rMultiple) }.average() else 0.0
        val wr = winsList.size.toDouble() / closed.size.toDouble()
        val expectancy = (wr * avgWinR) - ((1.0 - wr) * avgLossR)

        var running = 0.0
        var peak = 0.0
        var maxDd = 0.0
        val curve = mutableListOf(0f)
        for (t in closed) {
            running += t.pnl
            if (running > peak) peak = running
            val dd = peak - running
            if (dd > maxDd) maxDd = dd
            curve += running.toFloat()
        }

        val bestSetup = closed
            .groupBy { it.setupTag.ifBlank { "Untagged" } }
            .maxByOrNull { (_, list) -> list.sumOf { it.pnl } }
            ?.takeIf { it.value.sumOf { t -> t.pnl } > 0.0 }
            ?.key

        val leakTag = closed
            .filter { it.pnl < 0.0 }
            .mapNotNull { extractTag(it.notes) }
            .filter { !it.equals("A+ Execution", ignoreCase = true) }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key

        return JournalAnalytics(
            totalClosed = closed.size,
            openCount = openCount,
            wins = winsList.size,
            losses = lossesList.size,
            winRatePct = wr * 100.0,
            profitFactor = pf,
            avgWinR = avgWinR,
            avgLossR = avgLossR,
            expectancyR = expectancy,
            realizedPnl = running,
            maxDrawdownAbs = maxDd,
            bestSetup = bestSetup,
            topLeakTag = leakTag,
            equityCurve = curve
        )
    }
}
