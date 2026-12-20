package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.remember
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.MarketBreadthSnapshot
import com.example.data.model.MarketUniverse
import com.example.data.model.SectorRrgPoint
import com.example.data.model.StockItem
import com.example.data.model.TelegramSignalEntity
import com.example.ui.components.AiOutputPanel
import com.example.ui.components.BreadthSparkline
import com.example.ui.components.ChangePill
import com.example.ui.components.Fmt
import com.example.ui.components.GlassCard
import com.example.ui.components.HealthRingGauge
import com.example.ui.components.MarketSwitcher
import com.example.ui.components.MetricTile
import com.example.ui.components.QuadrantBadge
import com.example.ui.components.RegimeBadge
import com.example.ui.components.RsRatingPill
import com.example.ui.components.SectionHeader
import com.example.ui.components.StageDistributionBar
import com.example.ui.components.TickerAvatar
import com.example.ui.components.VerdictBadge
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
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

@Composable
fun PulseScreen(
    market: MarketUniverse,
    breadth: MarketBreadthSnapshot,
    sectors: List<SectorRrgPoint>,
    leaders: List<StockItem>,
    latestSignal: TelegramSignalEntity?,
    unreadSignals: Int,
    briefState: AiTextState,
    isRefreshingLive: Boolean = false,
    liveFeedError: String? = null,
    onRefreshLive: () -> Unit = {},
    onSelectMarket: (MarketUniverse) -> Unit,
    onGenerateBrief: () -> Unit,
    onOpenStock: (StockItem) -> Unit,
    onOpenScanTab: () -> Unit = {},
    onOpenSignalsTab: () -> Unit,
    onOpenRrgTab: () -> Unit,
    onOpenCalcTab: () -> Unit = {},
    onLockNow: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Two-tier Institutional Header (Zero crowding on compact phones)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "SwingPulse",
                        style = MaterialTheme.typography.headlineLarge.copy(letterSpacing = (-0.6).sp),
                        color = TextPrimary
                    )
                    MarketSwitcher(selected = market, onSelect = onSelectMarket)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(50.dp),
                        color = if (breadth.isLiveData) EmeraldPrimary.copy(alpha = 0.14f) else AmberCaution.copy(alpha = 0.12f),
                        border = BorderStroke(
                            1.dp,
                            if (breadth.isLiveData) EmeraldPrimary.copy(alpha = 0.4f) else AmberCaution.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (breadth.isLiveData) EmeraldBright else AmberCaution)
                            )
                            Text(
                                text = "${breadth.asOfLabel} • ${market.indexName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (breadth.isLiveData) EmeraldBright else AmberCaution,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onRefreshLive,
                            enabled = !isRefreshingLive,
                            modifier = Modifier.testTag("refresh_live_market_button")
                        ) {
                            if (isRefreshingLive) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = CyanSecondary)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh live market quotes",
                                    tint = CyanSecondary
                                )
                            }
                        }
                        IconButton(
                            onClick = onLockNow,
                            modifier = Modifier.testTag("lock_now_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Lock app",
                                tint = TextSecondary
                            )
                        }
                    }
                }
            }
        }

        if (!liveFeedError.isNullOrBlank()) {
            item {
                GlassCard(borderColor = AmberCaution.copy(alpha = 0.55f)) {
                    Text(liveFeedError, style = MaterialTheme.typography.bodySmall, color = AmberCaution)
                }
            }
        }

        // Hero Market Regime Banner with generated art
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, BorderHairline),
                color = SurfaceCard
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(R.drawable.hero_market_pulse_1797675759645),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(ObsidianBg.copy(alpha = 0.88f), ObsidianBg.copy(alpha = 0.45f))
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            RegimeBadge(regime = breadth.regime)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Market Strength Index",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = breadth.regime.guidance,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onGenerateBrief,
                                modifier = Modifier.testTag("generate_pulse_brief_button"),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VioletAccent.copy(alpha = 0.22f),
                                    contentColor = Color.White
                                ),
                                border = BorderStroke(1.dp, VioletAccent.copy(alpha = 0.55f)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, null, modifier = Modifier.size(16.dp), tint = VioletAccent)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("AI Pulse Brief", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        HealthRingGauge(score = breadth.healthScore, label = "HEALTH", size = 104.dp)
                    }
                }
            }
        }

        // AI Pulse Brief Stream Output
        item {
            AiOutputPanel(
                title = "Gemini Market Regime Brief",
                isLoading = briefState is AiTextState.Loading || briefState is AiTextState.Streaming,
                text = (briefState as? AiTextState.Streaming)?.text ?: (briefState as? AiTextState.Success)?.text,
                error = (briefState as? AiTextState.Error)?.message
            )
        }

        // Trader Quick Desk Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickDeskTile("Scan", Icons.Rounded.FilterAlt, EmeraldPrimary, onOpenScanTab, Modifier.weight(1f))
                QuickDeskTile("RRG", Icons.Rounded.DonutLarge, CyanSecondary, onOpenRrgTab, Modifier.weight(1f))
                QuickDeskTile(
                    if (unreadSignals > 0) "Alerts ($unreadSignals)" else "Alerts",
                    Icons.Rounded.NotificationsActive,
                    AmberCaution,
                    onOpenSignalsTab,
                    Modifier.weight(1f)
                )
                QuickDeskTile("Size", Icons.Rounded.Calculate, VioletAccent, onOpenCalcTab, Modifier.weight(1f))
            }
        }

        // Live Telegram Signal Alert Banner
        if (latestSignal != null) {
            item {
                GlassCard(
                    borderColor = EmeraldPrimary.copy(alpha = 0.4f),
                    onClick = onOpenSignalsTab,
                    modifier = Modifier.testTag("latest_signal_banner")
                ) {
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
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = if (unreadSignals > 0) "$unreadSignals Unread Signal Alert(s)" else "Latest Audited Signal",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldBright
                                )
                                Text(
                                    text = "${latestSignal.direction} ${latestSignal.symbol} • R:R ${Fmt.ratio(latestSignal.riskRewardRatio)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        VerdictBadge(verdict = latestSignal.verdict, score = latestSignal.auditScore)
                    }
                }
            }
        }

        // Benchmark Index Tickers with directional accent stripe
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(breadth.indices) { idx ->
                    val pos = idx.changePct >= 0
                    val accent = if (pos) EmeraldPrimary else CrimsonRisk
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier.width(156.dp)
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(accent)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = idx.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = Fmt.price(idx.value),
                                    style = MonoNumberStyle.copy(fontSize = 15.sp),
                                    color = TextPrimary,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = Fmt.pct(idx.changePct),
                                        style = MonoNumberStyle.copy(fontSize = 11.sp),
                                        color = if (pos) EmeraldBright else CrimsonRisk
                                    )
                                    Text(
                                        text = idx.trend,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Breadth Health Grid & Sparkline
        item {
            GlassCard {
                SectionHeader(
                    title = "Market Breadth",
                    subtitle = "20-session health score & moving average participation"
                )
                Spacer(modifier = Modifier.height(10.dp))
                BreadthSparkline(values = breadth.breadthHistory)
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        label = "> 10 EMA",
                        value = "${breadth.pctAbove10Ema}%",
                        valueColor = if (breadth.pctAbove10Ema >= 55) EmeraldBright else AmberCaution,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "> 20 EMA",
                        value = "${breadth.pctAbove20Ema}%",
                        valueColor = if (breadth.pctAbove20Ema >= 55) EmeraldBright else AmberCaution,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "> 50 EMA",
                        value = "${breadth.pctAbove50Ema}%",
                        valueColor = if (breadth.pctAbove50Ema >= 55) EmeraldBright else AmberCaution,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "> 200 EMA",
                        value = "${breadth.pctAbove200Ema}%",
                        valueColor = CyanSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        label = "ADV / DEC",
                        value = "${breadth.advances}/${breadth.declines}",
                        subtext = "Up4% ${breadth.up4PctToday} • Dn4% ${breadth.down4PctToday}",
                        valueColor = if (breadth.advances >= breadth.declines) EmeraldBright else CrimsonRisk,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        label = "52W H / L",
                        value = "${breadth.new52wHighs}/${breadth.new52wLows}",
                        subtext = "Dist Days: ${breadth.distributionDays}",
                        valueColor = if (breadth.distributionDays <= 3) EmeraldBright else AmberCaution,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Regime-Adjusted Setup Odds (GetMarketStrength style base-rate chips)
        item {
            val oddsList = remember(breadth.regime) {
                com.example.data.local.ProTradeDesk.setupOddsFor(breadth.regime)
            }
            GlassCard {
                SectionHeader(
                    title = "Setup Odds (${breadth.regime.label})",
                    subtitle = "EOD research base rates adjusted for current market regime"
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    oddsList.forEach { odd ->
                        val col = if (odd.winRatePct >= 50) EmeraldBright else if (odd.winRatePct >= 40) AmberCaution else CrimsonRisk
                        androidx.compose.material3.Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceElevated,
                            border = BorderStroke(1.dp, col.copy(alpha = 0.4f))
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(odd.setup, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    "${odd.winRatePct}% Win • ${"%.1f".format(odd.avgR)}R avg",
                                    style = MonoNumberStyle.copy(fontSize = 12.sp),
                                    color = col
                                )
                                Text(odd.note, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                        }
                    }
                }
            }
        }

        // Stan Weinstein Stage Distribution
        item {
            GlassCard {
                SectionHeader(
                    title = "Stage Analysis Breakdown",
                    subtitle = "Stan Weinstein universe distribution"
                )
                Spacer(modifier = Modifier.height(12.dp))
                StageDistributionBar(
                    s1 = breadth.stage1Pct,
                    s2 = breadth.stage2Pct,
                    s3 = breadth.stage3Pct,
                    s4 = breadth.stage4Pct
                )
            }
        }

        // Leading Sectors Preview
        item {
            SectionHeader(
                title = "Leading Sectors",
                subtitle = "Top momentum rotation into strength",
                trailing = {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onOpenRrgTab)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Open RRG", style = MaterialTheme.typography.labelLarge, color = CyanSecondary)
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = CyanSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(sectors.sortedByDescending { it.return1M }.take(5)) { sec ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier.width(172.dp).clickable(onClick = onOpenRrgTab)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            QuadrantBadge(sec.quadrant)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(sec.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1)
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "1M ${Fmt.pct(sec.return1M)}",
                                    style = MonoNumberStyle.copy(fontSize = 11.sp),
                                    color = if (sec.return1M >= 0) EmeraldBright else CrimsonRisk
                                )
                                Text(
                                    "B50 ${sec.breadthAbove50EmaPct}%",
                                    style = MonoNumberStyle.copy(fontSize = 11.sp),
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top RS Leaders Quick List
        item {
            SectionHeader(
                title = "Top SwingEdge Setups",
                subtitle = "Highest composite SEI & Relative Strength"
            )
        }
        items(leaders.take(4)) { stock ->
            val accent = if (stock.changePct >= 0) EmeraldPrimary else CrimsonRisk
            GlassCard(onClick = { onOpenStock(stock) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TickerAvatar(symbol = stock.symbol, accentColor = accent)
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stock.symbol, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                            RsRatingPill(stock.rsRating)
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            "${stock.sector} • ${stock.patterns.firstOrNull() ?: "Trend Watch"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            Fmt.price(stock.price, stock.market.currencySymbol),
                            style = MonoNumberStyle.copy(fontSize = 14.sp),
                            color = TextPrimary
                        )
                        ChangePill(changePct = stock.changePct)
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun QuickDeskTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderHairline)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(18.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
