package com.example.ui.screens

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
import androidx.compose.foundation.verticalScroll
import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.MarketCatalog
import com.example.data.model.MarketUniverse
import com.example.data.model.ScannerCategory
import com.example.data.model.ScreenerFilter
import com.example.data.model.ScreenerViewMode
import com.example.data.model.StockItem
import com.example.data.model.StockStage
import com.example.ui.components.AiOutputPanel
import com.example.ui.components.ChangePill
import com.example.ui.components.EmptyStateView
import com.example.ui.components.Fmt
import com.example.ui.components.GlassCard
import com.example.ui.components.MarketSwitcher
import com.example.ui.components.RsRatingPill
import com.example.ui.components.SmallPatternChip
import com.example.ui.components.StageBadge
import com.example.ui.components.TickerAvatar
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
import com.example.ui.theme.VioletAccent
import com.example.ui.viewmodel.AiTextState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenerScreen(
    market: MarketUniverse,
    filter: ScreenerFilter,
    stocks: List<StockItem>,
    breadth: com.example.data.model.MarketBreadthSnapshot? = null,
    watchlist: Set<String>,
    aiScreenerStatus: AiTextState,
    isRefreshingLive: Boolean = false,
    onRefreshLive: () -> Unit = {},
    savedScreens: List<com.example.data.remote.SavedScreenerQuery> = emptyList(),
    onSaveScreen: (String, String) -> Unit = { _, _ -> },
    onDeleteScreen: (String) -> Unit = {},
    onSelectMarket: (MarketUniverse) -> Unit,
    onUpdateFilter: ((ScreenerFilter) -> ScreenerFilter) -> Unit,
    onTogglePattern: (String) -> Unit,
    onResetFilters: () -> Unit,
    onRunAiScreener: (String) -> Unit,
    onToggleWatchlist: (String) -> Unit,
    onOpenStock: (StockItem) -> Unit
) {
    val context = LocalContext.current
    var aiPrompt by remember { mutableStateOf("") }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showFormulaSheet by remember { mutableStateOf(false) }
    var showPlaybookSheet by remember { mutableStateOf(false) }
    var activeCategory by remember { mutableStateOf(ScannerCategory.ALL) }
    var viewMode by remember { mutableStateOf(ScreenerViewMode.LIST) }

    val displayedPatterns = remember(activeCategory) {
        MarketCatalog.patternsForCategory(activeCategory)
    }

    val convergenceStocks = remember(stocks) {
        stocks.sortedWith(compareByDescending<StockItem> { it.patterns.size }.thenByDescending { it.seiScore })
    }

    val sectorGroups = remember(stocks) {
        stocks.groupBy { it.sector }
            .map { (sec, list) ->
                Triple(sec, list.size, list.map { it.rsRating }.average().toInt())
            }
            .sortedByDescending { it.third }
    }

    val anyLive = remember(stocks) { stocks.any { it.isLiveData } }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Stock Screener", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text(
                        "${stocks.size} setups • ${MarketCatalog.allPatternTags.size} scanners • ${if (anyLive) "LIVE" else "EOD"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (anyLive) EmeraldBright else TextSecondary
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MarketSwitcher(selected = market, onSelect = onSelectMarket)
                    IconButton(
                        onClick = onRefreshLive,
                        enabled = !isRefreshingLive,
                        modifier = Modifier.testTag("screener_refresh_live_button")
                    ) {
                        if (isRefreshingLive) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = CyanSecondary)
                        } else {
                            Icon(Icons.Rounded.Refresh, "Refresh live quotes", tint = CyanSecondary)
                        }
                    }
                }
            }

            // AI Natural Language Screener Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = aiPrompt,
                    onValueChange = { aiPrompt = it },
                    placeholder = {
                        Text(
                            "AI Scan: e.g. stage 2 VCP RS > 85 high vol",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, tint = VioletAccent, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (aiPrompt.isNotEmpty()) {
                            IconButton(onClick = { aiPrompt = "" }) {
                                Icon(Icons.Rounded.Clear, "Clear prompt", tint = TextMuted)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VioletAccent,
                        unfocusedBorderColor = BorderHairline,
                        focusedContainerColor = SurfaceCard,
                        unfocusedContainerColor = SurfaceCard,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.weight(1f).testTag("ai_screener_input")
                )
                Button(
                    onClick = { onRunAiScreener(aiPrompt) },
                    enabled = aiPrompt.isNotBlank() && aiScreenerStatus !is AiTextState.Loading,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VioletAccent, contentColor = Color(0xFF0A101D)),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 15.dp),
                    modifier = Modifier.testTag("ai_screener_run_button")
                ) {
                    Text("Scan", style = MaterialTheme.typography.labelLarge)
                }
            }

            AiOutputPanel(
                title = "AI Screener Applied",
                isLoading = aiScreenerStatus is AiTextState.Loading,
                text = (aiScreenerStatus as? AiTextState.Success)?.text,
                error = (aiScreenerStatus as? AiTextState.Error)?.message
            )

            // Full-width Search Bar (zero squishing on phones!)
            OutlinedTextField(
                value = filter.query,
                onValueChange = { q -> onUpdateFilter { it.copy(query = q) } },
                placeholder = { Text("Search ticker, company, or sector...", style = MaterialTheme.typography.bodySmall, color = TextMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (filter.query.isNotEmpty()) {
                        IconButton(onClick = { onUpdateFilter { it.copy(query = "") } }) {
                            Icon(Icons.Rounded.Clear, "Clear search", tint = TextMuted)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = EmeraldPrimary,
                    unfocusedBorderColor = BorderHairline,
                    focusedContainerColor = SurfaceCard,
                    unfocusedContainerColor = SurfaceCard,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.fillMaxWidth().testTag("screener_search_input")
            )

            // Crisp Labeled Action Toolbar (Watch / Query / Filters / CSV)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = filter.watchlistOnly,
                    onClick = { onUpdateFilter { it.copy(watchlistOnly = !it.watchlistOnly) } },
                    label = { Text("Watch", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = {
                        Icon(if (filter.watchlistOnly) Icons.Rounded.Star else Icons.Rounded.StarBorder, null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = SurfaceCard,
                        labelColor = TextSecondary,
                        selectedContainerColor = AmberCaution.copy(alpha = 0.2f),
                        selectedLabelColor = AmberCaution,
                        selectedLeadingIconColor = AmberCaution
                    ),
                    modifier = Modifier.testTag("watchlist_filter_chip")
                )
                FilterChip(
                    selected = filter.formulaQuery.isNotBlank(),
                    onClick = { showFormulaSheet = true },
                    label = { Text("Query", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Code, null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = SurfaceCard,
                        labelColor = CyanSecondary,
                        iconColor = CyanSecondary,
                        selectedContainerColor = EmeraldDim,
                        selectedLabelColor = EmeraldBright,
                        selectedLeadingIconColor = EmeraldBright
                    ),
                    modifier = Modifier.testTag("open_formula_builder_button")
                )
                FilterChip(
                    selected = filter.minRsRating > 1 || filter.minerviniOnly || filter.stages.isNotEmpty() || filter.minMfi > 0.0 || filter.minRsi > 0.0,
                    onClick = { showFilterSheet = true },
                    label = { Text("Filters", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = {
                        Icon(Icons.Rounded.FilterList, null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = SurfaceCard,
                        labelColor = CyanSecondary,
                        iconColor = CyanSecondary,
                        selectedContainerColor = CyanDim,
                        selectedLabelColor = CyanSecondary
                    ),
                    modifier = Modifier.testTag("open_custom_filters_button")
                )
                FilterChip(
                    selected = false,
                    enabled = stocks.isNotEmpty(),
                    onClick = {
                        val csv = com.example.data.remote.MarketLensQueryEngine.exportCsv(stocks)
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_SUBJECT, "SwingPulse Screener Export (${market.name})")
                            putExtra(Intent.EXTRA_TEXT, csv)
                        }
                        context.startActivity(Intent.createChooser(share, "Export Screener CSV"))
                    },
                    label = { Text("CSV", style = MaterialTheme.typography.labelSmall) },
                    leadingIcon = {
                        Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = SurfaceCard,
                        labelColor = EmeraldBright,
                        iconColor = EmeraldBright
                    ),
                    modifier = Modifier.testTag("export_csv_button")
                )
                FilterChip(
                    selected = false,
                    onClick = { showPlaybookSheet = true },
                    label = { Text("Playbook", style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = SurfaceCard,
                        labelColor = VioletAccent
                    ),
                    modifier = Modifier.testTag("open_playbook_button")
                )
            }

            // View Mode Toggle (List / Convergence / Sector Lens — SwingEdge Boards!)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ScreenerViewMode.entries.forEach { vm ->
                    FilterChip(
                        selected = viewMode == vm,
                        onClick = { viewMode = vm },
                        label = { Text(vm.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceCard,
                            labelColor = TextSecondary,
                            selectedContainerColor = CyanDim,
                            selectedLabelColor = CyanSecondary
                        ),
                        modifier = Modifier.testTag("view_mode_${vm.name.lowercase()}")
                    )
                }
            }

            // Scanner Category Tabs (All / Patterns / Trend & RS / Volume & Flow / Candles)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ScannerCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = activeCategory == cat,
                        onClick = { activeCategory = cat },
                        label = { Text(cat.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceCard,
                            labelColor = TextMuted,
                            selectedContainerColor = EmeraldDim,
                            selectedLabelColor = EmeraldBright
                        ),
                        modifier = Modifier.testTag("scanner_cat_${cat.name.lowercase()}")
                    )
                }
            }

            // Multi-Screener Pattern Combiner Strip (35+ scans!)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hasActiveFilter = filter.selectedPatterns.isNotEmpty() || filter.selectedSector != null ||
                    filter.minRsRating > 1 || filter.stages.isNotEmpty() || filter.watchlistOnly ||
                    filter.minerviniOnly || filter.minMfi > 0.0 || filter.minRsi > 0.0 || filter.formulaQuery.isNotBlank()
                if (hasActiveFilter) {
                    TextButton(onClick = onResetFilters) {
                        Text("Reset", color = CrimsonRisk, style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (filter.formulaQuery.isNotBlank()) {
                    FilterChip(
                        selected = true,
                        onClick = { onUpdateFilter { it.copy(formulaQuery = "") } },
                        label = {
                            Text(
                                "Query: ${filter.formulaQuery.take(26)}${if (filter.formulaQuery.length > 26) "…" else ""} ×",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldDim,
                            selectedLabelColor = EmeraldBright
                        )
                    )
                }
                filter.selectedSector?.let { sec ->
                    FilterChip(
                        selected = true,
                        onClick = { onUpdateFilter { it.copy(selectedSector = null) } },
                        label = { Text("$sec ×") },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = CyanDim, selectedLabelColor = CyanSecondary)
                    )
                }
                displayedPatterns.forEach { tag ->
                    val selected = tag in filter.selectedPatterns
                    FilterChip(
                        selected = selected,
                        onClick = { onTogglePattern(tag) },
                        label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceCard,
                            labelColor = TextSecondary,
                            selectedContainerColor = EmeraldDim,
                            selectedLabelColor = EmeraldBright
                        )
                    )
                }
            }
        }

        // Body switched by View Mode
        when {
            stocks.isEmpty() -> EmptyStateView(
                icon = Icons.Rounded.Search,
                title = "No matching setups",
                subtitle = "Try loosening RS rating, stage, or combined scanner filters."
            )
            viewMode == ScreenerViewMode.SECTOR_LENS -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(sectorGroups, key = { it.first }) { (sectorName, count, avgRs) ->
                    val sectorStocks = stocks.filter { it.sector == sectorName }
                    GlassCard(
                        borderColor = CyanSecondary.copy(alpha = 0.35f),
                        onClick = {
                            onUpdateFilter { it.copy(selectedSector = sectorName) }
                            viewMode = ScreenerViewMode.LIST
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(sectorName, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text("$count active setups matching filters", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            RsRatingPill(avgRs)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            sectorStocks.take(4).forEach { SmallPatternChip(it.symbol) }
                        }
                    }
                }
                item { Spacer(modifier = Modifier.height(12.dp)) }
            }
            else -> {
                val data = if (viewMode == ScreenerViewMode.CONVERGENCE) convergenceStocks else stocks
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(data, key = { it.symbol }) { stock ->
                        StockScreenerCard(
                            stock = stock,
                            breadth = breadth,
                            isWatched = stock.symbol in watchlist,
                            showConvergenceBadge = viewMode == ScreenerViewMode.CONVERGENCE,
                            onToggleWatch = { onToggleWatchlist(stock.symbol) },
                            onClick = { onOpenStock(stock) }
                        )
                    }
                    item { Spacer(modifier = Modifier.height(12.dp)) }
                }
            }
        }
    }

    if (showFilterSheet) {
        CustomFiltersSheet(
            current = filter,
            onDismiss = { showFilterSheet = false },
            onApply = { updated ->
                onUpdateFilter { updated }
                showFilterSheet = false
            }
        )
    }

    if (showFormulaSheet) {
        MarketLensFormulaSheet(
            currentFormula = filter.formulaQuery,
            savedScreens = savedScreens,
            onSaveScreen = onSaveScreen,
            onDeleteScreen = onDeleteScreen,
            onDismiss = { showFormulaSheet = false },
            onApply = { formula ->
                onUpdateFilter { it.copy(formulaQuery = formula) }
                showFormulaSheet = false
            }
        )
    }

    if (showPlaybookSheet) {
        PlaybookSheet(onDismiss = { showPlaybookSheet = false })
    }
}

@Composable
private fun StockScreenerCard(
    stock: StockItem,
    breadth: com.example.data.model.MarketBreadthSnapshot?,
    isWatched: Boolean,
    showConvergenceBadge: Boolean,
    onToggleWatch: () -> Unit,
    onClick: () -> Unit
) {
    val accent = if (stock.changePct >= 0) EmeraldPrimary else CrimsonRisk
    GlassCard(
        borderColor = if (showConvergenceBadge && stock.patterns.size >= 6) EmeraldPrimary.copy(alpha = 0.55f) else BorderHairline,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TickerAvatar(symbol = stock.symbol, accentColor = accent)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stock.symbol,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${stock.name} • ${stock.sector}" + if (showConvergenceBadge) " • ${stock.patterns.size} scans" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (showConvergenceBadge) EmeraldBright else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    RsRatingPill(stock.rsRating)
                    StageBadge(stock.stage)
                    val dual = remember(stock, breadth) {
                        com.example.data.local.ProTradeDesk.evaluateDualScores(
                            stock = stock,
                            breadth = breadth ?: com.example.data.local.MarketCatalog.computeLiveBreadth(stock.market, listOf(stock)),
                            profile = com.example.data.model.RiskProfile()
                        )
                    }
                    val tColor = if (dual.tradeScore >= 72) EmeraldBright else if (dual.tradeScore >= 55) AmberCaution else TextMuted
                    val iColor = if (dual.investScore >= 72) VioletAccent else if (dual.investScore >= 55) CyanSecondary else TextMuted
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = tColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "T:${dual.tradeScore}",
                            style = MonoNumberStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = tColor,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = iColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "I:${dual.investScore}",
                            style = MonoNumberStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = iColor,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = Fmt.price(stock.price, stock.market.currencySymbol),
                    style = MonoNumberStyle.copy(fontSize = 14.sp),
                    color = TextPrimary
                )
                ChangePill(changePct = stock.changePct)
            }
            IconButton(
                onClick = onToggleWatch,
                modifier = Modifier.testTag("watch_toggle_${stock.symbol}")
            ) {
                Icon(
                    imageVector = if (isWatched) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (isWatched) "Remove from watchlist" else "Add to watchlist",
                    tint = if (isWatched) AmberCaution else TextMuted
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState())
            ) {
                stock.patterns.take(4).forEach { SmallPatternChip(it) }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "SEI ${stock.seiScore} • M${stock.minerviniPassedCount}/8",
                style = MaterialTheme.typography.labelSmall,
                color = if (stock.passesMinervini8) EmeraldBright else TextMuted
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomFiltersSheet(
    current: ScreenerFilter,
    onDismiss: () -> Unit,
    onApply: (ScreenerFilter) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var minRs by remember { mutableFloatStateOf(current.minRsRating.toFloat()) }
    var minSei by remember { mutableFloatStateOf(current.minSeiScore.toFloat()) }
    var minRsi by remember { mutableFloatStateOf(current.minRsi.toFloat()) }
    var minMfi by remember { mutableFloatStateOf(current.minMfi.toFloat()) }
    var maxDist by remember { mutableFloatStateOf(current.maxDistanceFromHighPct.toFloat()) }
    var minVol by remember { mutableFloatStateOf(current.minVolumeRatio.toFloat()) }
    var minerviniOnly by remember { mutableStateOf(current.minerviniOnly) }
    var stages by remember { mutableStateOf(current.stages) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceCard,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Custom Scanner Builder", style = MaterialTheme.typography.titleLarge, color = TextPrimary)

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = SurfaceElevated,
                border = BorderStroke(1.dp, BorderHairline)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Minervini 8-Point Template", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Text("Only stocks passing all 8 trend criteria", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                    Switch(
                        checked = minerviniOnly,
                        onCheckedChange = { minerviniOnly = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
                    )
                }
            }

            FilterSlider("Minimum RS Rating: ${minRs.toInt()}", minRs, 1f..99f) { minRs = it }
            FilterSlider("Minimum SwingEdge Score (SEI): ${minSei.toInt()}", minSei, 0f..95f) { minSei = it }
            FilterSlider("Minimum RSI(14): ${minRsi.toInt()}", minRsi, 0f..80f) { minRsi = it }
            FilterSlider("Minimum MFI(14): ${minMfi.toInt()}", minMfi, 0f..85f) { minMfi = it }
            FilterSlider("Max Distance from 52W High: ${maxDist.toInt()}%", maxDist, 1f..50f) { maxDist = it }
            FilterSlider("Min Volume Ratio: ${"%.1f".format(minVol)}x", minVol, 0f..3f) { minVol = it }

            Text("Weinstein Stage Filter", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StockStage.entries.forEach { st ->
                    val sel = st in stages
                    FilterChip(
                        selected = sel,
                        onClick = { stages = if (sel) stages - st else stages + st },
                        label = { Text(st.code) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = EmeraldDim,
                            selectedLabelColor = EmeraldBright
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = {
                    onApply(
                        current.copy(
                            minRsRating = minRs.toInt(),
                            minSeiScore = minSei.toInt(),
                            minRsi = minRsi.toDouble(),
                            minMfi = minMfi.toDouble(),
                            maxDistanceFromHighPct = maxDist.toDouble(),
                            minVolumeRatio = minVol.toDouble(),
                            minerviniOnly = minerviniOnly,
                            stages = stages
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("apply_custom_filters_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = Color(0xFF0A101D))
            ) {
                Text("Apply Filters", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FilterSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = EmeraldPrimary,
                activeTrackColor = EmeraldPrimary,
                inactiveTrackColor = SurfaceElevated
            )
        )
    }
}
