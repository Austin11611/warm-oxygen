package com.warmoxygen.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.OxygenRecord
import com.warmoxygen.app.ui.components.DeltaBadge
import com.warmoxygen.app.ui.components.WarmBreathingHalo
import com.warmoxygen.app.ui.components.WarmCard
import com.warmoxygen.app.ui.theme.WarmTheme
import com.warmoxygen.app.viewmodel.OxygenUiState
import java.time.LocalTime
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun WarmGreetingHeader(
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = WarmTheme.colors
    val hour = LocalTime.now().hour
    val greeting = when (hour) {
        in 5..10 -> "早安，慢慢呼吸"
        in 11..13 -> "午间安好，记得歇一歇"
        in 14..17 -> "午后暖阳，顺畅呼吸"
        in 18..21 -> "傍晚柔和，安心养息"
        else -> "夜深静谧，舒缓入眠"
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            WarmBreathingHalo(size = 48.dp)
            Column {
                Text(
                    text = "暖氧手记 · 每日守护与药效观察",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.postOxygen
                )
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.inkPrimary
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.card,
            border = BorderStroke(1.dp, colors.border)
        ) {
            IconButton(onClick = onToggleTheme, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = if (isDark) "切换到晨光浅色模式" else "切换到晚安暖灯模式",
                    tint = colors.inkSecondary
                )
            }
        }
    }
}

@Composable
fun TodayHeroCard(
    uiState: OxygenUiState,
    onRecordPre: () -> Unit,
    onRecordPost: () -> Unit,
    onSmartImport: () -> Unit,
    onEditRecord: (OxygenRecord) -> Unit,
    onClearSampleData: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = WarmTheme.colors
    val todaySummary = uiState.todaySummary

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (uiState.hasSampleData) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.surfaceSoft,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "当前为 15 天（3组）多次测量示例",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClearSampleData) {
                        Text(
                            text = "清空开始真实记录",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.postOxygen
                        )
                    }
                }
            }
        }

        WarmCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 28.dp,
            contentPadding = 22.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Air,
                        contentDescription = null,
                        tint = colors.postOxygen,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (todaySummary != null) {
                            "${todaySummary.fullDateLabel} · 已测 ${todaySummary.totalCount} 次"
                        } else {
                            "今日血氧概览"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.inkSecondary
                    )
                }
                todaySummary?.avgDelta?.let { delta ->
                    val sign = if (delta >= 0f) "+" else ""
                    DeltaBadge(
                        deltaText = "均差 $sign${String.format(Locale.US, "%.1f", delta)}%",
                        isPositive = delta >= 0f
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Daily Pre Average vs Post Average (independent readings, no forced pairing)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                colors.preOxygenSoft.copy(alpha = 0.78f),
                                colors.postOxygenSoft.copy(alpha = 0.85f)
                            )
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "吸氧前均值${todaySummary?.let { if (it.preCount > 0) " · ${it.preCount}次" else "" } ?: ""}",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.preOxygen
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = todaySummary?.avgPreSpo2?.roundToInt()?.toString() ?: "--",
                            style = MaterialTheme.typography.displayLarge,
                            color = colors.preOxygen
                        )
                        Text(
                            text = "%",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.preOxygen.copy(alpha = 0.8f),
                            modifier = Modifier.padding(bottom = 8.dp, start = 2.dp)
                        )
                    }
                    todaySummary?.avgPrePulse?.let { p ->
                        Text(
                            text = "心率 ${p.roundToInt()} 次/分",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary
                        )
                    }
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "对比",
                    tint = colors.inkMuted,
                    modifier = Modifier.size(24.dp)
                )

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "吸氧后均值${todaySummary?.let { if (it.postCount > 0) " · ${it.postCount}次" else "" } ?: ""}",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.postOxygen
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = todaySummary?.avgPostSpo2?.roundToInt()?.toString() ?: "--",
                            style = MaterialTheme.typography.displayLarge,
                            color = colors.postOxygen
                        )
                        Text(
                            text = "%",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.postOxygen.copy(alpha = 0.8f),
                            modifier = Modifier.padding(bottom = 8.dp, start = 2.dp)
                        )
                    }
                    todaySummary?.avgPostPulse?.let { p ->
                        Text(
                            text = "心率 ${p.roundToInt()} 次/分",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary
                        )
                    }
                }
            }

            // Today's individual timestamped measurements strip (tap any chip to edit)
            if (todaySummary != null && todaySummary.records.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    todaySummary.records.forEach { rec ->
                        val isPre = rec.resolvedPhase() == MeasurementPhase.PRE_OXYGEN
                        val chipBg = if (isPre) colors.preOxygenSoft else colors.postOxygenSoft
                        val chipFg = if (isPre) colors.preOxygen else colors.postOxygen
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(chipBg)
                                .clickable { onEditRecord(rec) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = rec.formattedTime,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.inkSecondary
                            )
                            Text(
                                text = "${rec.resolvedPhase().shortLabel}${rec.spo2}%${rec.pulseBpm?.let { " · ♥$it" } ?: ""}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = chipFg
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = uiState.feedback.headline,
                style = MaterialTheme.typography.titleLarge,
                color = if (uiState.feedback.isAttentionNeeded) colors.attention else colors.inkPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = uiState.feedback.subline,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary
            )

            Spacer(Modifier.height(18.dp))

            // Two independent, non-closed-loop quick entry buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRecordPre,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.preOxygen,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "记吸氧前",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }

                Button(
                    onClick = onRecordPost,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.postOxygen,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "记吸氧后",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Prominent Smart Image & WeChat Text Recognition Entry
            Surface(
                onClick = onSmartImport,
                shape = RoundedCornerShape(18.dp),
                color = colors.surfaceSoft.copy(alpha = 0.8f),
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.postOxygenSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = colors.postOxygen,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "微信识图 / 聊天文字速录",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.inkPrimary
                            )
                            Text(
                                text = "选相册血氧仪照片、截屏，或直接粘贴家人消息",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.inkSecondary
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "打开智能识别",
                        tint = colors.postOxygen,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
