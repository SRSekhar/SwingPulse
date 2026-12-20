package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AppPreferences
import com.example.data.model.RiskProfile
import com.example.data.model.TradeJournalEntity
import com.example.ui.components.EmptyStateView
import com.example.ui.components.Fmt
import com.example.ui.components.GlassCard
import com.example.ui.components.MetricTile
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanDim
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import androidx.compose.foundation.background
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.TelegramStatus

@Composable
fun JournalTab(
    currency: String,
    trades: List<TradeJournalEntity>,
    onAddTrade: (TradeJournalEntity) -> Unit,
    onCloseTrade: (TradeJournalEntity, Double) -> Unit,
    onDeleteTrade: (Long) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var closingTrade by remember { mutableStateOf<TradeJournalEntity?>(null) }
    val context = LocalContext.current

    val stats = remember(trades) {
        com.example.data.local.JournalAnalyticsEngine.analyze(trades)
    }
    val scorecard = remember(trades) {
        com.example.data.local.JournalAnalyticsEngine.computeSourceScorecard(trades)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Swing Trade Journal",
                subtitle = "${trades.size} logged • ${trades.count { it.isOpen }} open positions",
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (trades.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    val csv = com.example.data.local.JournalAnalyticsEngine.exportToCsv(trades)
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/csv"
                                        putExtra(Intent.EXTRA_SUBJECT, "SwingPulse Trade Journal CSV")
                                        putExtra(Intent.EXTRA_TEXT, csv)
                                    }
                                    context.startActivity(Intent.createChooser(share, "Export Journal CSV"))
                                },
                                modifier = Modifier.testTag("export_journal_csv_button")
                            ) {
                                Icon(Icons.Rounded.FileDownload, "Export Journal CSV", tint = CyanSecondary)
                            }
                        }
                        Button(
                            onClick = { showAddDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = Color(0xFF0A101D)),
                            modifier = Modifier.testTag("journal_add_trade_button")
                        ) {
                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Log")
                        }
                    }
                }
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("NET P&L", Fmt.money(stats.realizedPnl, currency),
                    if (stats.realizedPnl >= 0) EmeraldBright else CrimsonRisk, modifier = Modifier.weight(1f))
                MetricTile("WIN RATE", "${"%.0f".format(stats.winRatePct)}%", CyanSecondary, "${stats.wins}/${stats.totalClosed} closed", Modifier.weight(1f))
                MetricTile("EXPECTANCY", "${if (stats.expectancyR >= 0) "+" else ""}${"%.2f".format(stats.expectancyR)}R",
                    if (stats.expectancyR >= 0) EmeraldBright else CrimsonRisk, modifier = Modifier.weight(1f))
            }
        }
        if (stats.totalClosed > 0) {
            item {
                GlassCard(borderColor = CyanSecondary.copy(alpha = 0.35f)) {
                    Text("Realized Edge Analytics", style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("PROFIT FACTOR", "%.2f".format(stats.profitFactor),
                            if (stats.profitFactor >= 1.5) EmeraldBright else AmberCaution, modifier = Modifier.weight(1f))
                        MetricTile("AVG WIN / LOSS", "+${"%.1f".format(stats.avgWinR)} / -${"%.1f".format(stats.avgLossR)}R",
                            TextPrimary, modifier = Modifier.weight(1f))
                        MetricTile("MAX DD", Fmt.money(stats.maxDrawdownAbs, currency), CrimsonRisk, modifier = Modifier.weight(1f))
                    }
                    if (stats.equityCurve.size >= 2) {
                        Spacer(modifier = Modifier.height(8.dp))
                        androidx.compose.foundation.Canvas(
                            modifier = Modifier.fillMaxWidth().height(54.dp)
                                .background(SurfaceElevated, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            val minY = stats.equityCurve.minOrNull() ?: 0f
                            val maxY = stats.equityCurve.maxOrNull() ?: 1f
                            val span = (maxY - minY).coerceAtLeast(1f)
                            val path = androidx.compose.ui.graphics.Path()
                            stats.equityCurve.forEachIndexed { idx, v ->
                                val x = (idx.toFloat() / (stats.equityCurve.lastIndex.coerceAtLeast(1))) * size.width
                                val y = size.height - ((v - minY) / span) * size.height
                                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                            }
                            drawPath(
                                path = path,
                                color = if (stats.realizedPnl >= 0) EmeraldBright else CrimsonRisk,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "Best Setup: ${stats.bestSetup ?: "—"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldBright
                        )
                        Text(
                            "Top Leak: ${stats.topLeakTag ?: "None"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (stats.topLeakTag != null) AmberCaution else TextMuted
                        )
                    }
                }
            }
        }

        if (scorecard.isNotEmpty()) {
            item {
                GlassCard(borderColor = EmeraldPrimary.copy(alpha = 0.35f)) {
                    Text(
                        "Channel / Source Scorecard",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Objective win rate & R-multiple by Telegram channel, App Gen, or setup",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    scorecard.take(6).forEach { entry ->
                        val wrColor = when {
                            entry.winRatePct >= 55.0 -> EmeraldBright
                            entry.winRatePct >= 40.0 -> AmberCaution
                            else -> CrimsonRisk
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.sourceName, style = MaterialTheme.typography.bodySmall, color = TextPrimary, fontWeight = FontWeight.Medium)
                                Text(
                                    "${entry.wins}/${entry.closedCount} wins • Avg ${if (entry.avgR >= 0) "+" else ""}${"%.2f".format(entry.avgR)}R",
                                    style = MonoNumberStyle.copy(fontSize = 11.sp),
                                    color = TextMuted
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "${"%.0f".format(entry.winRatePct)}%",
                                    style = MonoNumberStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                    color = wrColor
                                )
                                Text(
                                    Fmt.money(entry.totalPnl, currency),
                                    style = MonoNumberStyle.copy(fontSize = 11.sp),
                                    color = if (entry.totalPnl >= 0) EmeraldBright else CrimsonRisk
                                )
                            }
                        }
                    }
                }
            }
        }

        if (trades.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Rounded.Book,
                    title = "Journal is empty",
                    subtitle = "Log a trade directly or click 'Journal' on any audited Telegram signal."
                )
            }
        } else {
            items(trades, key = { it.id }) { trade ->
                GlassCard(
                    borderColor = when {
                        trade.isOpen -> CyanSecondary.copy(alpha = 0.4f)
                        trade.pnl >= 0 -> EmeraldPrimary.copy(alpha = 0.4f)
                        else -> CrimsonRisk.copy(alpha = 0.4f)
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "${trade.direction} ${trade.symbol} (${trade.quantity} sh)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text("${trade.setupTag} • ${Fmt.timestamp(trade.openedAtMillis)}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                        if (trade.isOpen) {
                            OutlinedButton(
                                onClick = { closingTrade = trade },
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.5f))
                            ) {
                                Text("Close", color = CyanSecondary, style = MaterialTheme.typography.labelSmall)
                            }
                        } else {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    Fmt.money(trade.pnl, currency),
                                    style = MonoNumberStyle.copy(fontSize = 14.sp),
                                    color = if (trade.pnl >= 0) EmeraldBright else CrimsonRisk
                                )
                                Text(
                                    "${if (trade.rMultiple >= 0) "+" else ""}${"%.2f".format(trade.rMultiple)}R",
                                    style = MonoNumberStyle.copy(fontSize = 11.sp),
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            "Entry ${Fmt.price(trade.entryPrice, currency)} • SL ${Fmt.price(trade.stopLoss, currency)}" +
                                (trade.exitPrice?.let { " • Exit ${Fmt.price(it, currency)}" } ?: ""),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onDeleteTrade(trade.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, "Delete trade", tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                    val execTag = remember(trade.notes) { com.example.data.local.JournalAnalyticsEngine.extractTag(trade.notes) }
                    val cleanNotes = remember(trade.notes) { com.example.data.local.JournalAnalyticsEngine.stripTag(trade.notes) }
                    if (!execTag.isNullOrBlank()) {
                        Text(
                            text = execTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (execTag.equals("A+ Execution", true)) EmeraldBright else AmberCaution,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (cleanNotes.isNotBlank()) {
                        Text(cleanNotes, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    if (showAddDialog) {
        AddTradeDialog(
            currency = currency,
            onDismiss = { showAddDialog = false },
            onSave = {
                onAddTrade(it)
                showAddDialog = false
            }
        )
    }

    closingTrade?.let { tr ->
        CloseTradeDialog(
            trade = tr,
            onDismiss = { closingTrade = null },
            onConfirm = { exitPx ->
                onCloseTrade(tr, exitPx)
                closingTrade = null
            }
        )
    }
}

@Composable
private fun AddTradeDialog(
    currency: String,
    onDismiss: () -> Unit,
    onSave: (TradeJournalEntity) -> Unit
) {
    var symbol by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf("LONG") }
    var entry by remember { mutableStateOf("") }
    var stop by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("10") }
    var setup by remember { mutableStateOf("VCP Breakout") }
    var execTag by remember { mutableStateOf("A+ Execution") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Log New Trade", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("LONG", "SHORT").forEach { d ->
                        FilterChip(
                            selected = direction == d,
                            onClick = { direction = d },
                            label = { Text(d) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = EmeraldDim, selectedLabelColor = EmeraldBright)
                        )
                    }
                }
                OutlinedTextField(symbol, { symbol = it.uppercase() }, label = { Text("Symbol") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CalcField("Entry $currency", entry, { entry = it }, Modifier.weight(1f))
                    CalcField("Stop $currency", stop, { stop = it }, Modifier.weight(1f))
                    CalcField("Qty", qty, { qty = it }, Modifier.weight(0.7f))
                }
                OutlinedTextField(setup, { setup = it }, label = { Text("Setup tag") }, singleLine = true)
                Text("Execution / Mistake Tag", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.example.data.local.JournalAnalyticsEngine.executionTags.forEach { tag ->
                        FilterChip(
                            selected = execTag == tag,
                            onClick = { execTag = tag },
                            label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = if (tag == "A+ Execution") EmeraldDim else CyanDim,
                                selectedLabelColor = if (tag == "A+ Execution") EmeraldBright else CyanSecondary
                            )
                        )
                    }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, maxLines = 2)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val e = entry.toDoubleOrNull() ?: return@TextButton
                    val s = stop.toDoubleOrNull() ?: return@TextButton
                    val q = qty.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    if (symbol.isBlank()) return@TextButton
                    val taggedNotes = com.example.data.local.JournalAnalyticsEngine.attachTag(execTag, notes)
                    onSave(TradeJournalEntity(symbol = symbol.trim(), direction = direction, entryPrice = e, stopLoss = s, exitPrice = null, quantity = q, setupTag = setup, marketRegime = "Manual Entry", notes = taggedNotes))
                }
            ) { Text("Save", color = EmeraldPrimary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } }
    )
}

@Composable
private fun CloseTradeDialog(
    trade: TradeJournalEntity,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var exitStr by remember { mutableStateOf("%.2f".format(trade.entryPrice)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = { Text("Close ${trade.symbol}", color = TextPrimary) },
        text = { CalcField("Exit Price", exitStr, { exitStr = it }, Modifier.fillMaxWidth()) },
        confirmButton = {
            TextButton(onClick = { exitStr.toDoubleOrNull()?.let(onConfirm) }) { Text("Confirm Close", color = EmeraldPrimary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } }
    )
}

@Composable
fun SettingsTab(
    preferences: AppPreferences,
    telegramStatus: TelegramStatus,
    onSaveTelegram: (String, String, Boolean, Int) -> Unit,
    onSaveAlertRules: (Boolean, Boolean, Boolean) -> Unit,
    onSaveRiskProfile: (RiskProfile) -> Unit,
    onChangePin: (String) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onSetAutoLock: (Int) -> Unit,
    onLockNow: () -> Unit,
    onDeletePriceAlert: (String) -> Unit = {},
    onCheckPriceAlertsNow: () -> Unit = {},
    onSetSignalRetentionCap: (Int) -> Unit = {},
    onPruneReadSignalsNow: () -> Unit = {}
) {
    var botToken by remember(preferences.telegramBotToken) { mutableStateOf(preferences.telegramBotToken) }
    var chatId by remember(preferences.telegramChatIdFilter) { mutableStateOf(preferences.telegramChatIdFilter) }
    var pollSec by remember(preferences.telegramPollIntervalSec) { mutableStateOf(preferences.telegramPollIntervalSec.toString()) }
    var autoPoll by remember(preferences.telegramAutoPoll) { mutableStateOf(preferences.telegramAutoPoll) }

    var capStr by remember(preferences.riskProfile.accountCapital) { mutableStateOf("%.0f".format(preferences.riskProfile.accountCapital)) }
    var riskPctStr by remember(preferences.riskProfile.maxRiskPctPerTrade) { mutableStateOf("%.2f".format(preferences.riskProfile.maxRiskPctPerTrade)) }
    var minRrStr by remember(preferences.riskProfile.minRewardRiskRatio) { mutableStateOf("%.1f".format(preferences.riskProfile.minRewardRiskRatio)) }
    var maxPosStr by remember(preferences.riskProfile.maxSinglePositionPct) { mutableStateOf("%.0f".format(preferences.riskProfile.maxSinglePositionPct)) }
    var currency by remember(preferences.riskProfile.currencySymbol) { mutableStateOf(preferences.riskProfile.currencySymbol) }

    var showChangePinDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Security & Biometric Vault
        item {
            GlassCard(borderColor = EmeraldPrimary.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Shield, null, tint = EmeraldPrimary)
                    Text("Security & Biometric Vault", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Fingerprint, null, tint = CyanSecondary)
                        Column {
                            Text("Fingerprint Unlock", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                            Text("Either fingerprint or PIN can unlock", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                    }
                    Switch(
                        checked = preferences.biometricEnabled,
                        onCheckedChange = onToggleBiometric,
                        colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text("Auto-Lock Timeout", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Immediate", 60 to "1 min", 300 to "5 min", -1 to "Never").forEach { (sec, label) ->
                        FilterChip(
                            selected = preferences.autoLockSeconds == sec,
                            onClick = { onSetAutoLock(sec) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = EmeraldDim, selectedLabelColor = EmeraldBright)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showChangePinDialog = true },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderHairline)
                    ) { Text("Change PIN", color = TextPrimary) }
                    Button(
                        onClick = onLockNow,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("settings_lock_now_button"),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonRisk.copy(alpha = 0.2f), contentColor = CrimsonRisk),
                        border = BorderStroke(1.dp, CrimsonRisk.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Lock Now")
                    }
                }
            }
        }

        // Telegram Bot API Configuration
        item {
            GlassCard(borderColor = CyanSecondary.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Send, null, tint = CyanSecondary)
                    Text("Telegram Bot Integration", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Encrypted with Android Keystore AES-GCM. Create a bot via @BotFather, add it to your signal channel/group, then paste the token below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = botToken,
                    onValueChange = { botToken = it },
                    label = { Text("Bot Token (123456:ABC...)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanSecondary, unfocusedBorderColor = BorderHairline),
                    modifier = Modifier.fillMaxWidth().testTag("telegram_token_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = chatId,
                        onValueChange = { chatId = it },
                        label = { Text("Chat ID / @channel (optional)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = CyanSecondary, unfocusedBorderColor = BorderHairline),
                        modifier = Modifier.weight(1.4f)
                    )
                    CalcField("Poll (s)", pollSec, { pollSec = it }, Modifier.weight(0.6f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-read incoming messages", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Switch(checked = autoPoll, onCheckedChange = { autoPoll = it }, colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary))
                }
                val statusHint = when (telegramStatus) {
                    is TelegramStatus.Connected -> "Status: Connected as ${telegramStatus.botUsername}"
                    is TelegramStatus.Error -> "Error: ${telegramStatus.message}"
                    TelegramStatus.Connecting -> "Status: Verifying token..."
                    TelegramStatus.Disconnected -> "Status: Not connected"
                }
                Text(
                    statusHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (telegramStatus is TelegramStatus.Connected) EmeraldBright
                    else if (telegramStatus is TelegramStatus.Error) CrimsonRisk else TextMuted
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { onSaveTelegram(botToken, chatId, autoPoll, pollSec.toIntOrNull() ?: 20) },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_verify_telegram_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanSecondary, contentColor = Color(0xFF0A101D))
                ) {
                    Text("Save & Verify Bot", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Alert Rules
        item {
            GlassCard {
                Text("Notification Alert Rules", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(6.dp))
                ToggleRow("Alert on PASS signals", preferences.alertOnPass) {
                    onSaveAlertRules(it, preferences.alertOnCaution, preferences.alertOnReject)
                }
                ToggleRow("Alert on CAUTION signals", preferences.alertOnCaution) {
                    onSaveAlertRules(preferences.alertOnPass, it, preferences.alertOnReject)
                }
                ToggleRow("Alert on REJECT / High-Risk signals", preferences.alertOnReject) {
                    onSaveAlertRules(preferences.alertOnPass, preferences.alertOnCaution, it)
                }
            }
        }

        // Price / Pivot / Stop-Loss Alerts + FYERS Readiness Status
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Price & Pivot Alerts", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "${preferences.priceAlerts.count { !it.isTriggered }} active • ${preferences.priceAlerts.count { it.isTriggered }} triggered",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    OutlinedButton(
                        onClick = onCheckPriceAlertsNow,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("check_price_alerts_button")
                    ) {
                        Text("Check Now", color = CyanSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (preferences.priceAlerts.isEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "No price alerts yet. Open any stock to set a one-tap Pivot, Stop-Loss, or Target alert.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                } else {
                    Spacer(modifier = Modifier.height(8.dp))
                    preferences.priceAlerts.forEach { rule ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${rule.symbol} • ${rule.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (rule.isTriggered) AmberCaution else TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "${rule.condition.label} ${"%.2f".format(rule.targetPrice)}" + if (rule.isTriggered) " • TRIGGERED" else " • ACTIVE",
                                    style = MonoNumberStyle.copy(fontSize = 11.sp),
                                    color = if (rule.isTriggered) AmberCaution else TextMuted
                                )
                            }
                            IconButton(onClick = { onDeletePriceAlert(rule.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, "Delete alert", tint = TextMuted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Feed Ready: Yahoo Finance (On-Demand) active • Provider slot ready for FYERS API v3.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanSecondary
                )
            }
        }

        // Signal Retention & Auto-Cleanup
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Signal Auto-Cleanup Cap", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "Prunes oldest read signals automatically (unread kept safe)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                    OutlinedButton(
                        onClick = onPruneReadSignalsNow,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier.testTag("prune_signals_now_button")
                    ) {
                        Text("Prune", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(100 to "100", 200 to "200", 500 to "500", 0 to "Unlimited").forEach { (cap, label) ->
                        FilterChip(
                            selected = preferences.signalRetentionCap == cap,
                            onClick = { onSetSignalRetentionCap(cap) },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = EmeraldDim, selectedLabelColor = EmeraldBright)
                        )
                    }
                }
            }
        }

        // Risk Profile Defaults
        item {
            GlassCard {
                Text("Risk Audit Profile", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("₹", "$").forEach { sym ->
                        FilterChip(
                            selected = currency == sym,
                            onClick = { currency = sym },
                            label = { Text(if (sym == "₹") "INR (₹)" else "USD ($)") },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = EmeraldDim, selectedLabelColor = EmeraldBright)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalcField("Capital", capStr, { capStr = it }, Modifier.weight(1f))
                    CalcField("Max Risk %", riskPctStr, { riskPctStr = it }, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalcField("Min R:R", minRrStr, { minRrStr = it }, Modifier.weight(1f))
                    CalcField("Max Pos %", maxPosStr, { maxPosStr = it }, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        onSaveRiskProfile(
                            RiskProfile(
                                accountCapital = capStr.toDoubleOrNull() ?: 500_000.0,
                                maxRiskPctPerTrade = riskPctStr.toDoubleOrNull() ?: 1.0,
                                maxOpenRiskPct = 6.0,
                                minRewardRiskRatio = minRrStr.toDoubleOrNull() ?: 2.0,
                                maxSinglePositionPct = maxPosStr.toDoubleOrNull() ?: 20.0,
                                currencySymbol = currency
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = Color(0xFF0A101D))
                ) {
                    Text("Save Risk Profile", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        item {
            Text(
                "SwingPulse is an educational research, screening, and risk-auditing tool — not investment advice. Market breadth, sector RRG, and stock scan datasets use EOD research snapshots; Telegram Bot messages, biometric auth, and Gemini AI audits run live.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showChangePinDialog) {
        var newPin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showChangePinDialog = false },
            containerColor = SurfaceCard,
            title = { Text("Update Security PIN", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) newPin = it },
                        label = { Text("New PIN (4-6 digits)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) confirmPin = it },
                        label = { Text("Confirm PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    if (err != null) Text(err.orEmpty(), color = CrimsonRisk, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newPin.length < 4) err = "Enter at least 4 digits."
                    else if (newPin != confirmPin) err = "PINs do not match."
                    else {
                        onChangePin(newPin)
                        showChangePinDialog = false
                    }
                }) { Text("Update", color = EmeraldPrimary) }
            },
            dismissButton = { TextButton(onClick = { showChangePinDialog = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Switch(checked = checked, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary))
    }
}
