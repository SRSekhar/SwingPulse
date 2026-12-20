package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.BacktestPoint
import com.example.data.model.Candle
import com.example.data.model.RrgQuadrant
import com.example.data.model.SectorRrgPoint
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CrimsonRisk
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VioletAccent
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

@Composable
fun HealthRingGauge(
    score: Int,
    label: String,
    size: Dp = 104.dp,
    accentOverride: Color? = null
) {
    val animatedSweep by animateFloatAsState(
        targetValue = (score.coerceIn(0, 100) / 100f) * 260f,
        animationSpec = tween(durationMillis = 700),
        label = "health_gauge"
    )
    val ringColor = accentOverride ?: when {
        score >= 68 -> EmeraldPrimary
        score >= 48 -> AmberCaution
        else -> CrimsonRisk
    }

    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 10.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(this.size.width - strokeWidth, this.size.height - strokeWidth)
            drawArc(
                color = SurfaceElevated,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(strokeWidth, cap = StrokeCap.Round)
            )
            drawArc(
                color = ringColor,
                startAngle = 140f,
                sweepAngle = animatedSweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(strokeWidth, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$score",
                style = MonoNumberStyle.copy(fontSize = 24.sp),
                color = TextPrimary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
fun BreadthSparkline(
    values: List<Float>,
    modifier: Modifier = Modifier,
    lineColor: Color = EmeraldPrimary
) {
    if (values.size < 2) return
    Canvas(modifier = modifier.fillMaxWidth().height(70.dp)) {
        val minVal = (values.minOrNull() ?: 0f) - 4f
        val maxVal = (values.maxOrNull() ?: 100f) + 4f
        val range = (maxVal - minVal).coerceAtLeast(1f)
        val dx = size.width / (values.size - 1)

        val linePath = Path()
        val fillPath = Path()
        values.forEachIndexed { i, v ->
            val x = i * dx
            val y = size.height - ((v - minVal) / range) * size.height
            if (i == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        // 50 threshold dashed line
        if (50f in minVal..maxVal) {
            val y50 = size.height - ((50f - minVal) / range) * size.height
            drawLine(
                color = BorderHairline,
                start = Offset(0f, y50),
                end = Offset(size.width, y50),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            )
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        val lastY = size.height - ((values.last() - minVal) / range) * size.height
        drawCircle(color = lineColor, radius = 4.dp.toPx(), center = Offset(size.width, lastY))
    }
}

@Composable
fun StageDistributionBar(s1: Int, s2: Int, s3: Int, s4: Int) {
    val total = (s1 + s2 + s3 + s4).coerceAtLeast(1).toFloat()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp)),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(Modifier.weight((s1 / total).coerceAtLeast(0.02f)).fillMaxSize().background(CyanSecondary))
            Box(Modifier.weight((s2 / total).coerceAtLeast(0.02f)).fillMaxSize().background(EmeraldPrimary))
            Box(Modifier.weight((s3 / total).coerceAtLeast(0.02f)).fillMaxSize().background(AmberCaution))
            Box(Modifier.weight((s4 / total).coerceAtLeast(0.02f)).fillMaxSize().background(CrimsonRisk))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            StageLegendDot("S1 Base", "$s1%", CyanSecondary)
            StageLegendDot("S2 Up", "$s2%", EmeraldPrimary)
            StageLegendDot("S3 Top", "$s3%", AmberCaution)
            StageLegendDot("S4 Down", "$s4%", CrimsonRisk)
        }
    }
}

@Composable
private fun StageLegendDot(label: String, pct: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(7.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Text(pct, style = MonoNumberStyle.copy(fontSize = 11.sp), color = TextPrimary)
        }
    }
}

enum class VwapAnchor(val label: String) {
    START("Start"),
    SWING_LOW("Swing Low"),
    BIG_VOL("High Vol"),
    LAST_20("20d"),
    LAST_10("10d");

    fun resolveIndex(candles: List<Candle>): Int {
        if (candles.isEmpty()) return 0
        return when (this) {
            START -> 0
            SWING_LOW -> candles.indices.minByOrNull { candles[it].low } ?: 0
            BIG_VOL -> candles.indices.maxByOrNull { candles[it].volume } ?: 0
            LAST_20 -> (candles.size - 20).coerceAtLeast(0)
            LAST_10 -> (candles.size - 10).coerceAtLeast(0)
        }.coerceIn(0, candles.lastIndex)
    }
}

@Composable
fun InteractiveStockChart(
    rawCandles: List<Candle>,
    useHeikinAshi: Boolean,
    showEmas: Boolean,
    showBollinger: Boolean,
    showVwap: Boolean,
    showZones: Boolean,
    showRsLine: Boolean,
    vwapAnchorIndex: Int = 0,
    modifier: Modifier = Modifier
) {
    if (rawCandles.size < 10) return
    val candles = if (useHeikinAshi) toHeikinAshi(rawCandles) else rawCandles
    val closes = candles.map { it.close }
    val ema10 = calcEma(closes, 10)
    val ema20 = calcEma(closes, 20)
    val bb = calcBollinger(closes, 15)
    val safeAnchor = vwapAnchorIndex.coerceIn(0, candles.lastIndex)
    val vwap = calcAnchoredVwap(candles, safeAnchor)

    Canvas(modifier = modifier.fillMaxWidth().height(230.dp)) {
        val priceHeight = size.height * 0.74f
        val volTop = priceHeight + 10.dp.toPx()
        val volHeight = size.height - volTop

        val allHigh = candles.maxOf { it.high }
        val allLow = candles.minOf { it.low }
        val pad = ((allHigh - allLow) * 0.08f).coerceAtLeast(1f)
        val minP = allLow - pad
        val maxP = allHigh + pad
        val pRange = (maxP - minP).coerceAtLeast(0.01f)
        val maxVol = candles.maxOf { it.volume }.coerceAtLeast(1f)

        val stepX = size.width / candles.size
        fun yPrice(p: Float): Float = priceHeight - ((p - minP) / pRange) * priceHeight

        // Horizontal gridlines
        repeat(4) { i ->
            val y = priceHeight * (i / 3f)
            drawLine(
                color = BorderHairline.copy(alpha = 0.45f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Automated Demand & Supply zones (SwingEdge feature)
        if (showZones) {
            val demandTop = yPrice(allLow + (allHigh - allLow) * 0.16f)
            val demandBot = yPrice(allLow)
            drawRect(
                color = EmeraldPrimary.copy(alpha = 0.11f),
                topLeft = Offset(0f, demandTop),
                size = Size(size.width, (demandBot - demandTop).coerceAtLeast(4f))
            )
            val supplyTop = yPrice(allHigh)
            val supplyBot = yPrice(allHigh - (allHigh - allLow) * 0.10f)
            drawRect(
                color = CrimsonRisk.copy(alpha = 0.10f),
                topLeft = Offset(0f, supplyTop),
                size = Size(size.width, (supplyBot - supplyTop).coerceAtLeast(4f))
            )
        }

        // Bollinger Bands
        if (showBollinger) {
            val upper = Path()
            val lower = Path()
            bb.forEachIndexed { i, (u, l) ->
                val x = i * stepX + stepX / 2f
                if (i == 0) {
                    upper.moveTo(x, yPrice(u))
                    lower.moveTo(x, yPrice(l))
                } else {
                    upper.lineTo(x, yPrice(u))
                    lower.lineTo(x, yPrice(l))
                }
            }
            drawPath(upper, VioletAccent.copy(alpha = 0.6f), style = Stroke(1.2.dp.toPx()))
            drawPath(lower, VioletAccent.copy(alpha = 0.6f), style = Stroke(1.2.dp.toPx()))
        }

        // Candlesticks + Volume
        val bodyWidth = (stepX * 0.58f).coerceAtLeast(2.5f)
        candles.forEachIndexed { i, c ->
            val cx = i * stepX + stepX / 2f
            val bull = c.close >= c.open
            val color = if (bull) EmeraldPrimary else CrimsonRisk

            drawLine(
                color = color,
                start = Offset(cx, yPrice(c.high)),
                end = Offset(cx, yPrice(c.low)),
                strokeWidth = 1.2.dp.toPx()
            )
            val top = yPrice(maxOf(c.open, c.close))
            val bot = yPrice(minOf(c.open, c.close))
            drawRoundRect(
                color = color,
                topLeft = Offset(cx - bodyWidth / 2f, top),
                size = Size(bodyWidth, (bot - top).coerceAtLeast(2f)),
                cornerRadius = CornerRadius(1.dp.toPx())
            )

            // Volume bar
            val vH = (c.volume / maxVol) * volHeight
            drawRect(
                color = color.copy(alpha = 0.45f),
                topLeft = Offset(cx - bodyWidth / 2f, size.height - vH),
                size = Size(bodyWidth, vH)
            )
        }

        // EMAs
        if (showEmas) {
            drawSeriesPath(ema10, stepX, ::yPrice, CyanSecondary, 1.5.dp.toPx())
            drawSeriesPath(ema20, stepX, ::yPrice, AmberCaution, 1.5.dp.toPx())
        }

        // Anchored VWAP (drawn from safeAnchor onward with anchor marker dot)
        if (showVwap) {
            val avwapPath = Path()
            for (i in safeAnchor..candles.lastIndex) {
                val x = i * stepX + stepX / 2f
                val y = yPrice(vwap[i])
                if (i == safeAnchor) avwapPath.moveTo(x, y) else avwapPath.lineTo(x, y)
            }
            drawPath(
                path = avwapPath,
                color = Color.White.copy(alpha = 0.88f),
                style = Stroke(
                    width = 1.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                )
            )
            val ax = safeAnchor * stepX + stepX / 2f
            val ay = yPrice(vwap[safeAnchor])
            drawCircle(color = CyanSecondary, radius = 4.dp.toPx(), center = Offset(ax, ay))
        }

        // Relative Strength Line overlaid (GetMarketStrength feature)
        if (showRsLine) {
            val rsRaw = candles.map { it.close / it.benchmarkClose.coerceAtLeast(0.01f) }
            val rMin = rsRaw.minOrNull() ?: 0f
            val rMax = rsRaw.maxOrNull() ?: 1f
            val rSpan = (rMax - rMin).coerceAtLeast(0.001f)
            val rsPath = Path()
            rsRaw.forEachIndexed { i, r ->
                val x = i * stepX + stepX / 2f
                val y = priceHeight * 0.1f + (1f - (r - rMin) / rSpan) * (priceHeight * 0.78f)
                if (i == 0) rsPath.moveTo(x, y) else rsPath.lineTo(x, y)
            }
            drawPath(
                path = rsPath,
                color = VioletAccent,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSeriesPath(
    series: List<Float>,
    stepX: Float,
    yMap: (Float) -> Float,
    color: Color,
    strokePx: Float,
    dashed: Boolean = false
) {
    val p = Path()
    series.forEachIndexed { i, v ->
        val x = i * stepX + stepX / 2f
        val y = yMap(v)
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    drawPath(
        path = p,
        color = color,
        style = Stroke(
            width = strokePx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null
        )
    )
}

private fun toHeikinAshi(candles: List<Candle>): List<Candle> {
    val out = mutableListOf<Candle>()
    var prevOpen = (candles.first().open + candles.first().close) / 2f
    var prevClose = prevOpen
    candles.forEach { c ->
        val haClose = (c.open + c.high + c.low + c.close) / 4f
        val haOpen = (prevOpen + prevClose) / 2f
        val haHigh = maxOf(c.high, haOpen, haClose)
        val haLow = minOf(c.low, haOpen, haClose)
        out.add(c.copy(open = haOpen, high = haHigh, low = haLow, close = haClose))
        prevOpen = haOpen
        prevClose = haClose
    }
    return out
}

private fun calcEma(values: List<Float>, period: Int): List<Float> {
    val k = 2f / (period + 1)
    var ema = values.firstOrNull() ?: 0f
    return values.map { v ->
        ema = v * k + ema * (1f - k)
        ema
    }
}

private fun calcBollinger(values: List<Float>, period: Int): List<Pair<Float, Float>> {
    return values.indices.map { i ->
        val start = (i - period + 1).coerceAtLeast(0)
        val slice = values.subList(start, i + 1)
        val mean = slice.average().toFloat()
        val variance = slice.map { (it - mean) * (it - mean) }.average().toFloat()
        val std = sqrt(variance)
        (mean + 2f * std) to (mean - 2f * std)
    }
}

private fun calcAnchoredVwap(candles: List<Candle>, anchorIndex: Int = 0): List<Float> {
    var cumPV = 0f
    var cumV = 0f
    val out = MutableList(candles.size) { 0f }
    for (i in candles.indices) {
        val c = candles[i]
        val typical = (c.high + c.low + c.close) / 3f
        if (i < anchorIndex) {
            out[i] = typical
        } else {
            cumPV += typical * c.volume
            cumV += c.volume
            out[i] = if (cumV > 0f) cumPV / cumV else typical
        }
    }
    return out
}

@Composable
fun RrgQuadrantChart(
    sectors: List<SectorRrgPoint>,
    selectedSectorName: String?,
    onSelectSector: (SectorRrgPoint) -> Unit,
    modifier: Modifier = Modifier
) {
    val minX = 94f
    val maxX = 106f
    val minY = 95.5f
    val maxY = 104.5f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(290.dp)
            .clip(RoundedCornerShape(14.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(sectors) {
                    detectTapGestures { tap ->
                        var nearest: SectorRrgPoint? = null
                        var bestDist = 42.dp.toPx()
                        sectors.forEach { s ->
                            val x = ((s.rsRatio - minX) / (maxX - minX)) * size.width
                            val y = size.height - ((s.rsMomentum - minY) / (maxY - minY)) * size.height
                            val d = hypot(tap.x - x, tap.y - y)
                            if (d < bestDist) {
                                bestDist = d
                                nearest = s
                            }
                        }
                        nearest?.let(onSelectSector)
                    }
                }
        ) {
            val midX = ((100f - minX) / (maxX - minX)) * size.width
            val midY = size.height - ((100f - minY) / (maxY - minY)) * size.height

            // Quadrant background tints
            drawRect(EmeraldPrimary.copy(alpha = 0.09f), Offset(midX, 0f), Size(size.width - midX, midY))
            drawRect(CyanSecondary.copy(alpha = 0.08f), Offset(0f, 0f), Size(midX, midY))
            drawRect(AmberCaution.copy(alpha = 0.08f), Offset(midX, midY), Size(size.width - midX, size.height - midY))
            drawRect(CrimsonRisk.copy(alpha = 0.08f), Offset(0f, midY), Size(midX, size.height - midY))

            // Crosshair axes at (100, 100)
            drawLine(BorderHairline, Offset(midX, 0f), Offset(midX, size.height), strokeWidth = 1.4.dp.toPx())
            drawLine(BorderHairline, Offset(0f, midY), Offset(size.width, midY), strokeWidth = 1.4.dp.toPx())

            // Trails + sector dots
            sectors.forEach { s ->
                val isSelected = s.name == selectedSectorName
                val color = quadrantColor(s.quadrant)
                val alpha = if (selectedSectorName == null || isSelected) 1f else 0.35f

                if (s.trail.size >= 2) {
                    val path = Path()
                    s.trail.forEachIndexed { i, pt ->
                        val x = ((pt.rsRatio - minX) / (maxX - minX)) * size.width
                        val y = size.height - ((pt.rsMomentum - minY) / (maxY - minY)) * size.height
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        drawCircle(
                            color = color.copy(alpha = alpha * (0.25f + i * 0.15f)),
                            radius = if (isSelected) 3.5.dp.toPx() else 2.dp.toPx(),
                            center = Offset(x, y)
                        )
                    }
                    drawPath(
                        path = path,
                        color = color.copy(alpha = alpha * 0.75f),
                        style = Stroke(width = if (isSelected) 2.5.dp.toPx() else 1.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                val cx = ((s.rsRatio - minX) / (maxX - minX)) * size.width
                val cy = size.height - ((s.rsMomentum - minY) / (maxY - minY)) * size.height
                if (isSelected) {
                    drawCircle(color.copy(alpha = 0.25f), radius = 14.dp.toPx(), center = Offset(cx, cy))
                }
                drawCircle(color.copy(alpha = alpha), radius = if (isSelected) 7.5.dp.toPx() else 5.5.dp.toPx(), center = Offset(cx, cy))
                drawCircle(Color(0xFF0A101D).copy(alpha = alpha), radius = 2.dp.toPx(), center = Offset(cx, cy))
            }
        }

        // Corner quadrant labels
        Text(
            "IMPROVING",
            style = MaterialTheme.typography.labelSmall,
            color = quadrantColor(RrgQuadrant.IMPROVING),
            modifier = Modifier.align(Alignment.TopStart).size(width = 100.dp, height = 24.dp)
                .then(Modifier.background(Color.Transparent))
        )
        Text(
            "LEADING",
            style = MaterialTheme.typography.labelSmall,
            color = quadrantColor(RrgQuadrant.LEADING),
            modifier = Modifier.align(Alignment.TopEnd)
        )
        Text(
            "LAGGING",
            style = MaterialTheme.typography.labelSmall,
            color = quadrantColor(RrgQuadrant.LAGGING),
            modifier = Modifier.align(Alignment.BottomStart)
        )
        Text(
            "WEAKENING",
            style = MaterialTheme.typography.labelSmall,
            color = quadrantColor(RrgQuadrant.WEAKENING),
            modifier = Modifier.align(Alignment.BottomEnd)
        )
    }
}

@Composable
fun ComparisonNormalizedChart(
    leftLabel: String,
    leftCandles: List<Candle>,
    rightLabel: String,
    rightCandles: List<Candle>,
    modifier: Modifier = Modifier
) {
    if (leftCandles.isEmpty() || rightCandles.isEmpty()) return
    val leftBase = leftCandles.first().close.coerceAtLeast(0.01f)
    val rightBase = rightCandles.first().close.coerceAtLeast(0.01f)
    val leftNorm = leftCandles.map { (it.close / leftBase) * 100f }
    val rightNorm = rightCandles.map { (it.close / rightBase) * 100f }
    val minV = minOf(leftNorm.minOrNull() ?: 90f, rightNorm.minOrNull() ?: 90f) - 2f
    val maxV = maxOf(leftNorm.maxOrNull() ?: 110f, rightNorm.maxOrNull() ?: 110f) + 2f
    val range = (maxV - minV).coerceAtLeast(1f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(EmeraldPrimary))
                Text(leftLabel, style = MaterialTheme.typography.labelMedium, color = EmeraldPrimary)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(CyanSecondary))
                Text(rightLabel, style = MaterialTheme.typography.labelMedium, color = CyanSecondary)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(160.dp)) {
            val y100 = size.height - ((100f - minV) / range) * size.height
            drawLine(
                BorderHairline,
                Offset(0f, y100),
                Offset(size.width, y100),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            )
            val dxL = size.width / (leftNorm.size - 1).coerceAtLeast(1)
            val dxR = size.width / (rightNorm.size - 1).coerceAtLeast(1)
            drawSeriesPath(leftNorm, dxL, { v -> size.height - ((v - minV) / range) * size.height }, EmeraldPrimary, 2.5.dp.toPx())
            drawSeriesPath(rightNorm, dxR, { v -> size.height - ((v - minV) / range) * size.height }, CyanSecondary, 2.5.dp.toPx())
        }
    }
}

@Composable
fun EquityCurveChart(
    points: List<BacktestPoint>,
    modifier: Modifier = Modifier
) {
    if (points.size < 2) return
    val vals = points.map { it.equityValue }
    val minV = (vals.minOrNull() ?: 90f) * 0.96f
    val maxV = (vals.maxOrNull() ?: 110f) * 1.03f
    val range = (maxV - minV).coerceAtLeast(1f)
    val isPositive = vals.last() >= vals.first()
    val strokeColor = if (isPositive) EmeraldPrimary else CrimsonRisk

    Canvas(modifier = modifier.fillMaxWidth().height(170.dp)) {
        val dx = size.width / (vals.size - 1)
        val linePath = Path()
        val fillPath = Path()
        vals.forEachIndexed { i, v ->
            val x = i * dx
            val y = size.height - ((v - minV) / range) * size.height
            if (i == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()

        val yBase = size.height - ((100f - minV) / range) * size.height
        if (abs(yBase) in 0f..size.height) {
            drawLine(
                BorderHairline,
                Offset(0f, yBase),
                Offset(size.width, yBase),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            )
        }
        drawPath(
            fillPath,
            Brush.verticalGradient(listOf(strokeColor.copy(alpha = 0.28f), Color.Transparent))
        )
        drawPath(linePath, strokeColor, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
