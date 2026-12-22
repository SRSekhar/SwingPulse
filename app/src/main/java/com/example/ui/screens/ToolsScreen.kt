package com.example.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AppPreferences
import com.example.data.local.MarketCatalog
import com.example.data.model.BacktestResult
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.data.model.StockItem
import com.example.data.model.TradeJournalEntity
import com.example.ui.components.ComparisonNormalizedChart
import com.example.ui.components.EquityCurveChart
import com.example.ui.components.Fmt
import com.example.ui.components.GlassCard
import com.example.ui.components.MetricTile
import com.example.ui.components.RsRatingPill
import com.example.ui.components.SectionHeader
import com.example.ui.components.StageBadge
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
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.RiskCalcPrefill
import com.example.ui.viewmodel.TelegramStatus
import kotlin.math.abs
import kotlin.math.floor

enum class ToolsSubTab(val label: String) {
    CALC("Risk Calc"),
    FNO("F&O"),
    BACKTEST("Backtest"),
    SCORECARD("Scorecard"),
    COMPARE("Compare"),
    JOURNAL("Journal"),
    SETTINGS("Settings")
}

@Composable
fun ToolsScreen(
    initialSubTab: ToolsSubTab,
    onSubTabChanged: (ToolsSubTab) -> Unit,
    market: MarketUniverse,
    preferences: AppPreferences,
    riskPrefill: RiskCalcPrefill,
    compareLeftSymbol: String,
    compareRightSymbol: String,
    onSelectCompare: (String, String) -> Unit,
    selectedStrategy: String,
    lookbackYears: Int,
    backtestResult: BacktestResult,
    onChangeBacktest: (String, Int) -> Unit,
    backtestComparisons: List<BacktestResult> = emptyList(),
    isBacktestLoading: Boolean = false,
    onRefreshBacktest: () -> Unit = {},
    onEnsureBacktestLoaded: () -> Unit = {},
    fnoSnapshots: List<com.example.data.local.FnoSnapshot> = emptyList(),
    isFnoLoading: Boolean = false,
    fnoError: String? = null,
    onRefreshFno: () -> Unit = {},
    onEnsureFnoLoaded: () -> Unit = {},
    journalTrades: List<TradeJournalEntity>,
    onAddTrade: (TradeJournalEntity) -> Unit,
    onCloseTrade: (TradeJournalEntity, Double) -> Unit,
    onDeleteTrade: (Long) -> Unit,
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
    onPruneReadSignalsNow: () -> Unit = {},
    scorecardSummary: com.example.data.local.SignalScorecardEngine.ScorecardSummary =
        com.example.data.local.SignalScorecardEngine.compute(emptyList(), 0L, emptyMap()),
    trackedSignals: List<com.example.data.model.TrackedSignalEntity> = emptyList(),
    isGradingSignals: Boolean = false,
    onGradeSignalsNow: () -> Unit = {},
    allStocks: List<StockItem> = MarketCatalog.allStocks,
    marketBreadth: com.example.data.model.MarketBreadthSnapshot? = null
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Institutional Segmented Sub-tab Pill Strip
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("Trading Lab & Vault", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SurfaceCard,
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ToolsSubTab.entries.forEach { tab ->
                        val selected = initialSubTab == tab
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) EmeraldDim else Color.Transparent)
                                .clickable { onSubTabChanged(tab) }
                                .padding(horizontal = 14.dp)
                                .testTag("tools_tab_${tab.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) EmeraldBright else TextSecondary
                            )
                        }
                    }
                }
            }
        }

        when (initialSubTab) {
            ToolsSubTab.CALC -> RiskCalculatorTab(
                market = market,
                profile = preferences.riskProfile,
                prefill = riskPrefill,
                journalTrades = journalTrades,
                allStocks = allStocks,
                marketBreadth = marketBreadth,
                onAddTrade = onAddTrade
            )
            ToolsSubTab.FNO -> FnoDeskTab(
                market = market,
                profile = preferences.riskProfile,
                snapshots = fnoSnapshots,
                isLoading = isFnoLoading,
                errorMessage = fnoError,
                onRefresh = onRefreshFno,
                onEnsureLoaded = onEnsureFnoLoaded
            )
            ToolsSubTab.BACKTEST -> BacktestTab(
                market = market,
                selectedStrategy = selectedStrategy,
                lookbackYears = lookbackYears,
                result = backtestResult,
                comparisons = backtestComparisons,
                isLoading = isBacktestLoading,
                onChangeBacktest = onChangeBacktest,
                onRefresh = onRefreshBacktest,
                onEnsureLoaded = onEnsureBacktestLoaded
            )
            ToolsSubTab.SCORECARD -> ScorecardTab(
                scorecard = scorecardSummary,
                trackedSignals = trackedSignals,
                lastGradedLabel = preferences.lastGradedSyncLabel,
                isGrading = isGradingSignals,
                currencySymbol = preferences.riskProfile.currencySymbol,
                onGradeNow = onGradeSignalsNow
            )
            ToolsSubTab.COMPARE -> ComparatorTab(market, compareLeftSymbol, compareRightSymbol, allStocks, onSelectCompare)
            ToolsSubTab.JOURNAL -> JournalTab(preferences.riskProfile.currencySymbol, journalTrades, onAddTrade, onCloseTrade, onDeleteTrade)
            ToolsSubTab.SETTINGS -> SettingsTab(
                preferences = preferences,
                telegramStatus = telegramStatus,
                onSaveTelegram = onSaveTelegram,
                onSaveAlertRules = onSaveAlertRules,
                onSaveRiskProfile = onSaveRiskProfile,
                onChangePin = onChangePin,
                onToggleBiometric = onToggleBiometric,
                onSetAutoLock = onSetAutoLock,
                onLockNow = onLockNow,
                onDeletePriceAlert = onDeletePriceAlert,
                onCheckPriceAlertsNow = onCheckPriceAlertsNow,
                onSetSignalRetentionCap = onSetSignalRetentionCap,
                onPruneReadSignalsNow = onPruneReadSignalsNow
            )
        }
    }
}

@Composable
private fun RiskCalculatorTab(
    market: MarketUniverse,
    profile: RiskProfile,
    prefill: RiskCalcPrefill,
    journalTrades: List<TradeJournalEntity>,
    allStocks: List<StockItem>,
    marketBreadth: com.example.data.model.MarketBreadthSnapshot?,
    onAddTrade: (TradeJournalEntity) -> Unit
) {
    val marketStocks = remember(market, allStocks) {
        allStocks.filter { it.market == market }.ifEmpty { MarketCatalog.stocksFor(market) }
    }
    val initialStock = remember(prefill, marketStocks) {
        if (prefill.symbol.isNotBlank()) {
            marketStocks.firstOrNull { it.symbol.equals(prefill.symbol, ignoreCase = true) }
                ?: allStocks.firstOrNull { it.symbol.equals(prefill.symbol, ignoreCase = true) }
                ?: MarketCatalog.findStock(prefill.symbol)
                ?: marketStocks.first()
        } else {
            marketStocks.first()
        }
    }

    var selectedSymbol by remember(market, prefill.symbol) { mutableStateOf(initialStock.symbol) }
    var sourceLabel by remember(market, prefill.symbol) {
        mutableStateOf(
            when {
                prefill.symbol.isNotBlank() && prefill.entry > 0 -> "FROM SIGNAL"
                initialStock.isLiveData -> "LIVE SETUP"
                else -> "EOD SETUP"
            }
        )
    }
    var isLong by remember { mutableStateOf(true) }
    var capitalStr by remember(profile.accountCapital) { mutableStateOf("%.0f".format(profile.accountCapital)) }
    var riskPctStr by remember(profile.maxRiskPctPerTrade) { mutableStateOf("%.2f".format(profile.maxRiskPctPerTrade)) }
    var entryStr by remember {
        mutableStateOf("%.2f".format(if (prefill.entry > 0) prefill.entry else initialStock.pivotPrice))
    }
    var stopStr by remember {
        mutableStateOf("%.2f".format(if (prefill.stop > 0) prefill.stop else initialStock.stopLossSuggestion))
    }
    var targetStr by remember {
        mutableStateOf("%.2f".format(if (prefill.target > 0) prefill.target else initialStock.targetSuggestion))
    }

    LaunchedEffect(prefill) {
        if (prefill.symbol.isNotBlank() && prefill.entry > 0) {
            selectedSymbol = prefill.symbol
            entryStr = "%.2f".format(prefill.entry)
            stopStr = "%.2f".format(prefill.stop)
            targetStr = "%.2f".format(prefill.target)
            isLong = prefill.entry >= prefill.stop
            sourceLabel = "FROM SIGNAL"
        }
    }

    val activeStock = remember(selectedSymbol, marketStocks, allStocks) {
        marketStocks.firstOrNull { it.symbol.equals(selectedSymbol, ignoreCase = true) }
            ?: allStocks.firstOrNull { it.symbol.equals(selectedSymbol, ignoreCase = true) }
            ?: MarketCatalog.findStock(selectedSymbol)
    }

    // Refresh default setup levels automatically once live quotes arrive (never overwrite custom/signal inputs).
    LaunchedEffect(activeStock?.symbol, activeStock?.isLiveData, activeStock?.pivotPrice) {
        val live = activeStock ?: return@LaunchedEffect
        if (live.isLiveData && sourceLabel == "EOD SETUP" && prefill.entry <= 0.0) {
            entryStr = "%.2f".format(live.pivotPrice)
            stopStr = "%.2f".format(live.stopLossSuggestion)
            targetStr = "%.2f".format(live.targetSuggestion)
            sourceLabel = "LIVE SETUP"
        }
    }

    val capital = capitalStr.toDoubleOrNull() ?: 0.0
    val riskPct = riskPctStr.toDoubleOrNull() ?: 0.0
    val entry = entryStr.toDoubleOrNull() ?: 0.0
    val stop = stopStr.toDoubleOrNull() ?: 0.0
    val target = targetStr.toDoubleOrNull() ?: 0.0

    val invalidGeometry = when {
        entry <= 0.0 || stop <= 0.0 -> "Enter valid positive Entry and Stop-Loss prices."
        isLong && stop >= entry -> "For LONG, Stop-Loss must be BELOW Entry price."
        isLong && target > 0.0 && target <= entry -> "For LONG, Target Exit must be ABOVE Entry price."
        !isLong && stop <= entry -> "For SHORT, Stop-Loss must be ABOVE Entry price."
        !isLong && target > 0.0 && target >= entry -> "For SHORT, Target Exit must be BELOW Entry price."
        else -> null
    }

    val riskAmtBudget = capital * (riskPct / 100.0)
    val riskPerShare = abs(entry - stop)
    val qty = if (invalidGeometry == null && riskPerShare > 0.001) floor(riskAmtBudget / riskPerShare).toInt() else 0
    val posValue = qty * entry
    val allocPct = if (capital > 0) (posValue / capital) * 100.0 else 0.0
    val exceedsCap = allocPct > profile.maxSinglePositionPct && qty > 0
    val cappedQty = if (entry > 0 && capital > 0) {
        minOf(qty, floor((capital * (profile.maxSinglePositionPct / 100.0)) / entry).toInt())
    } else qty
    val stopDistPct = if (entry > 0) ((stop - entry) / entry) * 100.0 else 0.0
    val targetDistPct = if (entry > 0) ((target - entry) / entry) * 100.0 else 0.0
    val rewardPerShare = abs(target - entry)
    val rr = if (invalidGeometry == null && riskPerShare > 0.001) rewardPerShare / riskPerShare else 0.0
    val breakEvenWr = if (rr > 0) (1.0 / (1.0 + rr)) * 100.0 else 0.0
    val currency = activeStock?.market?.currencySymbol ?: profile.currencySymbol

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("risk_calc_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "Position Sizer & Trade Plan",
                subtitle = "Exact Entry, Stop-Loss exit, Target exit & risk sizing"
            )
        }

        // Portfolio Open Heat Meter (computed from real open journal trades)
        item {
            val heat = remember(journalTrades, profile) {
                com.example.data.local.ProTradeDesk.calculatePortfolioHeat(journalTrades, profile)
            }
            val heatColor = when (heat.status) {
                com.example.data.local.HeatStatus.SAFE -> EmeraldBright
                com.example.data.local.HeatStatus.ELEVATED -> AmberCaution
                com.example.data.local.HeatStatus.MAXED -> CrimsonRisk
            }
            GlassCard(borderColor = heatColor.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Portfolio Open Heat", style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${heat.openTradesCount} open trade${if (heat.openTradesCount == 1) "" else "s"} • Cap ${"%.1f".format(heat.maxOpenRiskPct)}% of capital",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    Text(heat.status.label, style = MaterialTheme.typography.labelSmall, color = heatColor, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(SurfaceElevated)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(heat.utilizationFraction)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(heatColor)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "Open Risk: ${"%.2f".format(heat.openRiskPct)}% (${Fmt.money(heat.openRiskAmount, currency)})",
                        style = MonoNumberStyle.copy(fontSize = 11.sp),
                        color = TextSecondary
                    )
                    Text(
                        "Left: ${"%.2f".format(heat.remainingBudgetPct)}% (${Fmt.money(heat.remainingBudgetAmount, currency)})",
                        style = MonoNumberStyle.copy(fontSize = 11.sp),
                        color = heatColor
                    )
                }
            }
        }

        // Active Stock Context Card + One-Tap Picker
        item {
            GlassCard(borderColor = CyanSecondary.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (sourceLabel == "CUSTOM") "Custom Trade Plan ($selectedSymbol)" else "${activeStock?.symbol ?: selectedSymbol} • ${activeStock?.name ?: "Manual Input"}",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (activeStock != null) {
                                "CMP ${Fmt.price(activeStock.price, currency)} • ${activeStock.stage.code} • RS ${activeStock.rsRating} • ${activeStock.sector}"
                            } else {
                                "Manual Entry / Stop / Target levels"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = when (sourceLabel) {
                            "LIVE SETUP" -> EmeraldDim
                            "FROM SCREENER" -> CyanSecondary.copy(alpha = 0.2f)
                            "CUSTOM" -> AmberCaution.copy(alpha = 0.2f)
                            else -> SurfaceElevated
                        }
                    ) {
                        Text(
                            text = sourceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = when (sourceLabel) {
                                "LIVE SETUP" -> EmeraldBright
                                "FROM SCREENER" -> CyanSecondary
                                "CUSTOM" -> AmberCaution
                                else -> TextSecondary
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text("Quick-Load Stock Setup:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    marketStocks.forEach { s ->
                        FilterChip(
                            selected = selectedSymbol == s.symbol && sourceLabel != "CUSTOM",
                            onClick = {
                                selectedSymbol = s.symbol
                                entryStr = "%.2f".format(s.pivotPrice)
                                stopStr = "%.2f".format(s.stopLossSuggestion)
                                targetStr = "%.2f".format(s.targetSuggestion)
                                isLong = true
                                sourceLabel = if (s.isLiveData) "LIVE SETUP" else "EOD SETUP"
                            },
                            label = { Text(s.symbol, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceElevated,
                                labelColor = TextSecondary,
                                selectedContainerColor = EmeraldDim,
                                selectedLabelColor = EmeraldBright
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Source: Loaded stock uses model Pivot (Entry), Stop-Loss Exit, and Target Exit. Editing any price switches mode to CUSTOM.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }

        // Direction Toggle + Entry / Stop-Loss Exit / Target Exit Inputs
        item {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Direction", style = MaterialTheme.typography.labelLarge, color = TextSecondary, modifier = Modifier.weight(1f))
                    FilterChip(
                        selected = isLong,
                        onClick = { isLong = true },
                        label = { Text("LONG (Buy)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldDim,
                            selectedLabelColor = EmeraldBright
                        )
                    )
                    FilterChip(
                        selected = !isLong,
                        onClick = { isLong = false },
                        label = { Text("SHORT (Sell)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CrimsonRisk.copy(alpha = 0.22f),
                            selectedLabelColor = CrimsonRisk
                        )
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalcField("Account Capital ($currency)", capitalStr, { capitalStr = it }, Modifier.weight(1.4f))
                    CalcField("Risk / Trade %", riskPctStr, { riskPctStr = it }, Modifier.weight(0.9f))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        CalcField("Entry ($currency)", entryStr, {
                            entryStr = it
                            sourceLabel = "CUSTOM"
                        }, Modifier.fillMaxWidth())
                        Text(
                            text = if (activeStock != null && activeStock.price > 0 && entry > 0) {
                                val diff = ((entry - activeStock.price) / activeStock.price) * 100.0
                                "${Fmt.pct(diff)} vs CMP"
                            } else "Trigger price",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanSecondary,
                            modifier = Modifier.padding(top = 3.dp, start = 4.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        CalcField("Stop Exit ($currency)", stopStr, {
                            stopStr = it
                            sourceLabel = "CUSTOM"
                        }, Modifier.fillMaxWidth())
                        Text(
                            text = "${Fmt.pct(stopDistPct)} from entry",
                            style = MaterialTheme.typography.labelSmall,
                            color = CrimsonRisk,
                            modifier = Modifier.padding(top = 3.dp, start = 4.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        CalcField("Target Exit ($currency)", targetStr, {
                            targetStr = it
                            sourceLabel = "CUSTOM"
                        }, Modifier.fillMaxWidth())
                        Text(
                            text = "${Fmt.pct(targetDistPct)} from entry",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldBright,
                            modifier = Modifier.padding(top = 3.dp, start = 4.dp)
                        )
                    }
                }
            }
        }

        if (invalidGeometry != null) {
            item {
                GlassCard(borderColor = CrimsonRisk.copy(alpha = 0.6f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = CrimsonRisk)
                        Text(invalidGeometry, style = MaterialTheme.typography.bodySmall, color = CrimsonRisk)
                    }
                }
            }
        }

        item {
            GlassCard(borderColor = if (exceedsCap) AmberCaution.copy(alpha = 0.6f) else EmeraldPrimary.copy(alpha = 0.45f)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Recommended Position", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = if (exceedsCap) "Cap Qty: $cappedQty (${profile.maxSinglePositionPct.toInt()}%)" else "Within ${profile.maxSinglePositionPct.toInt()}% cap",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (exceedsCap) AmberCaution else EmeraldBright
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("SHARES", "$qty", EmeraldBright, if (exceedsCap) "Capped: $cappedQty" else "Sized by risk", Modifier.weight(1f))
                    MetricTile("POSITION VALUE", Fmt.money(posValue, currency), TextPrimary, "${"%.1f".format(allocPct)}% of capital", Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("MAX LOSS (AT SL)", Fmt.money(qty * riskPerShare, currency), CrimsonRisk, "Risk/sh ${Fmt.price(riskPerShare, currency)}", Modifier.weight(1f))
                    MetricTile("EST. PROFIT (AT TP)", Fmt.money(qty * rewardPerShare, currency), EmeraldBright, "R:R ${Fmt.ratio(rr)}", Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("BREAKEVEN WIN %", "${"%.1f".format(breakEvenWr)}%", CyanSecondary, "Min edge needed", Modifier.weight(1f))
                    MetricTile("RISK BUDGET", Fmt.money(riskAmtBudget, currency), AmberCaution, "${"%.2f".format(riskPct)}% of capital", Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        onAddTrade(
                            TradeJournalEntity(
                                symbol = selectedSymbol,
                                direction = if (isLong) "LONG" else "SHORT",
                                entryPrice = entry,
                                stopLoss = stop,
                                exitPrice = null,
                                quantity = if (exceedsCap) cappedQty else qty,
                                setupTag = sourceLabel,
                                marketRegime = (marketBreadth ?: MarketCatalog.computeLiveBreadth(market, allStocks)).regime.label,
                                notes = "Target ${Fmt.price(target, currency)} | Logged from Position Sizer (${Fmt.ratio(rr)} R:R)"
                            )
                        )
                    },
                    enabled = invalidGeometry == null && qty > 0,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("calc_log_to_journal_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = Color(0xFF0A101D))
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Log $selectedSymbol Plan to Journal", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        // Net Costs & Tax Preview (Brokerage + STT + GST + STCG estimate)
        item {
            var isIntradayMode by remember { mutableStateOf(false) }
            val costMode = when {
                activeStock?.market == MarketUniverse.US -> com.example.data.local.TradeCostMode.US_EQUITY
                isIntradayMode -> com.example.data.local.TradeCostMode.EQUITY_INTRADAY
                else -> com.example.data.local.TradeCostMode.EQUITY_DELIVERY
            }
            val effQty = if (exceedsCap) cappedQty else qty
            val costs = remember(entry, target, stop, effQty, costMode) {
                com.example.data.local.TradeCostsAndEvents.estimateRoundTripCosts(entry, target, stop, effQty, costMode)
            }
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Net After Charges & Tax", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    if (activeStock?.market != MarketUniverse.US) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = !isIntradayMode,
                                onClick = { isIntradayMode = false },
                                label = { Text("Delivery", style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = EmeraldDim, selectedLabelColor = EmeraldBright)
                            )
                            FilterChip(
                                selected = isIntradayMode,
                                onClick = { isIntradayMode = true },
                                label = { Text("Intraday", style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = CyanDim, selectedLabelColor = CyanSecondary)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("STAT. CHARGES", Fmt.money(costs.totalCharges, currency), AmberCaution, "BE +${"%.2f".format(costs.breakevenMovePct)}%", Modifier.weight(1f))
                    MetricTile("NET R:R", Fmt.ratio(costs.netRiskReward), CyanSecondary, "After charges", Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("EST. TAX", Fmt.money(costs.estStcgTax, currency), TextSecondary, if (costMode == com.example.data.local.TradeCostMode.EQUITY_DELIVERY) "STCG 20%" else if (costMode == com.example.data.local.TradeCostMode.EQUITY_INTRADAY) "Slab est." else "N/A", Modifier.weight(1f))
                    MetricTile("TAKE-HOME (TP)", Fmt.money(costs.netTakeHomeAtTarget, currency), EmeraldBright, "Gross ${Fmt.money(costs.grossPnlAtTarget, currency)}", Modifier.weight(1f))
                }
            }
        }
        item {
            GlassCard {
                Text(
                    "R-Multiple Exit Ladder (${if (isLong) "LONG" else "SHORT"})",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                listOf(1, 2, 3, 4).forEach { mult ->
                    val lvl = if (isLong) entry + riskPerShare * mult else entry - riskPerShare * mult
                    val gain = qty * riskPerShare * mult
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${mult}R Exit", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text(Fmt.price(lvl, currency), style = MonoNumberStyle.copy(fontSize = 13.sp), color = CyanSecondary)
                        Text("+${Fmt.money(gain, currency)}", style = MonoNumberStyle.copy(fontSize = 13.sp), color = EmeraldBright)
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun BacktestTab(
    market: MarketUniverse,
    selectedStrategy: String,
    lookbackYears: Int,
    result: BacktestResult,
    comparisons: List<BacktestResult>,
    isLoading: Boolean,
    onChangeBacktest: (String, Int) -> Unit,
    onRefresh: () -> Unit,
    onEnsureLoaded: () -> Unit
) {
    LaunchedEffect(market, lookbackYears) {
        onEnsureLoaded()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Historical Backtest Lab", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    Text(
                        if (result.isRealHistorical)
                            "Real OHLCV replay • ${result.symbolsTested} stocks • ${result.barsEvaluated} daily bars"
                        else "Runs actual entry/exit rules on Yahoo Finance daily candles",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (result.isRealHistorical) EmeraldBright else TextSecondary
                    )
                }
                Button(
                    onClick = onRefresh,
                    enabled = !isLoading,
                    modifier = Modifier.height(48.dp).testTag("backtest_run_button"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = Color(0xFF0A101D))
                ) {
                    Text(if (isLoading) "Running..." else "Run", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MarketCatalog.strategyNames.forEach { strat ->
                    FilterChip(
                        selected = strat == selectedStrategy,
                        onClick = { onChangeBacktest(strat, lookbackYears) },
                        label = { Text(strat, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldDim,
                            selectedLabelColor = EmeraldBright
                        )
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 3, 5).forEach { yrs ->
                    FilterChip(
                        selected = lookbackYears == yrs,
                        onClick = { onChangeBacktest(selectedStrategy, yrs) },
                        label = { Text("${yrs}Y") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanSecondary.copy(alpha = 0.22f),
                            selectedLabelColor = CyanSecondary
                        )
                    )
                }
            }
        }

        if (isLoading) {
            item {
                GlassCard(borderColor = CyanSecondary.copy(alpha = 0.45f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = CyanSecondary
                        )
                        Text(
                            "Fetching ${lookbackYears}Y daily OHLCV candles and simulating entry/exit rules...",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }
        }

        if (!result.errorNote.isNullOrBlank()) {
            item {
                GlassCard(borderColor = AmberCaution.copy(alpha = 0.5f)) {
                    Text(
                        result.errorNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberCaution
                    )
                }
            }
        }

        if (result.isRealHistorical && result.totalTrades > 0) {
            item {
                GlassCard(borderColor = EmeraldPrimary.copy(alpha = 0.35f)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(result.strategyName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Surface(shape = RoundedCornerShape(8.dp), color = EmeraldDim) {
                            Text(
                                "REAL • ${result.lookbackLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldBright,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    EquityCurveChart(points = result.curve)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("TOTAL RET", Fmt.pct(result.totalReturnPct), if (result.totalReturnPct >= 0) EmeraldBright else CrimsonRisk, "CAGR ${"%.1f".format(result.cagrPct)}%", Modifier.weight(1f))
                    MetricTile("MAX DD", Fmt.pct(result.maxDrawdownPct), CrimsonRisk, "Risk peak-trough", Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("WIN RATE", "${"%.1f".format(result.winRatePct)}%", CyanSecondary, "${result.winningTrades}/${result.totalTrades} wins", Modifier.weight(1f))
                    MetricTile("PROFIT FACTOR", "${"%.2f".format(result.profitFactor)}", EmeraldBright, "Avg Hold ${result.avgHoldingDays}d", Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("AVG R", "${if (result.avgRMultiple >= 0) "+" else ""}${"%.2f".format(result.avgRMultiple)}R", TextPrimary, modifier = Modifier.weight(1f))
                    MetricTile("EXPECTANCY", "${if (result.expectancyR >= 0) "+" else ""}${"%.2f".format(result.expectancyR)}R", AmberCaution, modifier = Modifier.weight(1f))
                }
            }
            item {
                GlassCard {
                    Text("Strategy Edge Comparison", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text("Same real ${lookbackYears}Y OHLCV history • No simulated placeholders", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Spacer(modifier = Modifier.height(8.dp))
                    comparisons.forEach { r ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                r.strategyName,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (r.strategyName == selectedStrategy) EmeraldBright else TextPrimary,
                                fontWeight = if (r.strategyName == selectedStrategy) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.weight(1.4f)
                            )
                            Text(
                                if (r.totalTrades > 0) "${"%.0f".format(r.winRatePct)}%" else "—",
                                style = MonoNumberStyle.copy(fontSize = 11.sp),
                                color = CyanSecondary,
                                modifier = Modifier.weight(0.55f)
                            )
                            Text(
                                if (r.totalTrades > 0) "PF ${"%.2f".format(r.profitFactor)}" else "0 tr",
                                style = MonoNumberStyle.copy(fontSize = 11.sp),
                                color = TextSecondary,
                                modifier = Modifier.weight(0.75f)
                            )
                            Text(
                                if (r.totalTrades > 0) Fmt.pct(r.totalReturnPct) else "—",
                                style = MonoNumberStyle.copy(fontSize = 11.sp),
                                color = if (r.totalReturnPct >= 0) EmeraldBright else CrimsonRisk,
                                modifier = Modifier.weight(0.8f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.End
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun ComparatorTab(
    market: MarketUniverse,
    leftSymbol: String,
    rightSymbol: String,
    allStocks: List<StockItem>,
    onSelect: (String, String) -> Unit
) {
    val stocks = remember(market, allStocks) {
        allStocks.filter { it.market == market }.ifEmpty { MarketCatalog.stocksFor(market) }
    }
    val left: StockItem = stocks.firstOrNull { it.symbol == leftSymbol } ?: stocks.first()
    val right: StockItem = stocks.firstOrNull { it.symbol == rightSymbol } ?: stocks.last()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader("Stock Comparison", "Side-by-side normalized returns & technical scorecards")
        }
        item {
            GlassCard {
                Text("Select Left Stock", style = MaterialTheme.typography.labelSmall, color = EmeraldBright)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    stocks.forEach { s ->
                        FilterChip(
                            selected = s.symbol == left.symbol,
                            onClick = { onSelect(s.symbol, right.symbol) },
                            label = { Text(s.symbol, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = EmeraldDim, selectedLabelColor = EmeraldBright)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text("Select Right Stock", style = MaterialTheme.typography.labelSmall, color = CyanSecondary)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    stocks.forEach { s ->
                        FilterChip(
                            selected = s.symbol == right.symbol,
                            onClick = { onSelect(left.symbol, s.symbol) },
                            label = { Text(s.symbol, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CyanSecondary.copy(alpha = 0.2f),
                                selectedLabelColor = CyanSecondary
                            )
                        )
                    }
                }
            }
        }
        item {
            GlassCard {
                ComparisonNormalizedChart(left.symbol, left.candles, right.symbol, right.candles)
            }
        }
        item {
            GlassCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(horizontalAlignment = Alignment.Start) {
                        Text(left.symbol, style = MaterialTheme.typography.titleMedium, color = EmeraldBright, fontWeight = FontWeight.Bold)
                        StageBadge(left.stage)
                    }
                    Text("METRIC", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Column(horizontalAlignment = Alignment.End) {
                        Text(right.symbol, style = MaterialTheme.typography.titleMedium, color = CyanSecondary, fontWeight = FontWeight.Bold)
                        StageBadge(right.stage)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                CompareRow("RS Rating", "${left.rsRating}", "${right.rsRating}")
                CompareRow("SEI Score", "${left.seiScore}", "${right.seiScore}")
                CompareRow("1M Return", Fmt.pct(left.return1M), Fmt.pct(right.return1M))
                CompareRow("3M Return", Fmt.pct(left.return3M), Fmt.pct(right.return3M))
                CompareRow("1Y Return", Fmt.pct(left.return1Y), Fmt.pct(right.return1Y))
                CompareRow("52W High Dist", "${"%.1f".format(left.distanceFrom52wHighPct)}%", "${"%.1f".format(right.distanceFrom52wHighPct)}%")
                CompareRow("Vol Ratio", "${"%.1f".format(left.volumeRatio)}x", "${"%.1f".format(right.volumeRatio)}x")
                CompareRow("EPS YoY", Fmt.pct(left.epsGrowthYoY), Fmt.pct(right.epsGrowthYoY))
                CompareRow("Sales YoY", Fmt.pct(left.salesGrowthYoY), Fmt.pct(right.salesGrowthYoY))
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun CompareRow(label: String, leftVal: String, rightVal: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(leftVal, style = MonoNumberStyle.copy(fontSize = 13.sp), color = TextPrimary, modifier = Modifier.weight(1f))
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text(
            rightVal,
            style = MonoNumberStyle.copy(fontSize = 13.sp),
            color = TextPrimary,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
}

@Composable
internal fun CalcField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = EmeraldPrimary,
            unfocusedBorderColor = BorderHairline,
            focusedContainerColor = SurfaceElevated,
            unfocusedContainerColor = SurfaceElevated,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
        ),
        modifier = modifier
    )
}
