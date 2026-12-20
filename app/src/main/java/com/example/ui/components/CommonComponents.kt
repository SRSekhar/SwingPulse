package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AuditVerdict
import com.example.data.model.MarketRegime
import com.example.data.model.MarketUniverse
import com.example.data.model.RrgQuadrant
import com.example.data.model.StockStage
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.AmberDim
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanDim
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceCardTop
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletAccent
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Fmt {
    private val numFmt = DecimalFormat("#,##0.00")
    private val intFmt = DecimalFormat("#,##0")
    private val timeFmt = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())

    fun price(value: Double, currency: String = ""): String = "$currency${numFmt.format(value)}"
    fun money(value: Double, currency: String = ""): String = "$currency${intFmt.format(value)}"
    fun pct(value: Double): String = "${if (value >= 0) "+" else ""}${"%.2f".format(value)}%"
    fun ratio(value: Double): String = "${"%.2f".format(value)}:1"
    fun timestamp(millis: Long): String = timeFmt.format(Date(millis))
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = BorderHairline,
    backgroundColor: Color = SurfaceCard,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val surfaceBrush = if (backgroundColor == SurfaceCard) {
        Brush.verticalGradient(listOf(SurfaceCardTop, SurfaceCard))
    } else {
        Brush.verticalGradient(listOf(backgroundColor, backgroundColor))
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .background(surfaceBrush)
                .padding(14.dp),
            content = content
        )
    }
}

@Composable
fun TickerAvatar(
    symbol: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val initials = symbol.take(2).uppercase()
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                Brush.linearGradient(
                    listOf(accentColor.copy(alpha = 0.24f), SurfaceElevated)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            style = MonoNumberStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
            color = accentColor
        )
    }
}

@Composable
fun ChangePill(
    changePct: Double,
    modifier: Modifier = Modifier
) {
    val pos = changePct >= 0
    val fg = if (pos) EmeraldBright else CrimsonRisk
    val bg = if (pos) EmeraldDim.copy(alpha = 0.9f) else CrimsonDim.copy(alpha = 0.9f)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = Fmt.pct(changePct),
            style = MonoNumberStyle.copy(fontSize = 11.sp),
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun MarketSwitcher(
    selected: MarketUniverse,
    onSelect: (MarketUniverse) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderHairline)
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MarketUniverse.entries.forEach { market ->
                val isSelected = market == selected
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .height(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isSelected) EmeraldPrimary else Color.Transparent)
                        .clickable { onSelect(market) }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (market == MarketUniverse.NSE) "NSE" else "US",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun RsRatingPill(rsRating: Int, modifier: Modifier = Modifier) {
    val (bg, fg) = when {
        rsRating >= 85 -> EmeraldDim to EmeraldBright
        rsRating >= 70 -> CyanDim to CyanSecondary
        rsRating >= 50 -> AmberDim to AmberCaution
        else -> CrimsonDim to CrimsonRisk
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "RS $rsRating",
            style = MonoNumberStyle.copy(fontSize = 10.sp),
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun StageBadge(stage: StockStage, modifier: Modifier = Modifier) {
    val color = when (stage) {
        StockStage.STAGE_2 -> EmeraldBright
        StockStage.STAGE_1 -> CyanSecondary
        StockStage.STAGE_3 -> AmberCaution
        StockStage.STAGE_4 -> CrimsonRisk
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${stage.code} • ${stage.label}",
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1
        )
    }
}

@Composable
fun QuadrantBadge(quadrant: RrgQuadrant) {
    val color = quadrantColor(quadrant)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = quadrant.label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

fun quadrantColor(quadrant: RrgQuadrant): Color = when (quadrant) {
    RrgQuadrant.LEADING -> EmeraldPrimary
    RrgQuadrant.WEAKENING -> AmberCaution
    RrgQuadrant.LAGGING -> CrimsonRisk
    RrgQuadrant.IMPROVING -> CyanSecondary
}

@Composable
fun VerdictBadge(verdict: String, score: Int? = null) {
    val (color, bg, label) = when (verdict.uppercase()) {
        AuditVerdict.PASS.name -> Triple(EmeraldBright, EmeraldDim, "PASS")
        AuditVerdict.CAUTION.name -> Triple(AmberCaution, AmberDim, "CAUTION")
        else -> Triple(CrimsonRisk, CrimsonDim, "REJECT")
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = if (score != null) "$label $score" else label,
            style = MonoNumberStyle.copy(fontSize = 10.sp),
            color = color
        )
    }
}

@Composable
fun RegimeBadge(regime: MarketRegime) {
    val color = when (regime) {
        MarketRegime.RISK_ON -> EmeraldBright
        MarketRegime.CAUTION -> AmberCaution
        MarketRegime.RISK_OFF -> CrimsonRisk
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50.dp))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = regime.label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun SmallPatternChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(SurfaceElevated)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = CyanSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    subtext: String? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(13.dp),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderHairline.copy(alpha = 0.8f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.6.sp),
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MonoNumberStyle.copy(fontSize = 15.sp),
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtext.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtext,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ScorePillarBar(label: String, score: Int) {
    val barColor = when {
        score >= 85 -> EmeraldPrimary
        score >= 65 -> CyanSecondary
        score >= 50 -> AmberCaution
        else -> CrimsonRisk
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Text(
                "$score/100",
                style = MonoNumberStyle.copy(fontSize = 11.sp),
                color = barColor
            )
        }
        Spacer(modifier = Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(SurfaceElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((score / 100f).coerceIn(0.03f, 1f))
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        Brush.horizontalGradient(listOf(barColor.copy(alpha = 0.7f), barColor))
                    )
            )
        }
    }
}

@Composable
fun AiOutputPanel(
    title: String,
    isLoading: Boolean,
    text: String?,
    error: String?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = isLoading || !text.isNullOrBlank() || !error.isNullOrBlank()) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = if (!error.isNullOrBlank()) CrimsonDim.copy(alpha = 0.45f) else VioletAccent.copy(alpha = 0.09f),
            border = BorderStroke(
                1.dp,
                if (!error.isNullOrBlank()) CrimsonRisk.copy(alpha = 0.5f) else VioletAccent.copy(alpha = 0.38f)
            )
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        imageVector = if (!error.isNullOrBlank()) Icons.Rounded.ErrorOutline else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (!error.isNullOrBlank()) CrimsonRisk else VioletAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (!error.isNullOrBlank()) CrimsonRisk else VioletAccent
                    )
                    if (isLoading) {
                        Spacer(modifier = Modifier.width(6.dp))
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = VioletAccent
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                when {
                    !error.isNullOrBlank() -> Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    !text.isNullOrBlank() -> Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    isLoading -> Text(
                        text = "Analyzing live market structure...",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.linearGradient(listOf(SurfaceElevated, SurfaceCard))
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
    }
}
