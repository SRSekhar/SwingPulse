package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AppPreferences
import com.example.data.local.JournalAnalyticsEngine
import com.example.data.local.ProTradeDesk
import com.example.data.local.SignalDeduper
import com.example.data.model.AuditVerdict
import com.example.data.model.MarketUniverse
import com.example.data.model.TelegramSignalEntity
import com.example.data.model.TradeJournalEntity
import com.example.data.remote.APP_SIGNAL_PREFIX
import com.example.data.remote.FNO_SIGNAL_PREFIX
import com.example.data.remote.FnoSignalGenerator
import com.example.data.remote.MultiAgentSignalDesk
import com.example.data.remote.SignalAlertNotifier
import com.example.data.remote.SignalParser
import com.example.ui.components.EmptyStateView
import com.example.ui.components.Fmt
import com.example.ui.components.GlassCard
import com.example.ui.components.MetricTile
import com.example.ui.components.VerdictBadge
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletAccent
import com.example.ui.viewmodel.TelegramStatus

@Composable
fun SignalsScreen(
    preferences: AppPreferences,
    signals: List<TelegramSignalEntity>,
    telegramStatus: TelegramStatus,
    isAuditing: Boolean,
    auditError: String?,
    onSyncNow: () -> Unit,
    onToggleAutoPoll: (Boolean) -> Unit,
    onSubmitManualSignal: (String, String) -> Unit,
    onMarkRead: (Long) -> Unit,
    onMarkAllRead: () -> Unit,
    onDeleteSignal: (Long) -> Unit,
    onLogToJournal: (TradeJournalEntity) -> Unit,
    onOpenSettings: () -> Unit,
    onDismissAuditError: () -> Unit,
    onToggleBackgroundSync: (Boolean) -> Unit = {},
    onToggleAnalyzeAttachments: (Boolean) -> Unit = {},
    onToggleWifiOnly: (Boolean) -> Unit = {},
    onToggleAutoGenerate: (Boolean) -> Unit = {},
    onGenerateSignalsNow: () -> Unit = {},
    onToggleAutoGenerateFno: (Boolean) -> Unit = {},
    onGenerateFnoSignalsNow: () -> Unit = {},
    selectedMarket: MarketUniverse = MarketUniverse.NSE,
    onAnalyzeFileUri: (Uri) -> Unit = {},
    journalTrades: List<TradeJournalEntity> = emptyList(),
    onSendToRiskCalc: (TelegramSignalEntity) -> Unit = {},
    edgeDecayAlerts: List<com.example.data.local.SignalScorecardEngine.EdgeDecayAlert> = emptyList(),
    onOpenScorecard: () -> Unit = {}
) {
    val context = LocalContext.current
    val portfolioHeat = remember(journalTrades, preferences.riskProfile) {
        ProTradeDesk.calculatePortfolioHeat(journalTrades, preferences.riskProfile)
    }
    var hasNotifPermission by remember { mutableStateOf(SignalAlertNotifier.hasNotificationPermission(context)) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasNotifPermission = SignalAlertNotifier.hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasNotifPermission = granted }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) onAnalyzeFileUri(uri)
    }

    var workspace by rememberSaveable { mutableStateOf("NSE") }
    var dateScope by rememberSaveable { mutableStateOf("TODAY") }
    var filterMode by remember { mutableStateOf("ALL") }
    var botPanelExpanded by rememberSaveable { mutableStateOf(false) }
    var deskPanelExpanded by rememberSaveable { mutableStateOf(false) }
    var showPasteSheet by remember { mutableStateOf(false) }
    var showCloudNote by remember { mutableStateOf(false) }

    val isNseGenerated: (TelegramSignalEntity) -> Boolean = {
        it.sourceChat.startsWith(APP_SIGNAL_PREFIX) || it.sourceChat.startsWith(FNO_SIGNAL_PREFIX)
    }
    val nseSignals = remember(signals) { signals.filter(isNseGenerated) }
    val telegramSignals = remember(signals) { signals.filterNot(isNseGenerated) }
    val workspaceSignals = remember(nseSignals, telegramSignals, workspace) {
        if (workspace == "NSE") nseSignals else telegramSignals
    }

    val nowMillis = remember(signals) { System.currentTimeMillis() }
    val todaySignals = remember(workspaceSignals, nowMillis) {
        workspaceSignals.filter { SignalDeduper.isSignalFromToday(it.receivedAtMillis, nowMillis) }
    }
    val pastSignals = remember(workspaceSignals, nowMillis) {
        workspaceSignals.filterNot { SignalDeduper.isSignalFromToday(it.receivedAtMillis, nowMillis) }
    }
    val scopedSignals = remember(workspaceSignals, todaySignals, pastSignals, dateScope) {
        when (dateScope) {
            "TODAY" -> todaySignals
            "PAST" -> pastSignals
            else -> workspaceSignals
        }
    }

    val filtered = remember(scopedSignals, filterMode) {
        when (filterMode) {
            "PASS" -> scopedSignals.filter { it.verdict == AuditVerdict.PASS.name }
            "CAUTION" -> scopedSignals.filter { it.verdict == AuditVerdict.CAUTION.name }
            "REJECT" -> scopedSignals.filter { it.verdict == AuditVerdict.REJECT.name }
            "UNREAD" -> scopedSignals.filter { !it.isRead }
            "OPTIONS" -> scopedSignals.filter {
                it.sourceChat.startsWith(FNO_SIGNAL_PREFIX) || it.timeframe.startsWith("F&O")
            }
            "STOCKS" -> scopedSignals.filter {
                it.sourceChat.startsWith(APP_SIGNAL_PREFIX)
            }
            else -> scopedSignals
        }
    }

    val nseUnread = remember(nseSignals) { nseSignals.count { !it.isRead } }
    val tgUnread = remember(telegramSignals) { telegramSignals.count { !it.isRead } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("signals_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (workspace == "NSE") "NSE Signals Desk" else "Telegram Auditor",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        if (workspace == "NSE") "Live NSE stocks • APEX Options Edge (OPI)"
                        else "External channels • AI audit • Risk sizing",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Row {
                    if (workspaceSignals.any { !it.isRead }) {
                        IconButton(onClick = onMarkAllRead, modifier = Modifier.testTag("mark_all_read_button")) {
                            Icon(Icons.Rounded.DoneAll, "Mark all read", tint = CyanSecondary)
                        }
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("telegram_settings_shortcut")) {
                        Icon(Icons.Rounded.Settings, "Telegram Settings", tint = TextSecondary)
                    }
                }
            }
        }

        // Dedicated 2-Way Source Separation: NSE Desk vs Telegram
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val tabs = listOf(
                        Triple("NSE", "NSE Desk (${nseSignals.size})", nseUnread),
                        Triple("TELEGRAM", "Telegram (${telegramSignals.size})", tgUnread)
                    )
                    tabs.forEach { (key, label, unreadCount) ->
                        val selected = workspace == key
                        val accent = if (key == "NSE") EmeraldBright else CyanSecondary
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (selected) accent.copy(alpha = 0.16f) else Color.Transparent,
                            border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.5f)) else null,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable {
                                    workspace = key
                                    filterMode = "ALL"
                                }
                                .testTag("signals_workspace_${key.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) accent else TextSecondary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (unreadCount > 0) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(accent)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Edge-decay warning banner (prevents decayed strategies from firing silently)
        if (edgeDecayAlerts.isNotEmpty()) {
            item {
                GlassCard(
                    borderColor = CrimsonRisk.copy(alpha = 0.6f),
                    modifier = Modifier.clickable { onOpenScorecard() }.testTag("signals_edge_decay_banner")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = CrimsonRisk)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Edge Decay Detected (${edgeDecayAlerts.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = CrimsonRisk,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                edgeDecayAlerts.first().let { "${it.strategy}: ${it.message}" },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary
                            )
                        }
                        Text("View", style = MaterialTheme.typography.labelSmall, color = CyanSecondary)
                    }
                }
            }
        }

        // Notification permission prompt banner (Android 13+)
        if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            item {
                GlassCard(borderColor = AmberCaution.copy(alpha = 0.5f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, null, tint = AmberCaution)
                            Text(
                                "Enable notifications to receive audited signal alerts immediately.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                        TextButton(
                            onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            modifier = Modifier.testTag("enable_notifications_button")
                        ) {
                            Text("Allow", color = AmberCaution)
                        }
                    }
                }
            }
        }

        // Compact Telegram Connection Status Card (shown only in Telegram workspace)
        if (workspace == "TELEGRAM") item {
            val statusColor = when (telegramStatus) {
                is TelegramStatus.Connected -> EmeraldPrimary
                is TelegramStatus.Connecting -> CyanSecondary
                is TelegramStatus.Error -> CrimsonRisk
                TelegramStatus.Disconnected -> TextMuted
            }
            val botChevronRotation by animateFloatAsState(
                targetValue = if (botPanelExpanded) 180f else 0f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "bot_panel_chevron"
            )
            GlassCard(borderColor = statusColor.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { botPanelExpanded = !botPanelExpanded }
                        .padding(vertical = 2.dp)
                        .testTag("bot_panel_header"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(statusColor))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = when (telegramStatus) {
                                        is TelegramStatus.Connected -> telegramStatus.botUsername
                                        is TelegramStatus.Connecting -> "Verifying bot..."
                                        is TelegramStatus.Error -> "Telegram Error"
                                        TelegramStatus.Disconnected -> "Bot Not Configured"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (preferences.hasTelegramToken && preferences.telegramAutoPoll) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = EmeraldDim.copy(alpha = 0.6f)
                                    ) {
                                        Text(
                                            "POLL ${preferences.telegramPollIntervalSec}s",
                                            style = MonoNumberStyle.copy(fontSize = 9.sp),
                                            color = EmeraldBright,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = when (telegramStatus) {
                                    is TelegramStatus.Connected -> telegramStatus.lastSyncLabel
                                    is TelegramStatus.Error -> telegramStatus.message
                                    is TelegramStatus.Connecting -> "Calling getMe..."
                                    TelegramStatus.Disconnected -> "Add Bot Token in Setup or paste a signal."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                maxLines = if (botPanelExpanded) 4 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (preferences.hasTelegramToken) {
                            IconButton(onClick = onSyncNow, modifier = Modifier.testTag("telegram_sync_button")) {
                                Icon(Icons.Rounded.Refresh, "Sync Telegram messages", tint = EmeraldBright)
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = if (botPanelExpanded) "Collapse bot panel" else "Expand bot panel",
                            tint = TextMuted,
                            modifier = Modifier.size(20.dp).rotate(botChevronRotation)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { showPasteSheet = true },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("paste_signal_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = Color(0xFF0A101D))
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Paste & Audit", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.height(48.dp).testTag("configure_bot_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BorderHairline)
                    ) {
                        Icon(Icons.Rounded.Send, null, tint = CyanSecondary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Bot Setup", color = CyanSecondary, maxLines = 1)
                    }
                }

                AnimatedVisibility(
                    visible = botPanelExpanded,
                    enter = expandVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut()
                ) {
                    if (preferences.hasTelegramToken) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .testTag("bot_panel_details"),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Auto-poll every ${preferences.telegramPollIntervalSec}s while active",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            Switch(
                                checked = preferences.telegramAutoPoll,
                                onCheckedChange = onToggleAutoPoll,
                                colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
                            )
                        }
                    } else {
                        Text(
                            text = "Tap Bot Setup to link a Telegram bot token for live channel polling, or use Paste & Audit anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(top = 8.dp).testTag("bot_panel_details")
                        )
                    }
                }
            }
        }

        // Compact Autonomous 4-Agent Desk Card (shown only in NSE Desk workspace)
        if (workspace == "NSE") item {
            val enabledSummary = remember(preferences) {
                buildList {
                    if (preferences.autonomousBackgroundSync) add("BG")
                    if (preferences.analyzeAttachments) add("Files")
                    if (preferences.wifiOnlySync) add("Wi-Fi")
                    if (preferences.autoGenerateSignals) add("Stocks")
                    if (preferences.autoGenerateFnoSignals) add("F&O")
                }.joinToString(" • ").ifEmpty { "Paused • tap to configure" }
            }
            val deskChevronRotation by animateFloatAsState(
                targetValue = if (deskPanelExpanded) 180f else 0f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "desk_panel_chevron"
            )
            GlassCard(borderColor = VioletAccent.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { deskPanelExpanded = !deskPanelExpanded }
                        .padding(vertical = 2.dp)
                        .testTag("agent_desk_header"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                    ) {
                        Icon(Icons.Rounded.SmartToy, null, tint = VioletAccent, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("4-Agent Desk", style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1)
                                val nseAutoOn = preferences.autoGenerateSignals || preferences.autoGenerateFnoSignals
                                val badgeActive = nseAutoOn || preferences.autonomousBackgroundSync
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (badgeActive) EmeraldDim.copy(alpha = 0.6f) else SurfaceElevated,
                                    border = BorderStroke(
                                        1.dp,
                                        if (badgeActive) EmeraldPrimary.copy(alpha = 0.4f) else BorderHairline
                                    )
                                ) {
                                    Text(
                                        when {
                                            nseAutoOn -> "AUTO 1m"
                                            preferences.autonomousBackgroundSync -> "BG ON"
                                            else -> "MANUAL"
                                        },
                                        style = MonoNumberStyle.copy(fontSize = 9.sp),
                                        color = if (badgeActive) EmeraldBright else TextMuted,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (deskPanelExpanded) preferences.lastAutonomousSyncLabel else enabledSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            if (deskPanelExpanded) "Hide" else "Toggles",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanSecondary
                        )
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = if (deskPanelExpanded) "Collapse 4-Agent Desk" else "Expand 4-Agent Desk",
                            tint = TextMuted,
                            modifier = Modifier.size(20.dp).rotate(deskChevronRotation)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = onGenerateSignalsNow,
                        enabled = !isAuditing,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("generate_signals_button"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = Color(0xFF0A101D))
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stocks", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    Button(
                        onClick = onGenerateFnoSignalsNow,
                        enabled = !isAuditing,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("generate_fno_signals_button"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanSecondary, contentColor = Color(0xFF0A101D))
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("APEX F&O", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            filePickerLauncher.launch(
                                arrayOf("application/pdf", "image/*", "text/plain", "text/csv", "text/*", "application/json")
                            )
                        },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("analyze_file_button"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        border = BorderStroke(1.dp, VioletAccent.copy(alpha = 0.55f))
                    ) {
                        Icon(Icons.Rounded.UploadFile, null, tint = VioletAccent, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("File", color = VioletAccent, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }

                AnimatedVisibility(
                    visible = deskPanelExpanded,
                    enter = expandVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                    exit = shrinkVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut()
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("agent_desk_details")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf("A1 Reader", "A2 Analyst", "A3 Risk", "A4 Commander").forEach { agent ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = SurfaceElevated,
                                        border = BorderStroke(1.dp, VioletAccent.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = agent,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CyanSecondary,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(7.dp),
                                color = EmeraldDim.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    "₹0 Free",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldBright,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("24x7 Background Sync (~15 min)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                Text("Runs after app close & reboot (no PC needed)", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            Switch(
                                checked = preferences.autonomousBackgroundSync,
                                onCheckedChange = onToggleBackgroundSync,
                                colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary),
                                modifier = Modifier.testTag("toggle_bg_sync")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto-Read Files & Chart Images", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                Text("PDF, CSV, TXT, PNG/JPG via multimodal Gemini", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            Switch(
                                checked = preferences.analyzeAttachments,
                                onCheckedChange = onToggleAnalyzeAttachments,
                                colors = SwitchDefaults.colors(checkedTrackColor = VioletAccent),
                                modifier = Modifier.testTag("toggle_attachments")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (preferences.wifiOnlySync) "Wi-Fi Only (BG & Files)" else "Wi-Fi + Mobile Data Allowed",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary
                                )
                                Text(
                                    if (preferences.wifiOnlySync) "Waits for Wi-Fi; skips large files on mobile data"
                                    else "Syncs background & downloads files on mobile data too",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (preferences.wifiOnlySync) CyanSecondary else AmberCaution
                                )
                            }
                            Switch(
                                checked = preferences.wifiOnlySync,
                                onCheckedChange = onToggleWifiOnly,
                                colors = SwitchDefaults.colors(checkedTrackColor = CyanSecondary),
                                modifier = Modifier.testTag("toggle_wifi_only")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto-Generate Complete Setups", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                Text("1m live scan (15m BG) • High-conviction PASS only", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                            Switch(
                                checked = preferences.autoGenerateSignals,
                                onCheckedChange = onToggleAutoGenerate,
                                colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary),
                                modifier = Modifier.testTag("toggle_auto_generate")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Auto-Generate F&O Plans", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                Text(
                                    "${FnoSignalGenerator.sessionStatusLabel(selectedMarket)} • APEX PASS only",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (FnoSignalGenerator.isMarketSessionOpen(selectedMarket)) EmeraldBright else AmberCaution
                                )
                            }
                            Switch(
                                checked = preferences.autoGenerateFnoSignals,
                                onCheckedChange = onToggleAutoGenerateFno,
                                colors = SwitchDefaults.colors(checkedTrackColor = CyanSecondary),
                                modifier = Modifier.testTag("toggle_auto_generate_fno")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = { showCloudNote = !showCloudNote },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(if (showCloudNote) "Hide Relay Guide" else "Phone Off? Setup Guide", color = CyanSecondary, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        AnimatedVisibility(visible = showCloudNote) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SurfaceElevated,
                                border = BorderStroke(1.dp, BorderHairline),
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            ) {
                                Text(
                                    "On-device sync runs 24x7 whenever your phone has internet (no PC required). For continuous forwarding when your phone is completely off or from channels you don't own, use a free-tier cloud relay (e.g., Oracle Always Free VM or Render/Koyeb worker running a Telethon forwarder to this bot).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Auditing progress indicator / warning
        if (isAuditing) {
            item {
                GlassCard(borderColor = VioletAccent.copy(alpha = 0.5f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = VioletAccent)
                        Text("Parsing levels, running risk checks & auditing with Gemini...", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                }
            }
        }
        if (!auditError.isNullOrBlank()) {
            item {
                GlassCard(borderColor = AmberCaution.copy(alpha = 0.5f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(auditError, style = MaterialTheme.typography.bodySmall, color = AmberCaution, modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismissAuditError) { Text("OK", color = TextSecondary) }
                    }
                }
            }
        }

        // Date Scope + Workspace-Specific Filter Chips (defaults to TODAY)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "TODAY" to "Today (${todaySignals.size})",
                        "PAST" to "Past (${pastSignals.size})",
                        "ALL" to "All (${workspaceSignals.size})"
                    ).forEach { (scope, label) ->
                        FilterChip(
                            selected = dateScope == scope,
                            onClick = { dateScope = scope },
                            label = {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (dateScope == scope) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            modifier = Modifier.testTag("signals_date_${scope.lowercase()}"),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceCard,
                                selectedContainerColor = CyanSecondary.copy(alpha = 0.22f),
                                selectedLabelColor = CyanSecondary
                            )
                        )
                    }
                }
                val modeChips = if (workspace == "NSE") {
                    listOf("ALL", "OPTIONS", "STOCKS", "PASS", "CAUTION", "UNREAD")
                } else {
                    listOf("ALL", "PASS", "CAUTION", "REJECT", "UNREAD")
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    modeChips.forEach { mode ->
                        FilterChip(
                            selected = filterMode == mode,
                            onClick = { filterMode = mode },
                            label = { Text(mode, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceCard,
                                selectedContainerColor = EmeraldDim,
                                selectedLabelColor = EmeraldBright
                            )
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                if (dateScope == "TODAY" && pastSignals.isNotEmpty() && filterMode == "ALL") {
                    GlassCard(borderColor = BorderHairline) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Send, contentDescription = null, tint = TextMuted, modifier = Modifier.size(28.dp))
                            Text(
                                if (workspace == "NSE") "No NSE signals yet today" else "No Telegram signals yet today",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                "${pastSignals.size} older signal(s) are tucked away in Past to keep today's feed clean.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            OutlinedButton(
                                onClick = { dateScope = "PAST" },
                                modifier = Modifier.height(48.dp).testTag("signals_view_past_button"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.5f))
                            ) {
                                Text("View Past (${pastSignals.size})", color = CyanSecondary)
                            }
                        }
                    }
                } else {
                    EmptyStateView(
                        icon = if (workspace == "NSE") Icons.Rounded.AutoAwesome else Icons.Rounded.Send,
                        title = if (dateScope == "TODAY") {
                            if (workspace == "NSE") "No NSE setups today yet" else "No Telegram signals today yet"
                        } else {
                            "No signals match filter"
                        },
                        subtitle = if (dateScope == "TODAY") {
                            if (workspace == "NSE") "Tap Stocks or APEX F&O above to scan live NSE prices and option chains."
                            else "Connect your Telegram Bot token or tap 'Paste & Audit' to analyze an external call."
                        } else {
                            "Try switching to All dates or clearing the filter."
                        }
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { signal ->
                val projectedHeatPct = portfolioHeat.openRiskPct + signal.riskPctOfCapital
                val breachesHeat = signal.riskPctOfCapital > 0.0 &&
                    projectedHeatPct > preferences.riskProfile.maxOpenRiskPct
                SignalAuditCard(
                    signal = signal,
                    currency = preferences.riskProfile.currencySymbol,
                    heatWarning = if (breachesHeat) {
                        "Heat Guard: Open ${"%.1f".format(portfolioHeat.openRiskPct)}% + ${"%.1f".format(signal.riskPctOfCapital)}% = ${"%.1f".format(projectedHeatPct)}% (exceeds ${"%.1f".format(preferences.riskProfile.maxOpenRiskPct)}% max)"
                    } else null,
                    onMarkRead = { onMarkRead(signal.id) },
                    onDelete = { onDeleteSignal(signal.id) },
                    onSendToRiskCalc = { onSendToRiskCalc(signal) },
                    onLogToJournal = {
                        val baseNotes = "Audit ${signal.verdict} (${signal.auditScore}/100): ${signal.auditSummary}"
                        val taggedNotes = JournalAnalyticsEngine.attachSource(signal.sourceChat, baseNotes)
                        val setupLabel = when {
                            signal.sourceChat.startsWith(FNO_SIGNAL_PREFIX) -> "App F&O Signal"
                            signal.sourceChat.startsWith(APP_SIGNAL_PREFIX) -> "App Signal"
                            else -> "Telegram Signal"
                        }
                        onLogToJournal(
                            TradeJournalEntity(
                                symbol = signal.symbol,
                                direction = if (signal.direction == "SHORT") "SHORT" else "LONG",
                                entryPrice = signal.entryPrice,
                                stopLoss = signal.stopLoss,
                                exitPrice = null,
                                quantity = signal.recommendedQty.coerceAtLeast(1),
                                setupTag = setupLabel,
                                marketRegime = signal.marketAlignment.take(48),
                                notes = taggedNotes
                            )
                        )
                    }
                )
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    if (showPasteSheet) {
        PasteSignalSheet(
            onDismiss = { showPasteSheet = false },
            onSubmit = { msg, src ->
                showPasteSheet = false
                onSubmitManualSignal(msg, src)
            }
        )
    }
}

@Composable
private fun SignalAuditCard(
    signal: TelegramSignalEntity,
    currency: String,
    heatWarning: String? = null,
    onMarkRead: () -> Unit,
    onDelete: () -> Unit,
    onSendToRiskCalc: () -> Unit = {},
    onLogToJournal: () -> Unit
) {
    val context = LocalContext.current
    var expanded by rememberSaveable(signal.id) { mutableStateOf(false) }
    var expandedRaw by remember(signal.id) { mutableStateOf(false) }
    val flags = remember(signal.redFlags) {
        signal.redFlags.split("|").map { it.trim() }.filter { it.isNotEmpty() }
    }
    val borderCol = when (signal.verdict) {
        AuditVerdict.PASS.name -> EmeraldPrimary.copy(alpha = if (!signal.isRead) 0.7f else 0.35f)
        AuditVerdict.CAUTION.name -> AmberCaution.copy(alpha = if (!signal.isRead) 0.7f else 0.35f)
        else -> CrimsonRisk.copy(alpha = if (!signal.isRead) 0.7f else 0.35f)
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "signal_chevron_rotation"
    )
    val isFno = signal.sourceChat.startsWith(FNO_SIGNAL_PREFIX) || signal.timeframe.startsWith("F&O")

    GlassCard(borderColor = borderCol) {
        // Always-visible compact header & summary (tap to expand/collapse)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 2.dp)
                .testTag("signal_card_header_${signal.id}")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!signal.isRead) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(EmeraldPrimary))
                        }
                        Text(
                            text = "${signal.direction} ${signal.symbol}",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (signal.isAiAudited) {
                            Icon(Icons.Rounded.AutoAwesome, "AI Audited", tint = VioletAccent, modifier = Modifier.size(14.dp))
                        }
                    }
                    Text(
                        text = "${signal.sourceChat} • ${signal.timeframe} • ${Fmt.timestamp(signal.receivedAtMillis)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VerdictBadge(verdict = signal.verdict, score = signal.auditScore)
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse signal details" else "Expand signal details",
                        tint = TextMuted,
                        modifier = Modifier.size(20.dp).rotate(chevronRotation)
                    )
                }
            }

            if (!expanded) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = SurfaceElevated.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CompactLevelPair("E", if (signal.entryPrice > 0) compactLevelPrice(signal.entryPrice, currency) else "—", CyanSecondary)
                            CompactLevelPair("SL", if (signal.stopLoss > 0) compactLevelPrice(signal.stopLoss, currency) else "NO SL", CrimsonRisk)
                            CompactLevelPair("TP", if (signal.target1 > 0) compactLevelPrice(signal.target1, currency) else "—", EmeraldBright)
                            if (signal.riskRewardRatio > 0) {
                                CompactLevelPair(
                                    "RR",
                                    "${"%.1f".format(signal.riskRewardRatio)}",
                                    if (signal.riskRewardRatio >= 2.0) EmeraldBright else AmberCaution
                                )
                            }
                        }
                        if (heatWarning != null || flags.isNotEmpty()) {
                            Spacer(modifier = Modifier.width(6.dp))
                            val warnColor = if (heatWarning != null) CrimsonRisk else AmberCaution
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = "Has warnings", tint = warnColor, modifier = Modifier.size(13.dp))
                                if (flags.isNotEmpty()) {
                                    Text(
                                        text = "${flags.size}",
                                        style = MonoNumberStyle.copy(fontSize = 10.sp),
                                        color = warnColor
                                    )
                                }
                            }
                        }
                    }
                }
                val apexBadge = remember(signal.marketAlignment) {
                    Regex("""OPI [+-]?\d+ • EME \d+\.\d+x • [A-Z+-]+""").find(signal.marketAlignment)?.value
                }
                if (apexBadge != null) {
                    Spacer(modifier = Modifier.height(5.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = CyanSecondary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "APEX • $apexBadge",
                            style = MonoNumberStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = CyanSecondary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                if (signal.auditSummary.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = signal.auditSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Expandable full audit breakdown & actions
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth().testTag("signal_card_details_${signal.id}")) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetricTile("ENTRY", if (signal.entryPrice > 0) Fmt.price(signal.entryPrice, currency) else "—", CyanSecondary, modifier = Modifier.weight(1f))
                    MetricTile("STOP", if (signal.stopLoss > 0) Fmt.price(signal.stopLoss, currency) else "MISSING", CrimsonRisk, modifier = Modifier.weight(1f))
                    MetricTile("TP1", if (signal.target1 > 0) Fmt.price(signal.target1, currency) else "—", EmeraldBright, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetricTile(
                        "R : R",
                        if (signal.riskRewardRatio > 0) Fmt.ratio(signal.riskRewardRatio) else "—",
                        if (signal.riskRewardRatio >= 2.0) EmeraldBright else AmberCaution,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile("REC QTY", if (signal.recommendedQty > 0) "${signal.recommendedQty} ${if (isFno) "qty" else "sh"}" else "0", TextPrimary, modifier = Modifier.weight(1f))
                    MetricTile(
                        "MAX RISK",
                        Fmt.money(signal.estimatedRiskAmount, currency),
                        subtext = "${"%.2f".format(signal.riskPctOfCapital)}% cap",
                        modifier = Modifier.weight(1f)
                    )
                }

                val alignmentParts = remember(signal.marketAlignment) {
                    val idx = signal.marketAlignment.indexOf("A1 Reader(")
                    if (idx >= 0) {
                        signal.marketAlignment.substring(0, idx).trim().trimEnd('|').trim() to
                            signal.marketAlignment.substring(idx).trim()
                    } else {
                        signal.marketAlignment to ""
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(signal.auditSummary, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                if (alignmentParts.first.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(alignmentParts.first, style = MaterialTheme.typography.labelSmall, color = CyanSecondary)
                }
                if (alignmentParts.second.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = SurfaceElevated,
                        border = BorderStroke(1.dp, VioletAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            alignmentParts.second,
                            style = MonoNumberStyle.copy(fontSize = 10.sp),
                            color = VioletAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }

                if (heatWarning != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CrimsonDim.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, CrimsonRisk.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.WarningAmber, null, tint = CrimsonRisk, modifier = Modifier.size(14.dp))
                            Text(heatWarning, style = MaterialTheme.typography.labelSmall, color = CrimsonRisk)
                        }
                    }
                }

                if (flags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = CrimsonDim.copy(alpha = 0.28f),
                        border = BorderStroke(1.dp, CrimsonRisk.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            flags.forEach { flag ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.WarningAmber, null, tint = AmberCaution, modifier = Modifier.size(13.dp))
                                    Text(flag, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { expandedRaw = !expandedRaw }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Raw Telegram message", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Icon(
                        if (expandedRaw) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        if (expandedRaw) "Hide raw message" else "Show raw message",
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                AnimatedVisibility(visible = expandedRaw) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SurfaceElevated,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                Text(
                                    signal.rawMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = {
                                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cb?.setPrimaryClip(ClipData.newPlainText("SwingPulse raw signal", signal.rawMessage))
                                            Toast.makeText(context, "Copied raw message", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.testTag("signal_copy_raw_${signal.id}")
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy raw message", modifier = Modifier.size(15.dp), tint = CyanSecondary)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Copy raw", color = CyanSecondary, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                }

                Spacer(modifier = Modifier.height(8.dp))
                val sharePayload = remember(signal, currency) {
                    MultiAgentSignalDesk.formatSignalForShare(signal, currency)
                }
                val hasLevels = signal.entryPrice > 0 && signal.stopLoss > 0
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceElevated.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (hasLevels || !signal.isRead) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (hasLevels) {
                                    SignalActionCell(
                                        icon = Icons.Rounded.BookmarkAdd,
                                        label = "Journal",
                                        tint = EmeraldBright,
                                        contentDescription = "Log to journal",
                                        onClick = onLogToJournal,
                                        modifier = Modifier.weight(1f)
                                    )
                                    SignalActionDivider()
                                    SignalActionCell(
                                        icon = Icons.Rounded.Calculate,
                                        label = "Risk Calc",
                                        tint = VioletAccent,
                                        contentDescription = "Open in Risk Calculator",
                                        onClick = onSendToRiskCalc,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("signal_send_risk_calc_${signal.symbol.lowercase()}")
                                    )
                                }
                                if (!signal.isRead) {
                                    if (hasLevels) SignalActionDivider()
                                    SignalActionCell(
                                        icon = Icons.Rounded.CheckCircle,
                                        label = "Ack",
                                        tint = CyanSecondary,
                                        contentDescription = "Acknowledge signal",
                                        onClick = onMarkRead,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(BorderHairline)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SignalActionCell(
                                icon = Icons.Rounded.ContentCopy,
                                label = "Copy",
                                tint = CyanSecondary,
                                contentDescription = "Copy signal",
                                onClick = {
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cb?.setPrimaryClip(ClipData.newPlainText("SwingPulse ${signal.symbol}", sharePayload))
                                    Toast.makeText(context, "Copied ${signal.symbol} signal", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("signal_copy_${signal.symbol.lowercase()}")
                            )
                            SignalActionDivider()
                            SignalActionCell(
                                icon = Icons.Rounded.Share,
                                label = "Share",
                                tint = TextPrimary,
                                contentDescription = "Share signal",
                                onClick = {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "SwingPulse ${signal.direction} ${signal.symbol}")
                                        putExtra(Intent.EXTRA_TEXT, sharePayload)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share ${signal.symbol} signal"))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("signal_share_${signal.symbol.lowercase()}")
                            )
                            SignalActionDivider()
                            SignalActionCell(
                                icon = Icons.Rounded.DeleteOutline,
                                label = "Delete",
                                tint = TextMuted,
                                contentDescription = "Delete signal",
                                onClick = onDelete,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("signal_delete_${signal.id}")
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun compactLevelPrice(value: Double, currency: String): String =
    if (value >= 100.0 && value % 1.0 == 0.0) Fmt.money(value, currency)
    else Fmt.price(value, currency)

@Composable
private fun SignalActionCell(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SignalActionDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(22.dp)
            .background(BorderHairline)
    )
}

@Composable
private fun CompactLevelPair(label: String, value: String, valueColor: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = TextMuted, maxLines = 1)
        Text(value, style = MonoNumberStyle.copy(fontSize = 10.5.sp), color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PasteSignalSheet(
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("Manual Paste") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCard,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Audit a Telegram Signal", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            Text(
                "Paste any incoming message or pick a sample format to run full parsing, quant risk sizing, Gemini audit, and notification alert.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SignalParser.sampleSignals.forEachIndexed { idx, (msg, src) ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            text = msg
                            source = src
                        },
                        label = { Text("Sample ${idx + 1}: $src", style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(containerColor = SurfaceElevated, labelColor = CyanSecondary)
                    )
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Raw Telegram Message") },
                minLines = 4,
                maxLines = 8,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmeraldPrimary,
                    unfocusedBorderColor = BorderHairline,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.fillMaxWidth().testTag("paste_signal_input")
            )

            Button(
                onClick = { onSubmit(text, source) },
                enabled = text.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("submit_audit_signal_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = Color(0xFF0A101D))
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Parse, Audit & Risk Check", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
