package com.warmoxygen.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.warmoxygen.app.ui.theme.WarmTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/**
 * Tactile Mechanical Gear-Wheel Date & Time Picker:
 * - Simulates turning precision watch gears with side gear-tooth ridges that move with scroll
 * - 3D drum perspective scaling + soft top/bottom vignette + warm center lens
 * - Crisp haptic click on every gear tooth notch
 */
@Composable
fun WarmGearTimePicker(
    selectedDate: LocalDate,
    selectedHour: Int,
    selectedMinute: Int,
    accentColor: Color,
    onDateChange: (LocalDate) -> Unit,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit,
    onResetToNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = WarmTheme.colors
    val today = remember { LocalDate.now() }
    val dateOptions = remember(today) {
        (0..29).map { offset -> today.minusDays((29 - offset).toLong()) }
    }
    val dateFmt = remember { DateTimeFormatter.ofPattern("M/d") }
    val dateLabels = remember(dateOptions, today) {
        dateOptions.map { d ->
            when (d) {
                today -> "今天"
                today.minusDays(1) -> "昨天"
                today.minusDays(2) -> "前天"
                else -> d.format(dateFmt)
            }
        }
    }
    val hourLabels = remember { (0..23).map { "%02d".format(it) } }
    val minuteLabels = remember { (0..59).map { "%02d".format(it) } }

    val selectedDateIndex = remember(selectedDate, dateOptions) {
        dateOptions.indexOfFirst { it == selectedDate }.takeIf { it >= 0 } ?: dateOptions.lastIndex
    }

    val headerDateLabel = when (selectedDate) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        today.minusDays(2) -> "前天"
        else -> selectedDate.format(DateTimeFormatter.ofPattern("M月d日"))
    }

    WarmCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = 16.dp,
        cornerRadius = 24.dp
    ) {
        // Header: Live reading + "回到此刻" button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "测量时间（拨动齿轮调整）",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary
                    )
                    Text(
                        text = "$headerDateLabel  ${"%02d:%02d".format(selectedHour, selectedMinute)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = accentColor
                    )
                }
            }

            Surface(
                onClick = onResetToNow,
                shape = RoundedCornerShape(12.dp),
                color = colors.surfaceSoft,
                border = BorderStroke(1.dp, colors.border)
            ) {
                Text(
                    text = "此刻",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.inkPrimary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Column labels above the 3 mechanical gears
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "日期",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1.15f)
            )
            Text(
                text = "时",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "分",
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(6.dp))

        // Recessed mechanical gear chamber
        val itemHeight = 42.dp
        val wheelHeight = itemHeight * 3 // 3 visible rows: prev, center, next

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(wheelHeight)
                .clip(RoundedCornerShape(20.dp))
                .background(colors.canvas)
        ) {
            // Center warm selection lens bar behind the numerals
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .height(itemHeight)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.card)
            )

            // Precision hairline borders of the center reading lens
            Canvas(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .height(itemHeight)
            ) {
                drawLine(
                    color = accentColor.copy(alpha = 0.42f),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = 2.2f
                )
                drawLine(
                    color = accentColor.copy(alpha = 0.42f),
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = 2.2f
                )
            }

            // Three interactive gear drums
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MechanicalGearWheel(
                    items = dateLabels,
                    selectedIndex = selectedDateIndex,
                    itemHeight = itemHeight,
                    accentColor = accentColor,
                    isCompactText = true,
                    onSelectedIndexChange = { idx ->
                        dateOptions.getOrNull(idx)?.let(onDateChange)
                    },
                    modifier = Modifier.weight(1.15f)
                )

                MechanicalGearWheel(
                    items = hourLabels,
                    selectedIndex = selectedHour.coerceIn(0, 23),
                    itemHeight = itemHeight,
                    accentColor = accentColor,
                    isCompactText = false,
                    onSelectedIndexChange = onHourChange,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = ":",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = accentColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(12.dp)
                )

                MechanicalGearWheel(
                    items = minuteLabels,
                    selectedIndex = selectedMinute.coerceIn(0, 59),
                    itemHeight = itemHeight,
                    accentColor = accentColor,
                    isCompactText = false,
                    onSelectedIndexChange = onMinuteChange,
                    modifier = Modifier.weight(1f)
                )
            }

            // Top & bottom curved drum shadow vignettes
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                colors.canvas.copy(alpha = 0.92f),
                                Color.Transparent
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                colors.canvas.copy(alpha = 0.92f)
                            )
                        )
                    )
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MechanicalGearWheel(
    items: List<String>,
    selectedIndex: Int,
    itemHeight: Dp,
    accentColor: Color,
    isCompactText: Boolean,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = WarmTheme.colors
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex.coerceIn(0, items.lastIndex))
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)

    // Keep wheel synced when caller clicks "此刻" or edits a record
    LaunchedEffect(selectedIndex) {
        if (!listState.isScrollInProgress && listState.firstVisibleItemIndex != selectedIndex) {
            listState.animateScrollToItem(selectedIndex.coerceIn(0, items.lastIndex))
        }
    }

    // Track centered item during scrolling to emit mechanical gear-tooth haptics
    val centeredIndex by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            val closest = layoutInfo.visibleItemsInfo.minByOrNull { info ->
                abs((info.offset + info.size / 2) - viewportCenter)
            }
            (closest?.index ?: listState.firstVisibleItemIndex).coerceIn(0, items.lastIndex)
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { centeredIndex }
            .distinctUntilChanged()
            .collect { idx ->
                if (idx != selectedIndex) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectedIndexChange(idx)
                }
            }
    }

    // Visual gear-tooth phase offset that turns as the user spins the wheel
    val toothPhase by remember {
        derivedStateOf {
            (listState.firstVisibleItemIndex * 18f + listState.firstVisibleItemScrollOffset * 0.35f) % 14f
        }
    }

    Box(modifier = modifier.fillMaxHeight()) {
        // Mechanical gear knurling / tooth ridges drawn along both edges of each drum
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 8.dp)
        ) {
            val spacing = 14f
            var y = -toothPhase
            val centerY = size.height / 2f
            while (y <= size.height) {
                if (y >= 0f) {
                    val distRatio = (abs(y - centerY) / (size.height / 2f)).coerceIn(0f, 1f)
                    val alpha = (1f - distRatio * 0.72f) * 0.45f
                    val toothLen = if (distRatio < 0.28f) 11f else 7f
                    val toothColor = if (distRatio < 0.25f) accentColor.copy(alpha = alpha + 0.18f) else colors.inkMuted.copy(alpha = alpha)

                    // Left gear teeth
                    drawLine(
                        color = toothColor,
                        start = Offset(4f, y),
                        end = Offset(4f + toothLen, y),
                        strokeWidth = 2.2f,
                        cap = StrokeCap.Round
                    )
                    // Right gear teeth
                    drawLine(
                        color = toothColor,
                        start = Offset(size.width - 4f - toothLen, y),
                        end = Offset(size.width - 4f, y),
                        strokeWidth = 2.2f,
                        cap = StrokeCap.Round
                    )
                }
                y += spacing
            }
        }

        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(vertical = itemHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            items(count = items.size, key = { it }) { idx ->
                val isCenter = idx == centeredIndex
                val distance = abs(idx - centeredIndex).coerceAtMost(2)
                val scale = when (distance) {
                    0 -> 1.0f
                    1 -> 0.84f
                    else -> 0.72f
                }
                val alpha = when (distance) {
                    0 -> 1.0f
                    1 -> 0.48f
                    else -> 0.22f
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight)
                        .clickable {
                            scope.launch {
                                listState.animateScrollToItem(idx)
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            this.alpha = alpha
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = items[idx],
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = if (isCompactText) (if (isCenter) 17.sp else 14.sp) else (if (isCenter) 24.sp else 18.sp),
                            fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Medium,
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (isCenter) colors.inkPrimary else colors.inkSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
