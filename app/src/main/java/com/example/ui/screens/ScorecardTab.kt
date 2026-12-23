package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.OrderPlacementGate
import com.example.data.local.SignalScorecardEngine
import com.example.data.model.SignalOutcome
import com.example.data.model.SignalReasonCode
import com.example.data.model.TrackedSignalEntity
import com.example.ui.components.GlassCard
import com.example.ui.components.MetricTile
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanDim
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScorecardTab(
    scorecard: SignalScorecardEngine.ScorecardSummary,
    trackedSignals: List<TrackedSignalEntity>,
    lastGradedLabel: String,
    isGrading: Boolean,
    currencySymbol: String,
    onGradeNow: () -> Unit
) {
    var ledgerFilter by remember { mutableStateOf("ALL") }

    val filteredLedger = remember(trackedSignals, ledgerFilter) {
        when (ledgerFilter) {
            "PENDING" -> trackedSignals.filter { it.outcomeEnum == SignalOutcome.PENDING }
            "GRADED" -> trackedSignals.filter { it.isPriceGraded }
            "GAP" -> trackedSignals.filter { it.outcomeEnum == SignalOutcome.DATA_GAP }
            else -> trackedSignals
        }
    }

    val bestStrategyCard = remember(scorecard) {
        scorecard.byStrategy.firstOrNull { it.gateStatus.isUnlocked }
            ?: scorecard.byStrategy
                .filterNot { it.isStalledOnFyersOptionData }
                .maxByOrNull { it.gradedCount }
            ?: scorecard.byStrategy.firstOrNull()
            ?: scorecard.overall
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("scorecard_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + manual Grade Now button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Live Signal Scorecard",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Text(
                        lastGradedLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Button(
                    onClick = onGradeNow,
                    enabled = !isGrading,
                    modifier = Modifier.height(48.dp).testTag("scorecard_grade_now_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = Color(0xFF0A101D)
                    )
                ) {
                    if (isGrading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF0A101D)
                        )
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isGrading) "Grading" else "Grade", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Hard 6-Month Order-Placement Gate Card
        item {
            OrderGateCard(
                bestCard = bestStrategyCard,
                scorecard = scorecard
            )
        }

        // Active Edge-Decay Alerts Banner
        if (scorecard.edgeDecayAlerts.isNotEmpty()) {
            item {
                GlassCard(borderColor = CrimsonRisk.copy(alpha = 0.65f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = CrimsonRisk)
                        Text(
                            "Edge Decay Warning (${scorecard.edgeDecayAlerts.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = CrimsonRisk,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    scorecard.edgeDecayAlerts.forEach { alert ->
                        Text(
                            "• ${alert.strategy}: ${alert.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }

        // Overall Metrics (matching HistoricalBacktestEngine formulas)
        item {
            val overall = scorecard.overall
            GlassCard(borderColor = CyanSecondary.copy(alpha = 0.35f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Overall Live Track Record", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "${overall.totalGenerated} logged • ${overall.gradedCount} price-graded • ${overall.pendingCount} pending",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        label = "WIN RATE",
                        value = if (overall.gradedCount > 0) "${"%.1f".format(overall.winRatePct)}%" else "—",
                        valueColor = CyanSecondary,
                        subtext = "${overall.wins}W / ${overall.losses}L",
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "PROFIT FACTOR",
                        value = if (overall.gradedCount > 0) "${"%.2f".format(overall.profitFactor)}" else "—",
                        valueColor = EmeraldBright,
                        subtext = "Same as Backtest",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        label = "EXPECTANCY",
                        value = if (overall.gradedCount > 0) "${"%+.2f".format(overall.expectancyR)}R" else "—",
                        valueColor = if (overall.expectancyR >= 0.0) AmberCaution else CrimsonRisk,
                        subtext = "Avg R ${if (overall.gradedCount > 0) "%+.2fR".format(overall.avgRMultiple) else "—"}",
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "AVG HOLD",
                        value = if (overall.gradedCount > 0) "${"%.1f".format(overall.avgDaysHeld)}d" else "—",
                        valueColor = TextPrimary,
                        subtext = "DATA GAP: ${overall.reasonCounts[SignalReasonCode.DATA_GAP] ?: 0}",
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                ReasonBreakdownStrip(reasonCounts = overall.reasonCounts)
            }
        }

        // Daily EOD Quality Check (updates every day without waiting 6 months)
        item {
            val avgOpenR = scorecard.avgOpenUnrealizedR
            GlassCard(
                borderColor = EmeraldPrimary.copy(alpha = 0.35f),
                modifier = Modifier.testTag("daily_eod_quality_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Daily EOD Quality Check",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Updates automatically every day after close — the 6-month lock only gates live broker auto-orders.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        label = "UPDATED TODAY",
                        value = "${scorecard.updatedTodayCount}",
                        valueColor = CyanSecondary,
                        subtext = "Closed + open MTM",
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "OPEN MTM AVG R",
                        value = if (avgOpenR != null) "${"%+.2f".format(avgOpenR)}R" else "—",
                        valueColor = when {
                            avgOpenR == null -> TextMuted
                            avgOpenR >= 0.0 -> EmeraldBright
                            else -> CrimsonRisk
                        },
                        subtext = "${scorecard.openMtmCount} open w/ EOD bar",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Per-Strategy Scorecards
        if (scorecard.byStrategy.isNotEmpty()) {
            item {
                Text(
                    "By Strategy (${scorecard.byStrategy.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(scorecard.byStrategy, key = { "strat_${it.strategy}" }) { card ->
                StrategyScorecardRow(card = card)
            }
        }

        // Signal Ledger Header & Filters (never silently drops pending or gap records)
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Tracked Signal Ledger (${filteredLedger.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "ALL" to "All (${trackedSignals.size})",
                    "PENDING" to "Pending (${trackedSignals.count { it.outcomeEnum == SignalOutcome.PENDING }})",
                    "GRADED" to "Graded (${trackedSignals.count { it.isPriceGraded }})",
                    "GAP" to "Data Gap (${trackedSignals.count { it.outcomeEnum == SignalOutcome.DATA_GAP }})"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = ledgerFilter == key,
                        onClick = { ledgerFilter = key },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.testTag("scorecard_filter_${key.lowercase()}"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldDim,
                            selectedLabelColor = EmeraldBright
                        )
                    )
                }
            }
        }

        if (filteredLedger.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        if (trackedSignals.isEmpty()) {
                            "No live signals tracked yet. Generate a Stock or F&O setup or audit a Telegram signal — every signal is automatically logged here and auto-graded against live OHLCV history."
                        } else {
                            "No signals match the selected filter."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            items(filteredLedger, key = { "tracked_${it.id}_${it.signalKey}" }) { sig ->
                TrackedSignalItemCard(sig = sig, currencySymbol = currencySymbol)
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun OrderGateCard(
    bestCard: SignalScorecardEngine.StrategyScorecard,
    scorecard: SignalScorecardEngine.ScorecardSummary
) {
    val gate = bestCard.gateStatus
    val unlocked = scorecard.byStrategy.any { it.gateStatus.isUnlocked } || gate.isUnlocked
    val allStalledOnFyers = scorecard.byStrategy.isNotEmpty() &&
        scorecard.progressingStrategyCount == 0 &&
        scorecard.stalledOnFyersStrategyCount > 0
    val accent = when {
        unlocked -> EmeraldBright
        allStalledOnFyers -> CrimsonRisk
        else -> AmberCaution
    }
    GlassCard(
        borderColor = accent.copy(alpha = 0.55f),
        modifier = Modifier.testTag("order_gate_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (unlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                    contentDescription = if (unlocked) "Order placement unlocked" else "Order placement locked",
                    tint = accent
                )
                Column {
                    Text(
                        text = when {
                            unlocked -> "Order Gate Eligible"
                            allStalledOnFyers -> "6-Month Order Gate: STALLED"
                            else -> "6-Month Order Gate: LOCKED"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (allStalledOnFyers) {
                            "Blocked on live option data — connect Fyers API v3"
                        } else {
                            gate.summaryLabel
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = when {
                    unlocked -> EmeraldDim
                    allStalledOnFyers -> CrimsonDim
                    else -> AmberCaution.copy(alpha = 0.18f)
                }
            ) {
                Text(
                    text = when {
                        unlocked -> "UNLOCKED"
                        allStalledOnFyers -> "FYERS NEEDED"
                        else -> "HARD BLOCKED"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        if (scorecard.byStrategy.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(
                        1.dp,
                        (if (scorecard.progressingStrategyCount > 0) EmeraldBright else TextMuted).copy(alpha = 0.45f)
                    )
                ) {
                    Text(
                        text = "Progressing: ${scorecard.progressingStrategyCount}",
                        style = MonoNumberStyle.copy(fontSize = 11.sp),
                        color = if (scorecard.progressingStrategyCount > 0) EmeraldBright else TextMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                if (scorecard.stalledOnFyersStrategyCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CrimsonDim,
                        border = BorderStroke(1.dp, CrimsonRisk.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("order_gate_stalled_summary_chip")
                    ) {
                        Text(
                            text = "Stalled (Fyers): ${scorecard.stalledOnFyersStrategyCount}",
                            style = MonoNumberStyle.copy(fontSize = 11.sp),
                            color = CrimsonRisk,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        if (allStalledOnFyers) {
            Text(
                text = SignalScorecardEngine.FYERS_STALLED_MESSAGE,
                style = MaterialTheme.typography.bodySmall,
                color = CrimsonRisk,
                modifier = Modifier.testTag("order_gate_fyers_blocked_message")
            )
            if (scorecard.stalledOnFyersStrategyNames.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Affected: ${scorecard.stalledOnFyersStrategyNames.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        } else {
            GateProgressBar(
                label = "6-Month Window (${gate.daysElapsed}/${OrderPlacementGate.REQUIRED_TRACKING_DAYS} days)",
                fraction = gate.timeProgressFraction,
                color = CyanSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            GateProgressBar(
                label = "Best Strategy Sample (${gate.gradedSignalsCount}/${OrderPlacementGate.REQUIRED_GRADED_SIGNALS_PER_STRATEGY} graded)",
                fraction = gate.sampleProgressFraction,
                color = EmeraldBright
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = gate.blockReason
                    ?: "Both 182-day window and 30 graded live signals satisfied. Review edge decay flags before enabling broker execution.",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted
            )
            if (scorecard.stalledOnFyersStrategyCount > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Excluded from countdown (connect Fyers API v3): ${scorecard.stalledOnFyersStrategyNames.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberCaution
                )
            }
        }
    }
}

@Composable
private fun GateProgressBar(label: String, fraction: Float, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(SurfaceElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color)
            )
        }
    }
}

@Composable
private fun ReasonBreakdownStrip(reasonCounts: Map<SignalReasonCode, Int>) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val entries = listOf(
            Triple(SignalReasonCode.TARGET_HIT, "TP", EmeraldBright),
            Triple(SignalReasonCode.STOP_HIT, "SL", CrimsonRisk),
            Triple(SignalReasonCode.TRAIL_EXIT_EMA20, "EMA20", CyanSecondary),
            Triple(SignalReasonCode.TRAIL_EXIT_EMA50, "EMA50", CyanSecondary),
            Triple(SignalReasonCode.TIME_EXIT, "TIME", VioletAccent),
            Triple(SignalReasonCode.DATA_GAP, "GAP", AmberCaution),
            Triple(SignalReasonCode.PENDING, "OPEN", TextSecondary)
        )
        entries.forEach { (code, shortLabel, color) ->
            val count = reasonCounts[code] ?: 0
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, color.copy(alpha = if (count > 0) 0.55f else 0.18f))
            ) {
                Text(
                    text = "$shortLabel: $count",
                    style = MonoNumberStyle.copy(fontSize = 11.sp),
                    color = if (count > 0) color else TextMuted,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun StrategyScorecardRow(card: SignalScorecardEngine.StrategyScorecard) {
    val borderColor = when {
        card.edgeDecayAlert != null -> CrimsonRisk.copy(alpha = 0.65f)
        card.isStalledOnFyersOptionData -> AmberCaution.copy(alpha = 0.6f)
        card.gateStatus.isUnlocked -> EmeraldPrimary.copy(alpha = 0.55f)
        else -> BorderHairline
    }
    GlassCard(borderColor = borderColor) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(card.strategy, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                Text(
                    "${card.totalGenerated} logged • ${card.gradedCount} graded • ${card.pendingCount} pending",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = when {
                    card.gateStatus.isUnlocked -> EmeraldDim
                    card.isStalledOnFyersOptionData -> CrimsonDim
                    else -> SurfaceElevated
                }
            ) {
                Text(
                    text = when {
                        card.gateStatus.isUnlocked -> "ELIGIBLE"
                        card.isStalledOnFyersOptionData -> "FYERS REQUIRED"
                        else -> "${card.gradedCount}/${card.gateStatus.requiredSignals} • ${card.gateStatus.daysRemaining}d"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        card.gateStatus.isUnlocked -> EmeraldBright
                        card.isStalledOnFyersOptionData -> CrimsonRisk
                        else -> AmberCaution
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        if (card.isStalledOnFyersOptionData && card.stalledMessage != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = AmberCaution.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, AmberCaution.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AmberCaution, modifier = Modifier.size(16.dp))
                    Text(
                        text = card.stalledMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberCaution
                    )
                }
            }
        } else if (card.fyersBlockedGapCount > 0) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${card.fyersBlockedGapCount} option signal(s) ungraded (Fyers option history unavailable).",
                style = MaterialTheme.typography.labelSmall,
                color = AmberCaution
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "Live WR: ${if (card.gradedCount > 0) "${"%.1f".format(card.winRatePct)}%" else "—"}",
                style = MonoNumberStyle.copy(fontSize = 12.sp),
                color = CyanSecondary
            )
            Text(
                "PF: ${if (card.gradedCount > 0) "${"%.2f".format(card.profitFactor)}" else "—"}",
                style = MonoNumberStyle.copy(fontSize = 12.sp),
                color = EmeraldBright
            )
            Text(
                "Exp: ${if (card.gradedCount > 0) "${"%+.2f".format(card.expectancyR)}R" else "—"}",
                style = MonoNumberStyle.copy(fontSize = 12.sp),
                color = if (card.expectancyR >= 0.0) TextPrimary else CrimsonRisk
            )
        }
        if (card.historicalWinRatePct != null && card.historicalExpectancyR != null) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                "vs Backtest: WR ${"%.1f".format(card.historicalWinRatePct)}% • PF ${"%.2f".format(card.historicalProfitFactor ?: 0.0)} • Exp ${"%+.2f".format(card.historicalExpectancyR)}R",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
        if (card.edgeDecayAlert != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = CrimsonDim
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = CrimsonRisk, modifier = Modifier.size(16.dp))
                    Text(card.edgeDecayAlert.message, style = MaterialTheme.typography.labelSmall, color = CrimsonRisk)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        ReasonBreakdownStrip(reasonCounts = card.reasonCounts)
    }
}

@Composable
private fun TrackedSignalItemCard(sig: TrackedSignalEntity, currencySymbol: String) {
    var expanded by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("dd MMM yy", Locale.getDefault()) }
    val cur = if (sig.market == "US") "$" else currencySymbol

    val (badgeColor, badgeBg) = when (sig.outcomeEnum) {
        SignalOutcome.PASS -> EmeraldBright to EmeraldDim
        SignalOutcome.FAIL -> CrimsonRisk to CrimsonDim
        SignalOutcome.TRAIL_EXIT -> CyanSecondary to CyanDim
        SignalOutcome.TIME_EXIT -> VioletAccent to VioletAccent.copy(alpha = 0.16f)
        SignalOutcome.DATA_GAP -> AmberCaution to AmberCaution.copy(alpha = 0.18f)
        SignalOutcome.PENDING -> TextSecondary to SurfaceElevated
    }

    GlassCard(
        borderColor = badgeColor.copy(alpha = 0.35f),
        modifier = Modifier.clickable { expanded = !expanded }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${sig.symbol} • ${sig.direction}",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "${sig.strategy} • ${dateFmt.format(Date(sig.generatedAtMillis))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            Surface(shape = RoundedCornerShape(8.dp), color = badgeBg) {
                Text(
                    text = sig.reasonEnum.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "Collapse details" else "Expand details",
                tint = TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                "E $cur${"%.2f".format(sig.entryPrice)} | SL $cur${"%.2f".format(sig.stopLoss)} | TP $cur${"%.2f".format(sig.target1)}",
                style = MonoNumberStyle.copy(fontSize = 11.sp),
                color = TextSecondary
            )
            val r = sig.rMultiple
            if (r != null) {
                Text(
                    "${"%+.2f".format(r)}R",
                    style = MonoNumberStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    color = if (r > 0.0) EmeraldBright else CrimsonRisk
                )
            } else {
                Text(
                    sig.outcomeEnum.label,
                    style = MonoNumberStyle.copy(fontSize = 11.sp),
                    color = badgeColor
                )
            }
        }
        if (sig.gradeNote.isNotBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(sig.gradeNote, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                if (sig.exitPrice != null) {
                    Text(
                        "Exit: $cur${"%.2f".format(sig.exitPrice)} • Held: ${sig.daysHeld ?: 0} bar(s) • Source: ${sig.sourceLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Text(
                    "Entry Snapshot: ${sig.indicatorSnapshot.ifBlank { "No indicator note saved." }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }
}
