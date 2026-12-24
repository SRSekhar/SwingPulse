package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.FnoBias
import com.example.data.local.FnoCatalog
import com.example.data.local.FnoPayoffPoint
import com.example.data.local.FnoStrategy
import com.example.data.model.MarketUniverse
import com.example.data.model.RiskProfile
import com.example.ui.components.Fmt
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
import kotlin.math.abs

@Composable
fun FnoDeskTab(
    market: MarketUniverse,
    profile: RiskProfile,
    snapshots: List<com.example.data.local.FnoSnapshot> = emptyList(),
    isLoading: Boolean = false,
    errorMessage: String? = null,
    onRefresh: () -> Unit = {},
    onEnsureLoaded: () -> Unit = {}
) {
    LaunchedEffect(market) {
        onEnsureLoaded()
    }

    if (snapshots.isEmpty()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("fno_desk_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                GlassCard(borderColor = if (errorMessage != null) CrimsonRisk.copy(alpha = 0.5f) else BorderHairline) {
                    Text(
                        if (errorMessage != null && !isLoading) "F&O Data Unavailable" else "F&O Positioning",
                        style = MaterialTheme.typography.titleLarge,
                        color = if (errorMessage != null && !isLoading) CrimsonRisk else TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    if (isLoading) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.height(20.dp).width(20.dp),
                                strokeWidth = 2.dp,
                                color = CyanSecondary
                            )
                            Text(
                                "Fetching live option chain from NSE public endpoint...",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    } else {
                        Text(
                            errorMessage
                                ?: "Live option chain has not loaded yet. No hardcoded demo figures are shown.",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (errorMessage != null) AmberCaution else TextSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        androidx.compose.material3.Button(
                            onClick = onRefresh,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("fno_retry_button"),
                            shape = RoundedCornerShape(10.dp),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = CyanSecondary,
                                contentColor = Color(0xFF0A101D)
                            )
                        ) {
                            Text("Fetch Live Option Chain", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        return
    }

    var selectedSymbol by remember(market, snapshots) { mutableStateOf(snapshots.first().symbol) }
    val snap = snapshots.firstOrNull { it.symbol == selectedSymbol } ?: snapshots.first()
    val atmRow = remember(snap) { snap.strikes.firstOrNull { it.isAtm } ?: snap.strikes[snap.strikes.size / 2] }
    val isStale = remember(snap.fetchedAtMillis, snap.isLiveData) {
        snap.isLiveData && snap.fetchedAtMillis > 0L &&
            (System.currentTimeMillis() - snap.fetchedAtMillis) > 5L * 60L * 1000L
    }
    val showLiveGreen = snap.isLiveData && !isStale && errorMessage == null

    var strategy by remember { mutableStateOf(FnoStrategy.BUY_CALL) }
    var lotsText by remember { mutableStateOf("1") }
    var strikeText by remember { mutableStateOf(atmRow.strike.toInt().toString()) }
    var premiumText by remember { mutableStateOf(atmRow.callLtp.toInt().toString()) }
    var slPctText by remember { mutableStateOf("30") }

    LaunchedEffect(snap.symbol, strategy) {
        strikeText = "%.0f".format(atmRow.strike)
        premiumText = "%.1f".format(
            if (strategy == FnoStrategy.BUY_PUT || strategy == FnoStrategy.BEAR_PUT_SPREAD) atmRow.putLtp else atmRow.callLtp
        )
        slPctText = if (strategy.isDefinedRisk) "30" else "1.5"
    }

    val currency = market.currencySymbol
    val lots = lotsText.toIntOrNull()?.coerceIn(1, 100) ?: 1
    val strike = strikeText.toDoubleOrNull() ?: atmRow.strike
    val premium = premiumText.toDoubleOrNull()?.coerceAtLeast(0.5) ?: atmRow.callLtp
    val slPct = slPctText.toDoubleOrNull() ?: if (strategy.isDefinedRisk) 30.0 else 1.5

    val payoff = remember(strategy, snap.spotPrice, strike, premium, lots, snap.lotSize, slPct, currency) {
        FnoCatalog.calculatePayoff(
            strategy = strategy,
            spot = snap.spotPrice,
            strike = strike,
            premium = premium,
            lots = lots,
            lotSize = snap.lotSize,
            stopLossPct = slPct,
            currency = currency
        )
    }

    val riskBudget = profile.accountCapital * (profile.maxRiskPctPerTrade / 100.0)
    val overRisk = payoff.riskAmountAtStop > riskBudget
    val maxOi = remember(snap) {
        snap.strikes.maxOfOrNull { maxOf(it.callOiLakhs, it.putOiLakhs) }?.coerceAtLeast(1f) ?: 1f
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("fno_desk_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!errorMessage.isNullOrBlank() || isStale) {
            item {
                val bannerText = when {
                    !errorMessage.isNullOrBlank() -> errorMessage
                    else -> "Snapshot is over 5 min old — tap refresh (↻) to avoid acting on stale option premiums during market hours."
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CrimsonDim.copy(alpha = 0.28f),
                    border = BorderStroke(1.dp, AmberCaution.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth().testTag("fno_stale_or_error_banner")
                ) {
                    Text(
                        bannerText,
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberCaution,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        // 1. Clean Instrument Selector + Positioning Summary
        item {
            GlassCard(
                borderColor = when (snap.bias) {
                    FnoBias.BULLISH -> EmeraldPrimary.copy(alpha = 0.45f)
                    FnoBias.NEUTRAL -> CyanSecondary.copy(alpha = 0.45f)
                    FnoBias.BEARISH -> CrimsonRisk.copy(alpha = 0.45f)
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("F&O Positioning", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                        Text(
                            "${snap.expiryLabel} • Lot ${snap.lotSize} • ${snap.buildupLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (showLiveGreen) EmeraldDim else SurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (showLiveGreen) EmeraldPrimary.copy(alpha = 0.55f) else AmberCaution.copy(alpha = 0.55f)
                            )
                        ) {
                            Text(
                                if (isStale) "STALE • ${snap.asOfLabel.removePrefix("LIVE NSE • ").removePrefix("FYERS LIVE • ")}" else snap.asOfLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (showLiveGreen) EmeraldBright else AmberCaution,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        androidx.compose.material3.TextButton(
                            onClick = onRefresh,
                            enabled = !isLoading,
                            modifier = Modifier.testTag("fno_refresh_button")
                        ) {
                            Text(if (isLoading) "..." else "↻", color = CyanSecondary)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    snapshots.forEach { item ->
                        FilterChip(
                            selected = item.symbol == snap.symbol,
                            onClick = { selectedSymbol = item.symbol },
                            label = { Text(item.symbol, style = MonoNumberStyle.copy(fontWeight = FontWeight.SemiBold)) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceElevated,
                                labelColor = TextSecondary,
                                selectedContainerColor = EmeraldDim,
                                selectedLabelColor = EmeraldBright
                            ),
                            modifier = Modifier.testTag("fno_symbol_${item.symbol.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                val biasColor = when (snap.bias) {
                    FnoBias.BULLISH -> EmeraldBright
                    FnoBias.NEUTRAL -> CyanSecondary
                    FnoBias.BEARISH -> CrimsonRisk
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("PCR", "%.2f".format(snap.pcr), biasColor, snap.bias.label, Modifier.weight(1f))
                    MetricTile("MAX PAIN", Fmt.price(snap.maxPain, currency), TextPrimary, "Spot ${Fmt.price(snap.spotPrice, currency)}", Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("PUT SUPPORT", Fmt.price(snap.putWall, currency), EmeraldBright, "Max Put OI", Modifier.weight(1f))
                    MetricTile("CALL RESIST.", Fmt.price(snap.callWall, currency), CrimsonRisk, "IV Rank ${snap.ivRank}%", Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                val apex = remember(snap) { com.example.data.local.ApexOptionsEngine.analyze(snap) }
                val apexColor = when {
                    apex.isBullish -> EmeraldBright
                    apex.isBearish -> CrimsonRisk
                    else -> CyanSecondary
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = SurfaceElevated,
                    border = BorderStroke(1.dp, apexColor.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().testTag("fno_apex_card")
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "APEX Options Edge • ${apex.regime.shortLabel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = apexColor,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "OPI ${if (apex.opiScore >= 0) "+${apex.opiScore}" else "${apex.opiScore}"} • ${apex.convictionScore}/100",
                                style = MonoNumberStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                color = apexColor
                            )
                        }
                        Text(
                            "W-PCR ${"%.2f".format(apex.weightedPcr)} • Skew ${"%+.1f".format(apex.ivSkewPct)}pp • Exp Move ±${"%.1f".format(apex.expectedMovePct)}% • EME ${"%.2f".format(apex.headroomRatio)}x",
                            style = MonoNumberStyle.copy(fontSize = 10.sp),
                            color = TextSecondary
                        )
                        Text(
                            "Best structure: ${apex.recommendedStrategy.label}${if (apex.isActionable) " (Actionable)" else " (Wait for breakout)"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                val expiryWarn = remember(snap) {
                    com.example.data.local.TradeCostsAndEvents.fnoExpiryGuard(snap.symbol, snap.expiryLabel, snap.ivRank)
                }
                val warnCol = when (expiryWarn.level) {
                    com.example.data.local.EventRiskLevel.HIGH -> CrimsonRisk
                    com.example.data.local.EventRiskLevel.CAUTION -> AmberCaution
                    com.example.data.local.EventRiskLevel.CLEAR -> EmeraldBright
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = warnCol.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, warnCol.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("${expiryWarn.sourceBadge} • ${expiryWarn.title}", style = MaterialTheme.typography.labelSmall, color = warnCol, fontWeight = FontWeight.Bold)
                        Text(expiryWarn.detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                }
            }
        }

        // 2. Clean Visual Option Chain OI Heatmap
        item {
            GlassCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Simple OI Walls", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text("Call OI vs Put OI (Lakhs)", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                    Text("CALL OI (Resist)", style = MaterialTheme.typography.labelSmall, color = CrimsonRisk, modifier = Modifier.weight(1f))
                    Text("STRIKE", style = MaterialTheme.typography.labelSmall, color = TextMuted, textAlign = TextAlign.Center, modifier = Modifier.width(84.dp))
                    Text("PUT OI (Support)", style = MaterialTheme.typography.labelSmall, color = EmeraldBright, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                }
                snap.strikes.forEach { row ->
                    val callFrac = (row.callOiLakhs / maxOi).coerceIn(0.05f, 1f)
                    val putFrac = (row.putOiLakhs / maxOi).coerceIn(0.05f, 1f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (row.isAtm) CyanDim.copy(alpha = 0.55f) else Color.Transparent)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(callFrac)
                                    .height(14.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(CrimsonRisk.copy(alpha = 0.72f))
                            )
                            Text(
                                "%.1f".format(row.callOiLakhs),
                                style = MonoNumberStyle.copy(fontSize = 10.sp),
                                color = TextPrimary,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.width(84.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "%.0f".format(row.strike),
                                style = MonoNumberStyle.copy(fontSize = 12.sp, fontWeight = if (row.isAtm) FontWeight.Bold else FontWeight.Medium),
                                color = if (row.isAtm) CyanSecondary else TextPrimary
                            )
                            if (row.isAtm) {
                                Text("ATM", style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = CyanSecondary)
                            }
                        }
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(putFrac)
                                    .height(14.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(EmeraldPrimary.copy(alpha = 0.72f))
                            )
                            Text(
                                "%.1f".format(row.putOiLakhs),
                                style = MonoNumberStyle.copy(fontSize = 10.sp),
                                color = TextPrimary,
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // 3. Simple F&O Strategy Payoff & Risk Planner
        item {
            GlassCard {
                Text("Payoff & Risk Planner", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(strategy.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FnoStrategy.entries.forEach { st ->
                        FilterChip(
                            selected = strategy == st,
                            onClick = { strategy = st },
                            label = { Text(st.label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceElevated,
                                labelColor = TextSecondary,
                                selectedContainerColor = CyanDim,
                                selectedLabelColor = CyanSecondary
                            ),
                            modifier = Modifier.testTag("fno_strat_${st.name.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FnoInput("Strike", strikeText, { strikeText = it }, Modifier.weight(1f))
                    FnoInput(if (strategy.isDefinedRisk) "Premium" else "Entry", premiumText, { premiumText = it }, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FnoInput("Lots (×${snap.lotSize})", lotsText, { lotsText = it }, Modifier.weight(1f))
                    FnoInput(if (strategy.isDefinedRisk) "SL % on Prem" else "SL % on Spot", slPctText, { slPctText = it }, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(12.dp))
                FnoPayoffChart(points = payoff.points, spot = snap.spotPrice.toFloat())
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        if (strategy.isDefinedRisk) "CAPITAL NEEDED" else "EST. MARGIN",
                        Fmt.money(payoff.capitalOrMargin, currency),
                        TextPrimary,
                        "${lots * snap.lotSize} qty",
                        Modifier.weight(1f)
                    )
                    MetricTile("BREAKEVEN", Fmt.price(payoff.breakeven, currency), CyanSecondary, "At expiry", Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("MAX LOSS", payoff.maxLossLabel, CrimsonRisk, null, Modifier.weight(1f))
                    MetricTile("MAX PROFIT", payoff.maxProfitLabel, EmeraldBright, null, Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                val fnoCostMode = if (strategy.isDefinedRisk) com.example.data.local.TradeCostMode.FNO_OPTIONS else com.example.data.local.TradeCostMode.FNO_FUTURES
                val fnoCharges = remember(strategy, snap.spotPrice, premium, lots, snap.lotSize) {
                    val refEntry = if (strategy.isDefinedRisk) premium else snap.spotPrice
                    com.example.data.local.TradeCostsAndEvents.estimateRoundTripCosts(
                        entryPrice = refEntry,
                        targetPrice = refEntry * 1.1,
                        stopPrice = refEntry * 0.9,
                        qty = lots * snap.lotSize,
                        mode = fnoCostMode
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Est. Statutory Charges (${fnoCostMode.label})", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text(
                        "~${Fmt.money(fnoCharges.totalCharges, currency)} (Brok + STT + GST)",
                        style = MonoNumberStyle.copy(fontSize = 11.sp),
                        color = AmberCaution
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (overRisk) CrimsonDim else EmeraldDim,
                    border = BorderStroke(1.dp, (if (overRisk) CrimsonRisk else EmeraldPrimary).copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (overRisk) {
                            "Risk at SL (${Fmt.money(payoff.riskAmountAtStop, currency)}) exceeds your ${"%.1f".format(profile.maxRiskPctPerTrade)}% trade limit (${Fmt.money(riskBudget, currency)}). Reduce lots."
                        } else {
                            "Risk at SL (${Fmt.money(payoff.riskAmountAtStop, currency)}) is within your ${"%.1f".format(profile.maxRiskPctPerTrade)}% per-trade limit (${Fmt.money(riskBudget, currency)})."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (overRisk) CrimsonRisk else EmeraldBright,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun FnoInput(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = MonoNumberStyle.copy(color = TextPrimary),
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = EmeraldPrimary,
            unfocusedBorderColor = BorderHairline,
            focusedContainerColor = SurfaceElevated,
            unfocusedContainerColor = SurfaceElevated,
            focusedLabelColor = EmeraldBright,
            unfocusedLabelColor = TextMuted
        ),
        modifier = modifier
    )
}

@Composable
private fun FnoPayoffChart(points: List<FnoPayoffPoint>, spot: Float) {
    if (points.size < 2) return
    val minX = points.minOf { it.underlying }
    val maxX = points.maxOf { it.underlying }
    val maxAbsY = points.maxOf { abs(it.pnl) }.coerceAtLeast(1f)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(130.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceElevated)
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        val w = size.width
        val h = size.height
        val zeroY = h / 2f
        val xRange = (maxX - minX).coerceAtLeast(1f)
        fun px(x: Float) = ((x - minX) / xRange) * w
        fun py(y: Float) = zeroY - (y / (maxAbsY * 1.15f)) * (h / 2f)

        // Zero P&L baseline
        drawLine(Color(0xFF475569), Offset(0f, zeroY), Offset(w, zeroY), strokeWidth = 2f)
        // Current spot vertical marker
        val spotX = px(spot)
        drawLine(CyanSecondary.copy(alpha = 0.65f), Offset(spotX, 0f), Offset(spotX, h), strokeWidth = 2f)

        // Payoff curve segments colored green above zero, red below zero
        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val col = if ((a.pnl + b.pnl) >= 0f) EmeraldBright else CrimsonRisk
            val seg = Path().apply {
                moveTo(px(a.underlying), py(a.pnl))
                lineTo(px(b.underlying), py(b.pnl))
            }
            drawPath(seg, color = col, style = Stroke(width = 5f))
        }
    }
}
