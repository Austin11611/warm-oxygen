package com.warmoxygen.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.warmoxygen.app.domain.CurveMetric
import com.warmoxygen.app.domain.CurveRange
import com.warmoxygen.app.domain.DailyOxygenSummary
import com.warmoxygen.app.ui.theme.WarmTheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Editorial Dual-Curve Trend Chart supporting both SpO2 (%) and Heart Rate (bpm),
 * uneven daily multi-readings, and medication-adjustment milestone markers.
 */
@Composable
fun OxygenCurveChartCard(
    summaries: List<DailyOxygenSummary>,
    selectedRange: CurveRange,
    selectedMetric: CurveMetric = CurveMetric.SPO2,
    onSelectRange: (CurveRange) -> Unit,
    onSelectMetric: (CurveMetric) -> Unit = {},
    onShareCurvesImage: (() -> Unit)? = null,
    onSaveCurvesImage: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = WarmTheme.colors
    val isPulse = selectedMetric == CurveMetric.PULSE

    var selectedIdx by remember(summaries.size, selectedRange, selectedMetric) {
        mutableIntStateOf((summaries.size - 1).coerceAtLeast(0))
    }
    var revealTarget by remember(selectedRange, selectedMetric) { mutableStateOf(0f) }
    LaunchedEffect(selectedRange, selectedMetric, summaries.size) {
        revealTarget = 1f
    }
    val revealProgress by animateFloatAsState(
        targetValue = revealTarget,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "curveReveal"
    )

    WarmCard(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = if (isPulse) "心率变化曲线" else "血氧变化曲线",
            subtitle = if (isPulse) "观察每日吸氧前/后心率走势，静息舒适区 60–100 次/分" else "观察每日吸氧前基础值与吸氧后走势，追踪用药改善",
            trailing = {
                // Compact SpO2 / Pulse switcher pill
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceSoft)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    CurveMetric.entries.forEach { m ->
                        val active = m == selectedMetric
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (active) colors.card else Color.Transparent)
                                .clickable { onSelectMetric(m) }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (m == CurveMetric.SPO2) "血氧" else "心率",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                ),
                                color = if (active) {
                                    if (m == CurveMetric.PULSE) colors.attention else colors.postOxygen
                                } else {
                                    colors.inkSecondary
                                }
                            )
                        }
                    }
                }
            }
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceSoft)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CurveRange.entries.forEach { range ->
                val isSelected = range == selectedRange
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) colors.card else Color.Transparent)
                        .clickable { onSelectRange(range) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = range.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (isSelected) colors.inkPrimary else colors.inkSecondary
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        val preValuesPresent = summaries.any { if (isPulse) it.avgPrePulse != null else it.avgPreSpo2 != null }
        val postValuesPresent = summaries.any { if (isPulse) it.avgPostPulse != null else it.avgPostSpo2 != null }

        if (summaries.isEmpty() || (!preValuesPresent && !postValuesPresent)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceSoft.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isPulse) "记录同步心率后，这里会绘出心率走势曲线" else "记录第一条血氧后，这里会绘出温暖的呼吸曲线",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary
                )
            }
            return@WarmCard
        }

        val activeDay = summaries.getOrNull(selectedIdx.coerceIn(0, summaries.lastIndex))

        if (activeDay != null) {
            val preVal = if (isPulse) activeDay.avgPrePulse else activeDay.avgPreSpo2
            val postVal = if (isPulse) activeDay.avgPostPulse else activeDay.avgPostSpo2
            val unit = if (isPulse) "" else "%"

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceSoft.copy(alpha = 0.72f))
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { selectedIdx = (selectedIdx - 1).coerceAtLeast(0) },
                    enabled = selectedIdx > 0,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "查看前一天",
                        tint = if (selectedIdx > 0) colors.inkPrimary else colors.inkMuted.copy(alpha = 0.4f)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = activeDay.fullDateLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.inkPrimary
                        )
                        Text(
                            text = "测 ${activeDay.totalCount} 次",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkMuted
                        )
                        if (activeDay.hasMedicationAdjusted) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.postOxygenSoft)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "调药节点",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.postOxygen
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = preVal?.let { "前 ${it.roundToInt()}$unit" } ?: "前 --",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.preOxygen
                        )
                        Text(
                            text = "｜",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.inkMuted
                        )
                        Text(
                            text = postVal?.let { "后 ${it.roundToInt()}$unit" } ?: "后 --",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (isPulse) colors.attention else colors.postOxygen
                        )
                        if (preVal != null && postVal != null) {
                            val delta = postVal - preVal
                            val sign = if (delta >= 0f) "+" else ""
                            // For SpO2 higher is positive; for resting pulse lower after oxygen is calmer!
                            val isGood = if (isPulse) delta <= 0f else delta >= 0f
                            DeltaBadge(
                                deltaText = if (isPulse) "$sign${delta.roundToInt()} bpm" else "$sign${String.format(Locale.US, "%.1f", delta)}%",
                                isPositive = isGood
                            )
                        }
                    }
                }

                IconButton(
                    onClick = { selectedIdx = (selectedIdx + 1).coerceAtMost(summaries.lastIndex) },
                    enabled = selectedIdx < summaries.lastIndex,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "查看后一天",
                        tint = if (selectedIdx < summaries.lastIndex) colors.inkPrimary else colors.inkMuted.copy(alpha = 0.4f)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        val textMeasurer = rememberTextMeasurer()
        val density = LocalDensity.current

        val allValues = summaries.flatMap {
            if (isPulse) listOfNotNull(it.avgPrePulse, it.avgPostPulse)
            else listOfNotNull(it.avgPreSpo2, it.avgPostSpo2)
        }

        val minVal = if (isPulse) {
            max(45f, floor(((allValues.minOrNull() ?: 65f) - 8f) / 10f) * 10f)
        } else {
            max(75f, floor(((allValues.minOrNull() ?: 88f) - 3f) / 2f) * 2f)
        }
        val maxVal = if (isPulse) {
            min(160f, ceil(((allValues.maxOrNull() ?: 110f) + 8f) / 10f) * 10f).coerceAtLeast(110f)
        } else {
            100f
        }
        val ySpan = (maxVal - minVal).coerceAtLeast(8f)

        val postColor = if (isPulse) colors.attention else colors.postOxygen
        val postColorBright = if (isPulse) colors.attention.copy(alpha = 0.85f) else colors.postOxygenBright

        val axisLabelStyle = TextStyle(
            fontSize = 11.sp,
            color = colors.inkMuted,
            fontFeatureSettings = "tnum"
        )
        val medTagStyle = TextStyle(
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.postOxygen
        )

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(228.dp)
                .semantics {
                    contentDescription = if (isPulse) "心率变化曲线图" else "吸氧前后血氧变化曲线图"
                }
                .pointerInput(summaries) {
                    detectTapGestures { offset ->
                        val leftPad = 38.dp.toPx()
                        val rightPad = 14.dp.toPx()
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        selectedIdx = nearestIndex(offset.x, leftPad, plotW, summaries.size)
                    }
                }
                .pointerInput(summaries) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val leftPad = 38.dp.toPx()
                        val rightPad = 14.dp.toPx()
                        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        selectedIdx = nearestIndex(change.position.x, leftPad, plotW, summaries.size)
                    }
                }
        ) {
            val leftPad = with(density) { 38.dp.toPx() }
            val rightPad = with(density) { 14.dp.toPx() }
            val topPad = with(density) { 18.dp.toPx() }
            val bottomPad = with(density) { 28.dp.toPx() }
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            fun xFor(index: Int): Float =
                if (summaries.size <= 1) leftPad + plotW / 2f
                else leftPad + (index.toFloat() / (summaries.size - 1)) * plotW

            fun yFor(value: Float): Float {
                val norm = ((value - minVal) / ySpan).coerceIn(0f, 1f)
                return topPad + plotH * (1f - norm)
            }

            // 1. Comfort Zone Band (SpO2: 95-100%, Pulse: 60-100 bpm)
            val comfortTop = yFor(if (isPulse) 100f.coerceAtMost(maxVal) else 100f)
            val comfortBottom = yFor(if (isPulse) 60f.coerceAtLeast(minVal) else 95f.coerceAtLeast(minVal))
            if (comfortBottom > comfortTop) {
                drawRect(
                    color = colors.comfortBand,
                    topLeft = Offset(leftPad, comfortTop),
                    size = Size(plotW, comfortBottom - comfortTop)
                )
            }

            // 2. Horizontal Grid & Y-Axis Labels
            val gridSteps = if (isPulse) {
                listOf(140, 120, 100, 80, 60).filter { it.toFloat() in minVal..maxVal }
            } else {
                listOf(100, 95, 90, 85, 80).filter { it >= minVal.toInt() }
            }
            gridSteps.forEach { tick ->
                val y = yFor(tick.toFloat())
                val isAttentionLine = (!isPulse && tick == 90) || (isPulse && tick == 100)
                drawLine(
                    color = if (isAttentionLine) colors.attention.copy(alpha = 0.25f) else colors.divider,
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + plotW, y),
                    strokeWidth = if (isAttentionLine) 1.5f else 1.2f,
                    pathEffect = if (isAttentionLine) PathEffect.dashPathEffect(floatArrayOf(8f, 8f)) else null
                )
                val labelStr = if (isPulse) "$tick" else "$tick%"
                val measured = textMeasurer.measure(labelStr, axisLabelStyle)
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(0f, y - measured.size.height / 2f)
                )
            }

            // 3. Medication Adjustment Milestone Markers
            summaries.forEachIndexed { idx, day ->
                if (day.hasMedicationAdjusted) {
                    val mx = xFor(idx)
                    drawLine(
                        color = colors.postOxygen.copy(alpha = 0.45f),
                        start = Offset(mx, topPad),
                        end = Offset(mx, topPad + plotH),
                        strokeWidth = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                    )
                    val tag = textMeasurer.measure("调药", medTagStyle)
                    drawText(
                        textLayoutResult = tag,
                        topLeft = Offset(
                            (mx - tag.size.width / 2f).coerceIn(leftPad, leftPad + plotW - tag.size.width),
                            0f
                        )
                    )
                }
            }

            // 4. Curves
            val prePoints = summaries.mapIndexedNotNull { idx, d ->
                (if (isPulse) d.avgPrePulse else d.avgPreSpo2)?.let { Offset(xFor(idx), yFor(it)) }
            }
            val postPoints = summaries.mapIndexedNotNull { idx, d ->
                (if (isPulse) d.avgPostPulse else d.avgPostSpo2)?.let { Offset(xFor(idx), yFor(it)) }
            }

            if (!isPulse) {
                val pairedTop = mutableListOf<Offset>()
                val pairedBottom = mutableListOf<Offset>()
                summaries.forEachIndexed { idx, d ->
                    if (d.avgPreSpo2 != null && d.avgPostSpo2 != null) {
                        pairedTop.add(Offset(xFor(idx), yFor(d.avgPostSpo2)))
                        pairedBottom.add(Offset(xFor(idx), yFor(d.avgPreSpo2)))
                    }
                }
                if (pairedTop.size >= 2) {
                    val ribbonPath = buildSmoothRibbonPath(pairedTop, pairedBottom, revealProgress)
                    drawPath(
                        path = ribbonPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(colors.ribbonTop, colors.ribbonBottom),
                            startY = topPad,
                            endY = topPad + plotH
                        )
                    )
                }
            }

            if (prePoints.size >= 2) {
                val prePath = buildSmoothSplinePath(prePoints, revealProgress)
                drawPath(
                    path = prePath,
                    color = colors.preOxygen,
                    style = Stroke(
                        width = with(density) { 2.4.dp.toPx() },
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                    )
                )
            }

            if (postPoints.size >= 2) {
                val postPath = buildSmoothSplinePath(postPoints, revealProgress)
                drawPath(
                    path = postPath,
                    color = postColorBright.copy(alpha = 0.22f),
                    style = Stroke(
                        width = with(density) { 8.dp.toPx() },
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
                drawPath(
                    path = postPath,
                    brush = Brush.horizontalGradient(colors = listOf(postColor, postColorBright)),
                    style = Stroke(
                        width = with(density) { 3.2.dp.toPx() },
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            // Selected Day Guide Line
            val safeSel = selectedIdx.coerceIn(0, summaries.lastIndex)
            val selX = xFor(safeSel)
            drawLine(
                color = postColor.copy(alpha = 0.28f),
                start = Offset(selX, topPad),
                end = Offset(selX, topPad + plotH),
                strokeWidth = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            )

            // Data Points
            summaries.forEachIndexed { idx, day ->
                val isSelected = idx == safeSel
                val preV = if (isPulse) day.avgPrePulse else day.avgPreSpo2
                val postV = if (isPulse) day.avgPostPulse else day.avgPostSpo2

                preV?.let { pre ->
                    val prePt = Offset(xFor(idx), yFor(pre))
                    val preR = with(density) { (if (isSelected) 5.5.dp else 3.2.dp).toPx() }
                    if (isSelected) {
                        drawCircle(color = colors.preOxygen.copy(alpha = 0.20f), radius = preR * 2f, center = prePt)
                    }
                    drawCircle(color = colors.card, radius = preR + 2f, center = prePt)
                    drawCircle(color = colors.preOxygen, radius = preR, center = prePt)
                }

                postV?.let { post ->
                    val postPt = Offset(xFor(idx), yFor(post))
                    val postR = with(density) { (if (isSelected) 6.dp else 3.8.dp).toPx() }
                    if (isSelected) {
                        drawCircle(color = postColor.copy(alpha = 0.22f), radius = postR * 2.1f, center = postPt)
                    }
                    drawCircle(color = colors.card, radius = postR + 2.2f, center = postPt)
                    drawCircle(color = postColor, radius = postR, center = postPt)
                }
            }

            // X-Axis Labels
            val labelStep = max(1, (summaries.size + 4) / 5)
            summaries.forEachIndexed { idx, day ->
                val showLabel = idx == 0 || idx == summaries.lastIndex || idx % labelStep == 0
                if (showLabel) {
                    val label = textMeasurer.measure(day.shortDateLabel, axisLabelStyle)
                    val x = (xFor(idx) - label.size.width / 2f)
                        .coerceIn(leftPad, leftPad + plotW - label.size.width)
                    drawText(
                        textLayoutResult = label,
                        topLeft = Offset(x, topPad + plotH + with(density) { 8.dp.toPx() })
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendDot(color = colors.preOxygen, label = if (isPulse) "吸氧前心率" else "吸氧前均值", isDashed = true)
            LegendDot(color = postColor, label = if (isPulse) "吸氧后心率" else "吸氧后均值")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    Modifier
                        .size(width = 12.dp, height = 8.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.positiveSoft)
                )
                Text(
                    text = if (isPulse) "静息 60–100" else "舒适区 95%+",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkSecondary
                )
            }
        }

        if (onShareCurvesImage != null && onSaveCurvesImage != null) {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = onShareCurvesImage,
                    shape = RoundedCornerShape(14.dp),
                    color = colors.postOxygenSoft,
                    border = BorderStroke(1.dp, colors.postOxygen.copy(alpha = 0.35f)),
                    modifier = Modifier.weight(1.35f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = colors.postOxygen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "微信分享血氧+心率图",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.postOxygen
                        )
                    }
                }

                Surface(
                    onClick = onSaveCurvesImage,
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surfaceSoft,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.weight(0.95f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = colors.inkPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "存到相册",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.inkPrimary
                        )
                    }
                }
            }
        }
    }
}

private fun nearestIndex(x: Float, leftPad: Float, plotW: Float, count: Int): Int {
    if (count <= 1) return 0
    var best = 0
    var bestDist = Float.MAX_VALUE
    for (i in 0 until count) {
        val px = leftPad + (i.toFloat() / (count - 1)) * plotW
        val d = abs(px - x)
        if (d < bestDist) {
            bestDist = d
            best = i
        }
    }
    return best
}

private fun buildSmoothSplinePath(points: List<Offset>, progress: Float): Path {
    val path = Path()
    if (points.isEmpty()) return path
    val p = progress.coerceIn(0.05f, 1f)
    val maxIdx = max(1, (points.lastIndex * p).roundToInt())
    path.moveTo(points[0].x, points[0].y)
    for (i in 0 until min(points.lastIndex, maxIdx)) {
        val p0 = points[i]
        val p1 = points[i + 1]
        val midX = (p0.x + p1.x) / 2f
        path.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
    }
    return path
}

private fun buildSmoothRibbonPath(
    topPoints: List<Offset>,
    bottomPoints: List<Offset>,
    progress: Float
): Path {
    val path = Path()
    if (topPoints.size < 2 || topPoints.size != bottomPoints.size) return path
    val p = progress.coerceIn(0.05f, 1f)
    val maxIdx = max(1, (topPoints.lastIndex * p).roundToInt())
    path.moveTo(topPoints[0].x, topPoints[0].y)
    for (i in 0 until maxIdx) {
        val a = topPoints[i]
        val b = topPoints[i + 1]
        val midX = (a.x + b.x) / 2f
        path.cubicTo(midX, a.y, midX, b.y, b.x, b.y)
    }
    path.lineTo(bottomPoints[maxIdx].x, bottomPoints[maxIdx].y)
    for (i in maxIdx downTo 1) {
        val a = bottomPoints[i]
        val b = bottomPoints[i - 1]
        val midX = (a.x + b.x) / 2f
        path.cubicTo(midX, a.y, midX, b.y, b.x, b.y)
    }
    path.close()
    return path
}
