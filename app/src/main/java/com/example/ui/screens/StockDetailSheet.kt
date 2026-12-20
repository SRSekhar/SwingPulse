package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.StockItem
import com.example.ui.components.AiOutputPanel
import com.example.ui.components.Fmt
import com.example.ui.components.GlassCard
import com.example.ui.components.InteractiveStockChart
import com.example.ui.components.MetricTile
import com.example.ui.components.RsRatingPill
import com.example.ui.components.ScorePillarBar
import com.example.ui.components.SmallPatternChip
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
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletAccent
import com.example.ui.viewmodel.AiTextState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockDetailSheet(
    stock: StockItem,
    isWatched: Boolean,
    aiState: AiTextState,
    breadth: com.example.data.model.MarketBreadthSnapshot = com.example.data.local.MarketCatalog.breadthSnapshot(stock.market),
    riskProfile: com.example.data.model.RiskProfile = com.example.data.model.RiskProfile(),
    onDismiss: () -> Unit,
    onToggleWatch: () -> Unit,
    onAskAi: (String) -> Unit,
    onSendToCalculator: () -> Unit,
    onSendToCompare: () -> Unit,
    onAddPriceAlert: (symbol: String, label: String, price: Double, condition: com.example.data.local.AlertCondition) -> Unit = { _, _, _, _ -> }
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var useHeikinAshi by remember { mutableStateOf(false) }
    var showEmas by remember { mutableStateOf(true) }
    var showBollinger by remember { mutableStateOf(false) }
    var showVwap by remember { mutableStateOf(true) }
    var vwapAnchor by remember(stock.symbol) { mutableStateOf(com.example.ui.components.VwapAnchor.SWING_LOW) }
    var showZones by remember { mutableStateOf(true) }
    var showRsLine by remember { mutableStateOf(true) }
    var question by remember { mutableStateOf("Evaluate this swing setup, ideal entry/stop, and invalidation risk.") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianBg,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stock.symbol, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                        RsRatingPill(stock.rsRating)
                        StageBadge(stock.stage)
                    }
                    Text(
                        "${stock.name} • ${stock.sector} • ${if (stock.isLiveData) "LIVE" else "EOD"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (stock.isLiveData) EmeraldBright else TextSecondary
                    )
                }
                Row {
                    IconButton(onClick = onToggleWatch) {
                        Icon(
                            if (isWatched) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            "Toggle watchlist",
                            tint = if (isWatched) AmberCaution else TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Close", tint = TextSecondary)
                    }
                }
            }

            // Price Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        Fmt.price(stock.price, stock.market.currencySymbol),
                        style = MonoNumberStyle.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    Text(
                        "${Fmt.pct(stock.changePct)} today • Dist 52W High: ${"%.1f".format(stock.distanceFrom52wHighPct)}%",
                        style = MonoNumberStyle.copy(fontSize = 12.sp),
                        color = if (stock.changePct >= 0) EmeraldBright else CrimsonRisk
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = EmeraldDim,
                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("SEI SCORE", style = MaterialTheme.typography.labelSmall, color = EmeraldBright)
                        Text("${stock.seiScore}", style = MonoNumberStyle.copy(fontSize = 18.sp), color = TextPrimary)
                    }
                }
            }

            // Active Chart Overlay Toggles
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OverlayToggleChip("EMAs", showEmas) { showEmas = !showEmas }
                OverlayToggleChip("RS Line", showRsLine) { showRsLine = !showRsLine }
                OverlayToggleChip("VWAP", showVwap) { showVwap = !showVwap }
                OverlayToggleChip("Zones", showZones) { showZones = !showZones }
                OverlayToggleChip("Bollinger", showBollinger) { showBollinger = !showBollinger }
                OverlayToggleChip("Heikin Ashi", useHeikinAshi) { useHeikinAshi = !useHeikinAshi }
            }

            if (showVwap) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AVWAP Anchor:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    com.example.ui.components.VwapAnchor.entries.forEach { anchor ->
                        OverlayToggleChip(anchor.label, vwapAnchor == anchor) { vwapAnchor = anchor }
                    }
                }
            }

            // Interactive Chart
            GlassCard {
                InteractiveStockChart(
                    rawCandles = stock.candles,
                    useHeikinAshi = useHeikinAshi,
                    showEmas = showEmas,
                    showBollinger = showBollinger,
                    showVwap = showVwap,
                    showZones = showZones,
                    showRsLine = showRsLine,
                    vwapAnchorIndex = vwapAnchor.resolveIndex(stock.candles)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("RSI ${"%.1f".format(stock.rsi14)}", style = MaterialTheme.typography.labelSmall, color = CyanSecondary)
                    Text("MFI ${"%.1f".format(stock.mfi14)}", style = MaterialTheme.typography.labelSmall, color = AmberCaution)
                    Text("MACD ${"%.2f".format(stock.macdHistogram)}", style = MaterialTheme.typography.labelSmall,
                        color = if (stock.macdHistogram >= 0) EmeraldBright else CrimsonRisk)
                    Text("Vol ${"%.1f".format(stock.volumeRatio)}x", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
            }

            // Patterns
            if (stock.patterns.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    stock.patterns.forEach { SmallPatternChip(it) }
                }
            }

            // Dual Scoreboard: Trade Score (Timing) vs Investment Score (Quality)
            run {
                val dual = remember(stock, breadth, riskProfile) {
                    com.example.data.local.ProTradeDesk.evaluateDualScores(stock, breadth, riskProfile)
                }
                var showInvestPillars by remember(stock.symbol) { mutableStateOf(false) }
                val tradeCol = when (dual.tradeAction) {
                    com.example.data.local.TradeAction.TRADE_NOW -> EmeraldBright
                    com.example.data.local.TradeAction.HALF_SIZE -> AmberCaution
                    com.example.data.local.TradeAction.WAIT_TIMING -> CrimsonRisk
                }
                val investCol = when (dual.investAction) {
                    com.example.data.local.InvestAction.CORE_HOLD -> VioletAccent
                    com.example.data.local.InvestAction.ACCUMULATE -> CyanSecondary
                    com.example.data.local.InvestAction.SPECULATIVE -> AmberCaution
                }
                GlassCard(borderColor = BorderHairline) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Trade vs. Invest Score", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        androidx.compose.material3.Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.45f))
                        ) {
                            Text(
                                dual.archetypeTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldBright,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        androidx.compose.material3.Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(
                                width = if (!showInvestPillars) 1.5.dp else 1.dp,
                                color = if (!showInvestPillars) tradeCol else BorderHairline
                            ),
                            onClick = { showInvestPillars = false },
                            modifier = Modifier.weight(1f).testTag("score_card_trade")
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("TRADE SCORE", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                Text("${dual.tradeScore}/100", style = MonoNumberStyle.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = tradeCol)
                                Text(dual.tradeAction.badge, style = MaterialTheme.typography.labelSmall, color = tradeCol, fontWeight = FontWeight.Bold)
                                Text("Swing • ${dual.tradeAction.sizingLabel}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Box(modifier = Modifier.fillMaxWidth().height(5.dp).background(ObsidianBg, RoundedCornerShape(3.dp))) {
                                    Box(modifier = Modifier.fillMaxWidth(dual.tradeScore / 100f).height(5.dp).background(tradeCol, RoundedCornerShape(3.dp)))
                                }
                            }
                        }
                        androidx.compose.material3.Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(
                                width = if (showInvestPillars) 1.5.dp else 1.dp,
                                color = if (showInvestPillars) investCol else BorderHairline
                            ),
                            onClick = { showInvestPillars = true },
                            modifier = Modifier.weight(1f).testTag("score_card_invest")
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("INVEST SCORE", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                Text("${dual.investScore}/100", style = MonoNumberStyle.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = investCol)
                                Text(dual.investAction.badge, style = MaterialTheme.typography.labelSmall, color = investCol, fontWeight = FontWeight.Bold)
                                Text("Long-Term • ${dual.investAction.horizonLabel}", style = MaterialTheme.typography.labelSmall, color = TextSecondary, maxLines = 1)
                                Box(modifier = Modifier.fillMaxWidth().height(5.dp).background(ObsidianBg, RoundedCornerShape(3.dp))) {
                                    Box(modifier = Modifier.fillMaxWidth(dual.investScore / 100f).height(5.dp).background(investCol, RoundedCornerShape(3.dp)))
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (showInvestPillars) dual.investSummary else dual.tradeSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    val activePillars = if (showInvestPillars) dual.investPillars else dual.tradePillars
                    val activeColor = if (showInvestPillars) investCol else tradeCol
                    activePillars.forEach { p ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                (if (p.passed) "✓ " else "○ ") + p.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (p.passed) activeColor else TextSecondary,
                                fontWeight = if (p.passed) FontWeight.SemiBold else FontWeight.Normal
                            )
                            Text(
                                "${p.detail} (${p.score}/${p.maxScore})",
                                style = MonoNumberStyle.copy(fontSize = 11.sp),
                                color = if (p.passed) TextPrimary else TextMuted
                            )
                        }
                    }
                }
            }

            // Quick Action Buttons (Risk Calc & Comparator)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onSendToCalculator,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("detail_size_position_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = Color(0xFF0A101D))
                ) {
                    Icon(Icons.Rounded.Calculate, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Size Trade", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onSendToCompare,
                    modifier = Modifier.weight(1f).height(48.dp).testTag("detail_compare_button"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.6f))
                ) {
                    Icon(Icons.AutoMirrored.Rounded.CompareArrows, null, modifier = Modifier.size(18.dp), tint = CyanSecondary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Compare", style = MaterialTheme.typography.labelLarge, color = CyanSecondary)
                }
            }

            // Model Levels Card + One-Tap Price Alerts + Event Risk Guard
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("PIVOT", Fmt.price(stock.pivotPrice, stock.market.currencySymbol), CyanSecondary, modifier = Modifier.weight(1f))
                MetricTile("STOP LOSS", Fmt.price(stock.stopLossSuggestion, stock.market.currencySymbol), CrimsonRisk, modifier = Modifier.weight(1f))
                MetricTile("TARGET", Fmt.price(stock.targetSuggestion, stock.market.currencySymbol), EmeraldBright, modifier = Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Set Alert:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                OutlinedButton(
                    onClick = { onAddPriceAlert(stock.symbol, "Breakout Pivot", stock.pivotPrice, com.example.data.local.AlertCondition.ABOVE_OR_EQUAL) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag("alert_pivot_button")
                ) { Text("Pivot", color = CyanSecondary, style = MaterialTheme.typography.labelSmall) }
                OutlinedButton(
                    onClick = { onAddPriceAlert(stock.symbol, "Stop-Loss", stock.stopLossSuggestion, com.example.data.local.AlertCondition.BELOW_OR_EQUAL) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CrimsonRisk.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag("alert_stop_button")
                ) { Text("Stop", color = CrimsonRisk, style = MaterialTheme.typography.labelSmall) }
                OutlinedButton(
                    onClick = { onAddPriceAlert(stock.symbol, "Target Exit", stock.targetSuggestion, com.example.data.local.AlertCondition.ABOVE_OR_EQUAL) },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.5f)),
                    modifier = Modifier.testTag("alert_target_button")
                ) { Text("Target", color = EmeraldBright, style = MaterialTheme.typography.labelSmall) }
            }
            run {
                val warn = remember(stock) { com.example.data.local.TradeCostsAndEvents.eventRiskForStock(stock) }
                val warnCol = when (warn.level) {
                    com.example.data.local.EventRiskLevel.HIGH -> CrimsonRisk
                    com.example.data.local.EventRiskLevel.CAUTION -> AmberCaution
                    com.example.data.local.EventRiskLevel.CLEAR -> EmeraldBright
                }
                GlassCard(borderColor = warnCol.copy(alpha = 0.45f)) {
                    Text("${warn.sourceBadge} • ${warn.title}", style = MaterialTheme.typography.labelSmall, color = warnCol, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(warn.detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }

            // Minervini 8-Point Trend Template Checklist (GetMarketStrength parity)
            if (stock.minerviniChecks.isNotEmpty()) {
                GlassCard(
                    borderColor = if (stock.passesMinervini8) EmeraldPrimary.copy(alpha = 0.5f) else BorderHairline
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Minervini 8-Point Trend Template", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "${stock.minerviniPassedCount}/8 PASS",
                            style = MonoNumberStyle.copy(fontSize = 12.sp),
                            color = if (stock.passesMinervini8) EmeraldBright else AmberCaution
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    stock.minerviniChecks.forEach { chk ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (chk.passed) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                                contentDescription = null,
                                tint = if (chk.passed) EmeraldBright else CrimsonRisk,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(chk.label, style = MaterialTheme.typography.bodySmall, color = if (chk.passed) TextPrimary else TextMuted)
                        }
                    }
                }
            }

            // Score Pillars (SwingEdge)
            GlassCard {
                Text("SwingEdge Score Pillars", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScorePillarBar("Trend Structure", stock.pillarTrend)
                    ScorePillarBar("Momentum & RS", stock.pillarMomentum)
                    ScorePillarBar("Volume Accumulation", stock.pillarVolume)
                    ScorePillarBar("Base / Pivot Tightness", stock.pillarStructure)
                    ScorePillarBar("Earnings & Sales", stock.pillarFundamentals)
                }
            }

            // Fundamentals & Valuation (NSE MarketLens parity)
            GlassCard {
                Text("Fundamentals & Valuation (MarketLens)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("P/E", "%.1f".format(stock.peRatio), CyanSecondary, modifier = Modifier.weight(1f))
                    MetricTile("P/B", "%.1f".format(stock.pbRatio), CyanSecondary, modifier = Modifier.weight(1f))
                    MetricTile("ROE", "${"%.1f".format(stock.roePct)}%", EmeraldBright, modifier = Modifier.weight(1f))
                    MetricTile("D/E", "%.2f".format(stock.debtToEquity), if (stock.debtToEquity <= 0.5) EmeraldBright else AmberCaution, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("DIV YIELD", "${"%.2f".format(stock.dividendYieldPct)}%", TextPrimary, modifier = Modifier.weight(1f))
                    MetricTile("PROMOTER", "${"%.1f".format(stock.promoterHoldingPct)}%", TextPrimary, modifier = Modifier.weight(1f))
                    MetricTile("PAYOUT", "${"%.0f".format(stock.payoutRatioPct)}%", TextSecondary, modifier = Modifier.weight(1f))
                    val mcapText = if (stock.market == com.example.data.model.MarketUniverse.NSE) {
                        "₹${(stock.marketCapCr / 1000.0).toInt()}kCr"
                    } else {
                        "$${stock.marketCapCr.toInt()}B"
                    }
                    MetricTile("MCAP", mcapText, TextPrimary, modifier = Modifier.weight(1f))
                }
            }

            // Last 4 Quarters EPS & Sales Growth (GetMarketStrength card parity)
            GlassCard {
                Text("Quarterly Growth (YoY)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    stock.quarterlyMetrics.forEach { q ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SurfaceElevated,
                            modifier = Modifier.weight(1f).padding(horizontal = 3.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(q.quarter, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "E ${if (q.epsGrowthPct >= 0) "+" else ""}${q.epsGrowthPct}%",
                                    style = MonoNumberStyle.copy(fontSize = 10.sp),
                                    color = if (q.epsGrowthPct >= 0) EmeraldBright else CrimsonRisk
                                )
                                Text(
                                    "S ${if (q.salesGrowthPct >= 0) "+" else ""}${q.salesGrowthPct}%",
                                    style = MonoNumberStyle.copy(fontSize = 10.sp),
                                    color = if (q.salesGrowthPct >= 0) CyanSecondary else CrimsonRisk
                                )
                            }
                        }
                    }
                }
            }

            // Ask AI About Any Stock (SwingEdge + Gemini)
            GlassCard(borderColor = VioletAccent.copy(alpha = 0.45f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = VioletAccent, modifier = Modifier.size(18.dp))
                    Text("Ask AI About ${stock.symbol}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it },
                    modifier = Modifier.fillMaxWidth().testTag("ask_ai_stock_input"),
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VioletAccent,
                        unfocusedBorderColor = BorderHairline,
                        focusedContainerColor = SurfaceCard,
                        unfocusedContainerColor = SurfaceCard,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { onAskAi(question) },
                    enabled = question.isNotBlank() && aiState !is AiTextState.Loading,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ask_ai_stock_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VioletAccent, contentColor = Color(0xFF0A101D)),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Text("Analyze with Gemini", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(modifier = Modifier.height(10.dp))
                AiOutputPanel(
                    title = "${stock.symbol} AI Research",
                    isLoading = aiState is AiTextState.Loading || aiState is AiTextState.Streaming,
                    text = (aiState as? AiTextState.Streaming)?.text ?: (aiState as? AiTextState.Success)?.text,
                    error = (aiState as? AiTextState.Error)?.message
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun OverlayToggleChip(label: String, active: Boolean, onToggle: () -> Unit) {
    FilterChip(
        selected = active,
        onClick = onToggle,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = SurfaceCard,
            labelColor = TextMuted,
            selectedContainerColor = CyanDim,
            selectedLabelColor = CyanSecondary
        )
    )
}
