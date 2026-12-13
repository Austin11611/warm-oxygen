package com.warmoxygen.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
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
import com.warmoxygen.app.domain.FiveDayGroup
import com.warmoxygen.app.ui.theme.WarmTheme
import com.warmoxygen.app.viewmodel.ComparisonMode
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 5-Day Grouped Pre- vs Post-Oxygen Comparison Chart:
 * Works seamlessly with independent daily multi-readings and highlights 5-day baseline progress
 * so family & doctors can track medication efficacy over each 5-day cycle.
 */
@Composable
fun FiveDayComparisonChartCard(
    groups: List<FiveDayGroup>,
    selectedGroupIndex: Int,
    comparisonMode: ComparisonMode,
    onSelectGroup: (Int) -> Unit,
    onSelectMode: (ComparisonMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = WarmTheme.colors
    val activeGroup = groups.getOrNull(selectedGroupIndex) ?: groups.lastOrNull()

    WarmCard(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = "5天一组 · 吸氧前后对比",
            subtitle = "每5天自动汇总均值，清晰对比用药后各阶段血氧变化"
        )

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceSoft)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ComparisonMode.entries.forEach { mode ->
                val isSelected = mode == comparisonMode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) colors.card else Color.Transparent)
                        .clickable { onSelectMode(mode) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (isSelected) colors.inkPrimary else colors.inkSecondary
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (groups.isEmpty() || activeGroup == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceSoft.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "暂无对比记录，添加今日血氧后将自动开启第1组（5天）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary
                )
            }
            return@WarmCard
        }

        if (comparisonMode == ComparisonMode.WITHIN_GROUP) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceSoft.copy(alpha = 0.72f))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { onSelectGroup((selectedGroupIndex - 1).coerceAtLeast(0)) },
                    enabled = selectedGroupIndex > 0,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = "上一组5天",
                        tint = if (selectedGroupIndex > 0) colors.inkPrimary else colors.inkMuted.copy(alpha = 0.35f)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = activeGroup.titleLabel,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary
                    )
                    Text(
                        text = "已记录 ${activeGroup.recordedDaysCount}/5 天 · 共测 ${activeGroup.totalReadingsCount} 次",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkSecondary
                    )
                }

                IconButton(
                    onClick = { onSelectGroup((selectedGroupIndex + 1).coerceAtMost(groups.lastIndex)) },
                    enabled = selectedGroupIndex < groups.lastIndex,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "下一组5天",
                        tint = if (selectedGroupIndex < groups.lastIndex) colors.inkPrimary else colors.inkMuted.copy(alpha = 0.35f)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            WithinGroupPairedBarCanvas(group = activeGroup)

            Spacer(Modifier.height(14.dp))

            GroupSummaryStrip(group = activeGroup)
        } else {
            AcrossGroupsDumbbellCanvas(
                groups = groups,
                selectedGroupIndex = selectedGroupIndex,
                onSelectGroup = onSelectGroup
            )

            Spacer(Modifier.height(14.dp))

            GroupSummaryStrip(group = activeGroup)
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally)
        ) {
            LegendDot(color = colors.preOxygen, label = "吸氧前均值")
            LegendDot(color = colors.postOxygen, label = "吸氧后均值")
            LegendDot(color = colors.positive, label = "差值/进步")
        }
    }
}

@Composable
private fun WithinGroupPairedBarCanvas(
    group: FiveDayGroup
) {
    val colors = WarmTheme.colors
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    var animTrigger by remember(group.groupNumber) { mutableStateOf(0f) }
    LaunchedEffect(group.groupNumber) { animTrigger = 1f }
    val barProgress by animateFloatAsState(
        targetValue = animTrigger,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "fiveDayBarGrow"
    )

    var tappedSlot by remember(group.groupNumber) {
        mutableIntStateOf(group.slots.indexOfLast { it.summary != null }.coerceAtLeast(0))
    }

    val minVal = 82f
    val maxVal = 100f
    val ySpan = maxVal - minVal

    val valueStyle = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    )
    val deltaStyle = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = colors.positive,
        fontFeatureSettings = "tnum"
    )
    val dateStyle = TextStyle(
        fontSize = 12.sp,
        color = colors.inkSecondary,
        fontFeatureSettings = "tnum"
    )
    val emptyStyle = TextStyle(
        fontSize = 10.sp,
        color = colors.inkMuted
    )

    val dateFormatter = remember { DateTimeFormatter.ofPattern("M/d") }

    Column {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(228.dp)
                .semantics {
                    contentDescription = "${group.titleLabel} 每日吸氧前后均值对比柱状图"
                }
                .pointerInput(group) {
                    detectTapGestures { offset ->
                        val slotW = size.width / 5f
                        val idx = (offset.x / slotW).toInt().coerceIn(0, 4)
                        tappedSlot = idx
                    }
                }
        ) {
            val topPad = with(density) { 28.dp.toPx() }
            val bottomPad = with(density) { 30.dp.toPx() }
            val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
            val baseY = topPad + plotH
            val slotW = size.width / 5f
            val barGap = with(density) { 5.dp.toPx() }
            val barW = ((slotW * 0.62f - barGap) / 2f).coerceIn(
                with(density) { 12.dp.toPx() },
                with(density) { 22.dp.toPx() }
            )
            val radius = CornerRadius(barW / 2f, barW / 2f)

            fun heightFor(value: Float): Float {
                val norm = ((value - minVal) / ySpan).coerceIn(0.08f, 1f)
                return plotH * norm * barProgress
            }

            // Soft 95% reference guide line
            val y95 = baseY - plotH * ((95f - minVal) / ySpan)
            drawLine(
                color = colors.positive.copy(alpha = 0.28f),
                start = Offset(0f, y95),
                end = Offset(size.width, y95),
                strokeWidth = 1.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            )

            // Baseline
            drawLine(
                color = colors.divider,
                start = Offset(0f, baseY),
                end = Offset(size.width, baseY),
                strokeWidth = 1.5f
            )

            group.slots.forEachIndexed { idx, slot ->
                val centerX = slotW * idx + slotW / 2f
                val isHighlighted = idx == tappedSlot && slot.summary != null

                if (isHighlighted) {
                    drawRoundRect(
                        color = colors.surfaceSoft.copy(alpha = 0.65f),
                        topLeft = Offset(slotW * idx + 4.dp.toPx(), topPad - 18.dp.toPx()),
                        size = Size(slotW - 8.dp.toPx(), plotH + 22.dp.toPx()),
                        cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                    )
                }

                val summary = slot.summary
                val preLeft = centerX - barW - barGap / 2f
                val postLeft = centerX + barGap / 2f

                if (summary == null) {
                    val ghostH = plotH * 0.32f
                    drawRoundRect(
                        color = colors.border,
                        topLeft = Offset(centerX - barW * 0.7f, baseY - ghostH),
                        size = Size(barW * 1.4f, ghostH),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                        style = Stroke(
                            width = 1.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                        )
                    )
                    val waitText = textMeasurer.measure("待记", emptyStyle)
                    drawText(
                        textLayoutResult = waitText,
                        topLeft = Offset(
                            centerX - waitText.size.width / 2f,
                            baseY - ghostH / 2f - waitText.size.height / 2f
                        )
                    )
                } else {
                    val preVal = summary.avgPreSpo2
                    val postVal = summary.avgPostSpo2
                    var preTop: Float? = null
                    var postTop: Float? = null

                    if (preVal != null) {
                        val preH = heightFor(preVal)
                        preTop = baseY - preH
                        val x = if (postVal != null) preLeft else centerX - barW / 2f
                        drawRoundRect(
                            color = colors.preOxygen.copy(alpha = if (isHighlighted) 1f else 0.84f),
                            topLeft = Offset(x, preTop),
                            size = Size(barW, preH),
                            cornerRadius = radius
                        )
                        val preValText = textMeasurer.measure(
                            "${preVal.roundToInt()}",
                            valueStyle.copy(color = colors.preOxygen)
                        )
                        drawText(
                            textLayoutResult = preValText,
                            topLeft = Offset(
                                x + barW / 2f - preValText.size.width / 2f,
                                preTop - preValText.size.height - 3.dp.toPx()
                            )
                        )
                    }

                    if (postVal != null) {
                        val postH = heightFor(postVal)
                        postTop = baseY - postH
                        val x = if (preVal != null) postLeft else centerX - barW / 2f
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(colors.postOxygenBright, colors.postOxygen),
                                startY = postTop,
                                endY = baseY
                            ),
                            topLeft = Offset(x, postTop),
                            size = Size(barW, postH),
                            cornerRadius = radius
                        )
                        val postValText = textMeasurer.measure(
                            "${postVal.roundToInt()}",
                            valueStyle.copy(color = colors.postOxygen)
                        )
                        drawText(
                            textLayoutResult = postValText,
                            topLeft = Offset(
                                x + barW / 2f - postValText.size.width / 2f,
                                postTop - postValText.size.height - 3.dp.toPx()
                            )
                        )
                    }

                    if (preVal != null && postVal != null && preTop != null && postTop != null) {
                        val delta = (postVal - preVal).roundToInt()
                        val deltaSign = if (delta >= 0) "+" else ""
                        val deltaMeasured = textMeasurer.measure(
                            "$deltaSign$delta",
                            deltaStyle.copy(
                                color = if (delta >= 0) colors.positive else colors.attention
                            )
                        )
                        val pillW = deltaMeasured.size.width + 10.dp.toPx()
                        val pillH = deltaMeasured.size.height + 4.dp.toPx()
                        val highestTop = minOf(preTop, postTop) - 26.dp.toPx()
                        drawRoundRect(
                            color = if (delta >= 0) colors.positiveSoft else colors.attentionSoft,
                            topLeft = Offset(centerX - pillW / 2f, highestTop.coerceAtLeast(0f)),
                            size = Size(pillW, pillH),
                            cornerRadius = CornerRadius(pillH / 2f, pillH / 2f)
                        )
                        drawText(
                            textLayoutResult = deltaMeasured,
                            topLeft = Offset(
                                centerX - deltaMeasured.size.width / 2f,
                                highestTop.coerceAtLeast(0f) + 2.dp.toPx()
                            )
                        )
                    }
                }

                val dateLabel = textMeasurer.measure(
                    slot.date.format(dateFormatter),
                    dateStyle.copy(
                        fontWeight = if (isHighlighted) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isHighlighted) colors.inkPrimary else colors.inkSecondary
                    )
                )
                drawText(
                    textLayoutResult = dateLabel,
                    topLeft = Offset(
                        centerX - dateLabel.size.width / 2f,
                        baseY + 8.dp.toPx()
                    )
                )
            }
        }

        // Selected day readings breakdown (shows exact timestamps!)
        val selectedSummary = group.slots.getOrNull(tappedSlot)?.summary
        if (selectedSummary != null) {
            Spacer(Modifier.height(6.dp))
            val detailLine = selectedSummary.records.joinToString(" · ") { rec ->
                val pulsePart = rec.pulseBpm?.let { "/♥$it" } ?: ""
                "${rec.formattedTime} ${rec.resolvedPhase().shortLabel}${rec.spo2}%$pulsePart"
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceSoft.copy(alpha = 0.58f))
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            ) {
                Text(
                    text = "${selectedSummary.fullDateLabel}（共测 ${selectedSummary.totalCount} 次）",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.inkPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = detailLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkSecondary
                )
            }
        }
    }
}

@Composable
private fun AcrossGroupsDumbbellCanvas(
    groups: List<FiveDayGroup>,
    selectedGroupIndex: Int,
    onSelectGroup: (Int) -> Unit
) {
    val colors = WarmTheme.colors
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val visibleGroups = if (groups.size > 6) groups.takeLast(6) else groups
    val indexOffset = groups.size - visibleGroups.size

    val minVal = 84f
    val maxVal = 100f
    val ySpan = maxVal - minVal

    val numStyle = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    )
    val labelStyle = TextStyle(
        fontSize = 11.sp,
        color = colors.inkSecondary,
        fontFeatureSettings = "tnum"
    )

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(228.dp)
            .semantics {
                contentDescription = "各5天组吸氧前后均值对比图，点击任意一组查看详情"
            }
            .pointerInput(visibleGroups) {
                detectTapGestures { offset ->
                    val slotW = size.width / visibleGroups.size.coerceAtLeast(1)
                    val localIdx = (offset.x / slotW).toInt().coerceIn(0, visibleGroups.lastIndex)
                    onSelectGroup(indexOffset + localIdx)
                }
            }
    ) {
        val topPad = with(density) { 26.dp.toPx() }
        val bottomPad = with(density) { 38.dp.toPx() }
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)
        val slotW = size.width / visibleGroups.size.coerceAtLeast(1)

        fun yFor(v: Float): Float {
            val norm = ((v - minVal) / ySpan).coerceIn(0.05f, 1f)
            return topPad + plotH * (1f - norm)
        }

        listOf(95f, 90f).forEach { ref ->
            val y = yFor(ref)
            drawLine(
                color = if (ref == 95f) colors.positive.copy(alpha = 0.28f) else colors.divider,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.4f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            )
        }

        visibleGroups.forEachIndexed { localIdx, group ->
            val actualIdx = indexOffset + localIdx
            val isSelected = actualIdx == selectedGroupIndex
            val cx = slotW * localIdx + slotW / 2f

            if (isSelected) {
                drawRoundRect(
                    color = colors.surfaceSoft.copy(alpha = 0.72f),
                    topLeft = Offset(slotW * localIdx + 6.dp.toPx(), topPad - 16.dp.toPx()),
                    size = Size(slotW - 12.dp.toPx(), plotH + 22.dp.toPx()),
                    cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx())
                )
            }

            val pre = group.avgPreSpo2
            val post = group.avgPostSpo2
            val dotR = with(density) { 6.5.dp.toPx() }

            if (pre != null && post != null) {
                val yPre = yFor(pre)
                val yPost = yFor(post)
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(colors.postOxygen, colors.preOxygen),
                        startY = minOf(yPre, yPost),
                        endY = maxOf(yPre, yPost)
                    ),
                    start = Offset(cx, yPre),
                    end = Offset(cx, yPost),
                    strokeWidth = with(density) { 10.dp.toPx() },
                    cap = StrokeCap.Round
                )
            }

            if (pre != null) {
                val yPre = yFor(pre)
                drawCircle(color = colors.card, radius = dotR + 2.5f, center = Offset(cx, yPre))
                drawCircle(color = colors.preOxygen, radius = dotR, center = Offset(cx, yPre))
                val preText = textMeasurer.measure(
                    String.format(Locale.US, "%.1f", pre),
                    numStyle.copy(color = colors.preOxygen)
                )
                drawText(
                    textLayoutResult = preText,
                    topLeft = Offset(cx - preText.size.width / 2f, yPre + 9.dp.toPx())
                )
            }

            if (post != null) {
                val yPost = yFor(post)
                drawCircle(color = colors.card, radius = dotR + 2.5f, center = Offset(cx, yPost))
                drawCircle(color = colors.postOxygen, radius = dotR, center = Offset(cx, yPost))
                val postText = textMeasurer.measure(
                    String.format(Locale.US, "%.1f", post),
                    numStyle.copy(color = colors.postOxygen)
                )
                drawText(
                    textLayoutResult = postText,
                    topLeft = Offset(cx - postText.size.width / 2f, yPost - postText.size.height - 9.dp.toPx())
                )
            }

            val title = textMeasurer.measure(
                "第${group.groupNumber}组",
                labelStyle.copy(
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) colors.inkPrimary else colors.inkSecondary
                )
            )
            drawText(
                textLayoutResult = title,
                topLeft = Offset(cx - title.size.width / 2f, topPad + plotH + 10.dp.toPx())
            )
            val sub = textMeasurer.measure(
                group.dateRangeLabel.replace(" ", ""),
                labelStyle.copy(fontSize = 9.5.sp, color = colors.inkMuted)
            )
            drawText(
                textLayoutResult = sub,
                topLeft = Offset(cx - sub.size.width / 2f, topPad + plotH + 25.dp.toPx())
            )
        }
    }
}

@Composable
private fun GroupSummaryStrip(group: FiveDayGroup) {
    val colors = WarmTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, colors.border, RoundedCornerShape(18.dp))
                .background(colors.canvas.copy(alpha = 0.7f))
                .padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MetricColumn(
                label = "5天吸氧前均值",
                value = group.avgPreSpo2?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--",
                valueColor = colors.preOxygen
            )
            Box(
                Modifier
                    .size(width = 1.dp, height = 30.dp)
                    .background(colors.divider)
            )
            MetricColumn(
                label = "5天吸氧后均值",
                value = group.avgPostSpo2?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--",
                valueColor = colors.postOxygen
            )
            Box(
                Modifier
                    .size(width = 1.dp, height = 30.dp)
                    .background(colors.divider)
            )
            MetricColumn(
                label = "平均差值",
                value = group.avgDelta?.let { String.format(Locale.US, "%+.1f%%", it) } ?: "--",
                valueColor = colors.positive
            )
        }

        // Optional 5-day Heart Rate average strip
        if (group.avgPrePulse != null || group.avgPostPulse != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.attentionSoft.copy(alpha = 0.65f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "5天心率均值（次/分）",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkSecondary
                )
                Text(
                    text = "前 ${group.avgPrePulse ?: "--"}  →  后 ${group.avgPostPulse ?: "--"}",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.attention
                )
            }
        }

        // Baseline trend vs previous 5-day group (key indicator of medication effectiveness!)
        group.preDeltaFromPreviousGroup?.let { shift ->
            val positive = shift >= 0f
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (positive) colors.positiveSoft else colors.surfaceSoft)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "药效观察 · 吸氧前基础均值较上一组",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkSecondary
                )
                Text(
                    text = String.format(Locale.US, "%+.1f%%", shift),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (positive) colors.positive else colors.attention
                )
            }
        }
    }
}

@Composable
private fun MetricColumn(
    label: String,
    value: String,
    valueColor: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = WarmTheme.colors.inkSecondary
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = valueColor
        )
    }
}
