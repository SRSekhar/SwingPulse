package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.LockScreen
import com.example.ui.screens.PulseScreen
import com.example.ui.screens.RrgScreen
import com.example.ui.screens.ScreenerScreen
import com.example.ui.screens.SignalsScreen
import com.example.ui.screens.StockDetailSheet
import com.example.ui.screens.ToolsScreen
import com.example.ui.screens.ToolsSubTab
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.NavBarBg
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianGlowTop
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.viewmodel.MainViewModel

enum class AppTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    PULSE("Pulse", Icons.AutoMirrored.Rounded.ShowChart, Icons.AutoMirrored.Outlined.ShowChart, "nav_pulse"),
    SCAN("Scan", Icons.Rounded.FilterAlt, Icons.Outlined.FilterAlt, "nav_scan"),
    RRG("RRG", Icons.Rounded.DonutLarge, Icons.Outlined.DonutLarge, "nav_rrg"),
    SIGNALS("Signals", Icons.Rounded.NotificationsActive, Icons.Outlined.NotificationsActive, "nav_signals"),
    TOOLS("Tools", Icons.Rounded.Build, Icons.Outlined.Build, "nav_tools")
}

@Composable
fun SwingPulseApp(
    viewModel: MainViewModel,
    initialTabName: String? = null
) {
    val prefsLoaded by viewModel.prefsLoaded.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val isUnlocked by viewModel.isUnlocked.collectAsStateWithLifecycle()
    val failedAttempts by viewModel.failedPinAttempts.collectAsStateWithLifecycle()
    val lockoutSec by viewModel.lockoutRemainingSec.collectAsStateWithLifecycle()

    val market by viewModel.selectedMarket.collectAsStateWithLifecycle()
    val breadth by viewModel.breadthSnapshot.collectAsStateWithLifecycle()
    val sectors by viewModel.sectors.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val allStocks by viewModel.allStocks.collectAsStateWithLifecycle()
    val stocks by viewModel.filteredStocks.collectAsStateWithLifecycle()
    val watchlist by viewModel.watchlist.collectAsStateWithLifecycle()
    val selectedStock by viewModel.selectedStock.collectAsStateWithLifecycle()

    val marketBrief by viewModel.marketBriefState.collectAsStateWithLifecycle()
    val rotationBrief by viewModel.rotationBriefState.collectAsStateWithLifecycle()
    val stockAi by viewModel.stockAiState.collectAsStateWithLifecycle()
    val aiScreener by viewModel.aiScreenerStatus.collectAsStateWithLifecycle()

    val isRefreshingLive by viewModel.isRefreshingLive.collectAsStateWithLifecycle()
    val liveFeedError by viewModel.liveFeedError.collectAsStateWithLifecycle()
    val signals by viewModel.signals.collectAsStateWithLifecycle()
    val unreadSignals by viewModel.unreadSignalCount.collectAsStateWithLifecycle()
    val telegramStatus by viewModel.telegramStatus.collectAsStateWithLifecycle()
    val isAuditing by viewModel.isAuditingSignal.collectAsStateWithLifecycle()
    val auditError by viewModel.signalAuditError.collectAsStateWithLifecycle()

    val riskPrefill by viewModel.riskPrefill.collectAsStateWithLifecycle()
    val compareLeft by viewModel.compareLeftSymbol.collectAsStateWithLifecycle()
    val compareRight by viewModel.compareRightSymbol.collectAsStateWithLifecycle()
    val strategy by viewModel.selectedStrategy.collectAsStateWithLifecycle()
    val lookback by viewModel.lookbackYears.collectAsStateWithLifecycle()
    val backtestResult by viewModel.backtestResult.collectAsStateWithLifecycle()
    val backtestComparisons by viewModel.backtestComparisons.collectAsStateWithLifecycle()
    val isBacktestLoading by viewModel.isBacktestLoading.collectAsStateWithLifecycle()
    val fnoSnapshots by viewModel.fnoSnapshots.collectAsStateWithLifecycle()
    val isFnoLoading by viewModel.isFnoLoading.collectAsStateWithLifecycle()
    val fnoError by viewModel.fnoError.collectAsStateWithLifecycle()
    val journalTrades by viewModel.journalTrades.collectAsStateWithLifecycle()
    val trackedSignals by viewModel.trackedSignals.collectAsStateWithLifecycle()
    val scorecardSummary by viewModel.scorecardSummary.collectAsStateWithLifecycle()
    val isGradingSignals by viewModel.isGradingSignals.collectAsStateWithLifecycle()
    val userMessage by viewModel.userMessage.collectAsStateWithLifecycle()

    var currentTab by remember {
        mutableStateOf(
            if (initialTabName.equals("signals", ignoreCase = true)) AppTab.SIGNALS else AppTab.PULSE
        )
    }
    var toolsSubTab by remember { mutableStateOf(ToolsSubTab.CALC) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Lifecycle observer for auto-lock timeout
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                Lifecycle.Event.ON_START -> viewModel.onAppForegrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(userMessage) {
        userMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeUserMessage()
        }
    }

    // Loading prefs briefly
    if (!prefsLoaded) {
        Box(
            modifier = Modifier.fillMaxSize().background(ObsidianBg),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = EmeraldPrimary)
        }
        return
    }

    // Biometric & PIN Lock Gate
    if (!isUnlocked) {
        LockScreen(
            preferences = preferences,
            failedAttempts = failedAttempts,
            lockoutRemainingSec = lockoutSec,
            onSetupPin = viewModel::setupPin,
            onVerifyPin = viewModel::verifyPin,
            onBiometricSuccess = viewModel::unlockWithBiometric
        )
        return
    }

    // Back handler returns secondary tabs to Pulse
    BackHandler(enabled = currentTab != AppTab.PULSE && selectedStock == null) {
        currentTab = AppTab.PULSE
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to ObsidianGlowTop,
                        0.28f to ObsidianBg,
                        1.0f to ObsidianBg
                    )
                )
            )
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    Column {
                        HorizontalDivider(thickness = 1.dp, color = BorderHairline.copy(alpha = 0.75f))
                        NavigationBar(
                            containerColor = NavBarBg,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        TabIconWithBadge(
                                            tab = tab,
                                            selected = selected,
                                            unreadCount = unreadSignals
                                        )
                                    },
                                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = EmeraldBright,
                                        selectedTextColor = EmeraldBright,
                                        unselectedIconColor = TextMuted,
                                        unselectedTextColor = TextMuted,
                                        indicatorColor = EmeraldDim
                                    ),
                                    modifier = Modifier.testTag(tab.tag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = SurfaceCard,
                        modifier = Modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.statusBars)
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        unreadCount = unreadSignals
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = EmeraldBright,
                                    selectedTextColor = EmeraldBright,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                    indicatorColor = EmeraldDim
                                ),
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = currentTab,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(140))
                        },
                        label = "tab_transition"
                    ) { activeTab ->
                    when (activeTab) {
                        AppTab.PULSE -> PulseScreen(
                            market = market,
                            breadth = breadth,
                            sectors = sectors,
                            leaders = stocks,
                            latestSignal = signals.firstOrNull(),
                            unreadSignals = unreadSignals,
                            briefState = marketBrief,
                            isRefreshingLive = isRefreshingLive,
                            liveFeedError = liveFeedError,
                            onRefreshLive = viewModel::refreshLiveMarketData,
                            onSelectMarket = viewModel::selectMarket,
                            onGenerateBrief = viewModel::generateMarketPulseBrief,
                            onOpenStock = viewModel::openStockDetail,
                            onOpenScanTab = { currentTab = AppTab.SCAN },
                            onOpenSignalsTab = { currentTab = AppTab.SIGNALS },
                            onOpenRrgTab = { currentTab = AppTab.RRG },
                            onOpenCalcTab = {
                                toolsSubTab = ToolsSubTab.CALC
                                currentTab = AppTab.TOOLS
                            },
                            onLockNow = viewModel::lockNow
                        )

                        AppTab.SCAN -> ScreenerScreen(
                            market = market,
                            filter = filter,
                            stocks = stocks,
                            breadth = breadth,
                            watchlist = watchlist,
                            aiScreenerStatus = aiScreener,
                            isRefreshingLive = isRefreshingLive,
                            onRefreshLive = viewModel::refreshLiveMarketData,
                            savedScreens = preferences.savedScreens,
                            onSaveScreen = viewModel::saveCustomScreen,
                            onDeleteScreen = viewModel::deleteCustomScreen,
                            onSelectMarket = viewModel::selectMarket,
                            onUpdateFilter = viewModel::updateFilter,
                            onTogglePattern = viewModel::togglePatternFilter,
                            onResetFilters = viewModel::resetFilters,
                            onRunAiScreener = viewModel::runAiScreener,
                            onToggleWatchlist = viewModel::toggleWatchlist,
                            onOpenStock = viewModel::openStockDetail
                        )

                        AppTab.RRG -> RrgScreen(
                            market = market,
                            sectors = sectors,
                            rotationBriefState = rotationBrief,
                            onSelectMarket = viewModel::selectMarket,
                            onGenerateRotationBrief = viewModel::generateRotationBrief,
                            onDrillDownSector = { sectorName ->
                                viewModel.filterBySector(sectorName)
                                currentTab = AppTab.SCAN
                            }
                        )

                        AppTab.SIGNALS -> SignalsScreen(
                            preferences = preferences,
                            signals = signals,
                            telegramStatus = telegramStatus,
                            isAuditing = isAuditing,
                            auditError = auditError,
                            onSyncNow = viewModel::syncTelegramNow,
                            onToggleAutoPoll = viewModel::toggleTelegramAutoPoll,
                            onSubmitManualSignal = viewModel::submitManualSignalForAudit,
                            onMarkRead = viewModel::markSignalRead,
                            onMarkAllRead = viewModel::markAllSignalsRead,
                            onDeleteSignal = viewModel::deleteSignal,
                            onLogToJournal = viewModel::addJournalTrade,
                            onOpenSettings = {
                                toolsSubTab = ToolsSubTab.SETTINGS
                                currentTab = AppTab.TOOLS
                            },
                            onDismissAuditError = viewModel::clearSignalAuditError,
                            onToggleBackgroundSync = viewModel::toggleAutonomousBackgroundSync,
                            onToggleAnalyzeAttachments = viewModel::toggleAnalyzeAttachments,
                            onToggleWifiOnly = viewModel::toggleWifiOnlySync,
                            onToggleAutoGenerate = viewModel::toggleAutoGenerateSignals,
                            onGenerateSignalsNow = viewModel::generateAppSignalsNow,
                            onToggleAutoGenerateFno = viewModel::toggleAutoGenerateFnoSignals,
                            onGenerateFnoSignalsNow = viewModel::generateFnoSignalsNow,
                            selectedMarket = market,
                            onAnalyzeFileUri = viewModel::analyzeLocalFileUri,
                            journalTrades = journalTrades,
                            onSendToRiskCalc = { signal ->
                                viewModel.prefillRiskCalculatorFromSignal(signal)
                                toolsSubTab = ToolsSubTab.CALC
                                currentTab = AppTab.TOOLS
                            },
                            edgeDecayAlerts = scorecardSummary.edgeDecayAlerts,
                            onOpenScorecard = {
                                toolsSubTab = ToolsSubTab.SCORECARD
                                currentTab = AppTab.TOOLS
                            }
                        )

                        AppTab.TOOLS -> ToolsScreen(
                            initialSubTab = toolsSubTab,
                            onSubTabChanged = { toolsSubTab = it },
                            market = market,
                            preferences = preferences,
                            riskPrefill = riskPrefill,
                            allStocks = allStocks,
                            marketBreadth = breadth,
                            compareLeftSymbol = compareLeft,
                            compareRightSymbol = compareRight,
                            onSelectCompare = viewModel::setCompareSymbols,
                            selectedStrategy = strategy,
                            lookbackYears = lookback,
                            backtestResult = backtestResult,
                            backtestComparisons = backtestComparisons,
                            isBacktestLoading = isBacktestLoading,
                            onChangeBacktest = viewModel::setBacktestParams,
                            onRefreshBacktest = { viewModel.refreshBacktestHistory(forceRefresh = true) },
                            onEnsureBacktestLoaded = { viewModel.refreshBacktestHistory(forceRefresh = false) },
                            fnoSnapshots = fnoSnapshots,
                            isFnoLoading = isFnoLoading,
                            fnoError = fnoError,
                            onRefreshFno = { viewModel.refreshLiveOptionChains(forceRefresh = true) },
                            onEnsureFnoLoaded = { viewModel.refreshLiveOptionChains(forceRefresh = false) },
                            journalTrades = journalTrades,
                            onAddTrade = viewModel::addJournalTrade,
                            onCloseTrade = viewModel::closeJournalTrade,
                            onDeleteTrade = viewModel::deleteJournalTrade,
                            telegramStatus = telegramStatus,
                            onSaveTelegram = viewModel::saveAndVerifyTelegram,
                            onSaveAlertRules = viewModel::saveAlertRules,
                            onSaveRiskProfile = viewModel::saveRiskProfile,
                            onChangePin = viewModel::changePin,
                            onToggleBiometric = viewModel::setBiometricEnabled,
                            onSetAutoLock = viewModel::setAutoLockSeconds,
                            onLockNow = viewModel::lockNow,
                            onDeletePriceAlert = viewModel::deletePriceAlert,
                            onCheckPriceAlertsNow = viewModel::checkPriceAlertsNow,
                            onSetSignalRetentionCap = viewModel::setSignalRetentionCap,
                            onPruneReadSignalsNow = viewModel::pruneOldReadSignalsNow,
                            scorecardSummary = scorecardSummary,
                            trackedSignals = trackedSignals,
                            isGradingSignals = isGradingSignals,
                            onGradeSignalsNow = viewModel::gradeTrackedSignalsNow
                        )
                    }
                    }
                }
            }
        }
    }

    selectedStock?.let { stock ->
        StockDetailSheet(
            stock = stock,
            isWatched = stock.symbol in watchlist,
            aiState = stockAi,
            breadth = breadth,
            riskProfile = preferences.riskProfile,
            onDismiss = viewModel::closeStockDetail,
            onToggleWatch = { viewModel.toggleWatchlist(stock.symbol) },
            onAskAi = { q -> viewModel.askAiAboutStock(stock, q) },
            onSendToCalculator = {
                viewModel.prefillRiskCalculator(stock)
                viewModel.closeStockDetail()
                toolsSubTab = ToolsSubTab.CALC
                currentTab = AppTab.TOOLS
            },
            onSendToCompare = {
                viewModel.prefillCompare(stock.symbol)
                viewModel.closeStockDetail()
                toolsSubTab = ToolsSubTab.COMPARE
                currentTab = AppTab.TOOLS
            },
            onAddPriceAlert = { sym, lbl, px, cond ->
                viewModel.addPriceAlert(sym, lbl, px, cond)
            }
        )
    }
}

@Composable
private fun TabIconWithBadge(tab: AppTab, selected: Boolean, unreadCount: Int) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (tab == AppTab.SIGNALS && unreadCount > 0) {
        BadgedBox(
            badge = {
                Badge(containerColor = EmeraldPrimary, contentColor = TextPrimary) {
                    Text(if (unreadCount > 9) "9+" else "$unreadCount")
                }
            }
        ) {
            Icon(icon, contentDescription = tab.label)
        }
    } else {
        Icon(icon, contentDescription = tab.label)
    }
}
