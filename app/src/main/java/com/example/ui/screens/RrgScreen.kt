package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.example.data.model.MarketUniverse
import com.example.data.model.SectorRrgPoint
import com.example.ui.components.AiOutputPanel
import com.example.ui.components.Fmt
import com.example.ui.components.GlassCard
import com.example.ui.components.MarketSwitcher
import com.example.ui.components.MetricTile
import com.example.ui.components.QuadrantBadge
import com.example.ui.components.RrgQuadrantChart
import com.example.ui.components.SectionHeader
import com.example.ui.components.quadrantColor
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import com.example.data.local.ProTradeDesk
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.VioletAccent
import com.example.ui.viewmodel.AiTextState

@Composable
fun RrgScreen(
    market: MarketUniverse,
    sectors: List<SectorRrgPoint>,
    rotationBriefState: AiTextState,
    onSelectMarket: (MarketUniverse) -> Unit,
    onGenerateRotationBrief: () -> Unit,
    onDrillDownSector: (String) -> Unit
) {
    var showThemes by remember { mutableStateOf(false) }
    var tailLength by remember { mutableStateOf(4) }
    val activeRawList = remember(market, sectors, showThemes) {
        if (showThemes) ProTradeDesk.themes(market) else sectors
    }
    val activeList = remember(activeRawList, tailLength) {
        activeRawList.map { it.copy(trail = it.trail.takeLast(tailLength)) }
    }
    var selectedSectorName by remember(market, showThemes) { mutableStateOf(activeList.firstOrNull()?.name) }
    val selectedSector = activeList.firstOrNull { it.name == selectedSectorName }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("rrg_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (showThemes) "Theme Rotation (RRG)" else "Sector Rotation (RRG)", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    MarketSwitcher(selected = market, onSelect = onSelectMarket)
                }
                Text(
                    "Tap any bubble to inspect its ${tailLength}-week rotation trail & quadrant persistence",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !showThemes,
                        onClick = { showThemes = false },
                        label = { Text("Sectors") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceElevated,
                            labelColor = TextSecondary,
                            selectedContainerColor = EmeraldDim,
                            selectedLabelColor = EmeraldBright
                        ),
                        modifier = Modifier.testTag("rrg_mode_sectors")
                    )
                    FilterChip(
                        selected = showThemes,
                        onClick = { showThemes = true },
                        label = { Text("Themes") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceElevated,
                            labelColor = TextSecondary,
                            selectedContainerColor = EmeraldDim,
                            selectedLabelColor = EmeraldBright
                        ),
                        modifier = Modifier.testTag("rrg_mode_themes")
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    listOf(2, 3, 4).forEach { w ->
                        FilterChip(
                            selected = tailLength == w,
                            onClick = { tailLength = w },
                            label = { Text("${w}W", style = MonoNumberStyle) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceElevated,
                                labelColor = TextSecondary,
                                selectedContainerColor = com.example.ui.theme.CyanDim,
                                selectedLabelColor = CyanSecondary
                            ),
                            modifier = Modifier.testTag("rrg_tail_${w}w")
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    com.example.data.model.RrgQuadrant.entries.forEach { q ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(modifier = Modifier.size(8.dp).background(quadrantColor(q), CircleShape))
                            Text(q.label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                    }
                }
            }
        }

        // Interactive RRG Canvas
        item {
            GlassCard {
                RrgQuadrantChart(
                    sectors = activeList,
                    selectedSectorName = selectedSectorName,
                    onSelectSector = { selectedSectorName = it.name }
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("← Relative Strength (RS-Ratio)", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text("Momentum (RS-Mom) ↑", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
        }

        // Selected Sector Inspector Card
        if (selectedSector != null) {
            item {
                GlassCard(borderColor = quadrantColor(selectedSector.quadrant).copy(alpha = 0.55f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(selectedSector.name, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                            Text(
                                "RS-Ratio ${"%.1f".format(selectedSector.rsRatio)} • RS-Mom ${"%.1f".format(selectedSector.rsMomentum)} • ${selectedSector.weeksInQuadrant}w in ${selectedSector.quadrant.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        QuadrantBadge(selectedSector.quadrant)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("1D", Fmt.pct(selectedSector.return1D),
                            if (selectedSector.return1D >= 0) EmeraldBright else CrimsonRisk, modifier = Modifier.weight(1f))
                        MetricTile("1W", Fmt.pct(selectedSector.return1W),
                            if (selectedSector.return1W >= 0) EmeraldBright else CrimsonRisk, modifier = Modifier.weight(1f))
                        MetricTile("1M", Fmt.pct(selectedSector.return1M),
                            if (selectedSector.return1M >= 0) EmeraldBright else CrimsonRisk, modifier = Modifier.weight(1f))
                        MetricTile("B50", "${selectedSector.breadthAbove50EmaPct}%", CyanSecondary, modifier = Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { onDrillDownSector(selectedSector.name) },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("drilldown_sector_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanSecondary.copy(alpha = 0.2f),
                            contentColor = CyanSecondary
                        ),
                        border = BorderStroke(1.dp, CyanSecondary.copy(alpha = 0.5f))
                    ) {
                        Text("Screen Stocks in ${selectedSector.name}", style = MaterialTheme.typography.labelLarge)
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // AI Rotation Commentary button & output
        item {
            Button(
                onClick = onGenerateRotationBrief,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ai_rotation_brief_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VioletAccent.copy(alpha = 0.2f), contentColor = Color.White),
                border = BorderStroke(1.dp, VioletAccent.copy(alpha = 0.5f))
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = VioletAccent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("AI Sector Rotation Commentary", style = MaterialTheme.typography.labelLarge)
            }
        }
        item {
            AiOutputPanel(
                title = "Gemini Rotation Insight",
                isLoading = rotationBriefState is AiTextState.Loading || rotationBriefState is AiTextState.Streaming,
                text = (rotationBriefState as? AiTextState.Streaming)?.text ?: (rotationBriefState as? AiTextState.Success)?.text,
                error = (rotationBriefState as? AiTextState.Error)?.message
            )
        }

        // Sector / Theme Breadth & Momentum Table
        item {
            SectionHeader(
                title = if (showThemes) "Theme Momentum Table" else "Sector Momentum Table",
                subtitle = "Sorted by 1-Month relative performance • includes weeks in quadrant"
            )
        }
        items(activeList.sortedByDescending { it.return1M }, key = { it.name }) { s ->
            val isSel = s.name == selectedSectorName
            GlassCard(
                borderColor = if (isSel) quadrantColor(s.quadrant) else com.example.ui.theme.BorderHairline,
                onClick = { selectedSectorName = s.name }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            QuadrantBadge(s.quadrant)
                            Text("Adv ${s.advancingPct}% • ${s.weeksInQuadrant}w", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text("1W", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            Text(Fmt.pct(s.return1W), style = MonoNumberStyle.copy(fontSize = 12.sp),
                                color = if (s.return1W >= 0) EmeraldBright else CrimsonRisk)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("1M", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            Text(Fmt.pct(s.return1M), style = MonoNumberStyle.copy(fontSize = 12.sp),
                                color = if (s.return1M >= 0) EmeraldBright else CrimsonRisk)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("3M", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            Text(Fmt.pct(s.return3M), style = MonoNumberStyle.copy(fontSize = 12.sp),
                                color = if (s.return3M >= 0) EmeraldBright else CrimsonRisk)
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}
