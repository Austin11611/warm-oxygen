package com.warmoxygen.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.MedicationStatus
import com.warmoxygen.app.data.OxygenRecord
import com.warmoxygen.app.domain.FiveDayGroup
import com.warmoxygen.app.ui.components.SectionHeader
import com.warmoxygen.app.ui.components.WarmCard
import com.warmoxygen.app.ui.theme.WarmTheme
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HistoryListSection(
    groups: List<FiveDayGroup>,
    onEditRecord: (OxygenRecord) -> Unit,
    onQuickBackfillPulse: (OxygenRecord) -> Unit = onEditRecord,
    onDeleteRecord: (OxygenRecord) -> Unit,
    onShareToDoctor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = WarmTheme.colors
    var pendingDelete by remember { mutableStateOf<OxygenRecord?>(null) }
    val dateFmt = remember { DateTimeFormatter.ofPattern("M月d日 E") }

    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = colors.card,
            title = { Text("删除这条检测记录？", color = colors.inkPrimary) },
            text = {
                Text(
                    "删除后将无法恢复，曲线图与 5 天对比图也会同步更新。",
                    color = colors.inkSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete?.let(onDeleteRecord)
                        pendingDelete = null
                    }
                ) {
                    Text("确认删除", color = colors.attention, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("先留着", color = colors.inkSecondary)
                }
            }
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(
            title = "每日多次测量明细",
            subtitle = "按每 5 天一组归档，复诊时可直接分享给医生看药效",
            trailing = {
                OutlinedButton(
                    onClick = onShareToDoctor,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        tint = colors.postOxygen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "复诊摘要",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.inkPrimary
                    )
                }
            }
        )

        if (groups.isEmpty()) {
            WarmCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "还没有血氧手记，点按「记吸氧前」或「记吸氧后」开始记录每一次检测吧。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary
                )
            }
            return
        }

        groups.reversed().forEach { group ->
            val groupRecords = group.slots
                .mapNotNull { it.summary }
                .flatMap { it.records }
                .sortedByDescending { it.timestampMillis }

            if (groupRecords.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceSoft)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = group.titleLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.inkPrimary
                        )
                    }
                    val preStr = group.avgPreSpo2?.let { String.format(Locale.US, "前%.1f%%", it) } ?: ""
                    val postStr = group.avgPostSpo2?.let { String.format(Locale.US, "后%.1f%%", it) } ?: ""
                    Text(
                        text = listOf(preStr, postStr).filter { it.isNotEmpty() }.joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.inkSecondary
                    )
                }

                groupRecords.forEach { rec ->
                    val date = LocalDate.ofEpochDay(rec.dateEpochDay)
                    val isPre = rec.resolvedPhase() == MeasurementPhase.PRE_OXYGEN
                    val phaseColor = if (isPre) colors.preOxygen else colors.postOxygen
                    val phaseSoft = if (isPre) colors.preOxygenSoft else colors.postOxygenSoft
                    val medStatus = rec.resolvedMedication()

                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.card,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onEditRecord(rec) }
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "${date.format(dateFmt)} ${rec.formattedTime}",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.inkPrimary
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(phaseSoft)
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = rec.resolvedPhase().label,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = phaseColor
                                        )
                                    }
                                    if (medStatus != MedicationStatus.NONE) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    if (medStatus == MedicationStatus.ADJUSTED) colors.postOxygenSoft else colors.positiveSoft
                                                )
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = medStatus.label,
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (medStatus == MedicationStatus.ADJUSTED) colors.postOxygen else colors.positive
                                            )
                                        }
                                    }
                                }

                                Row {
                                    IconButton(
                                        onClick = { onEditRecord(rec) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "编辑记录",
                                            tint = colors.inkMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { pendingDelete = rec },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "删除记录",
                                            tint = colors.inkMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "${rec.spo2}",
                                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                            color = phaseColor
                                        )
                                        Text(
                                            text = "% SpO₂",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.inkMuted,
                                            modifier = Modifier.padding(bottom = 3.dp)
                                        )
                                    }

                                    val bpm = rec.pulseBpm
                                    if (bpm != null) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(colors.attentionSoft)
                                                .padding(horizontal = 9.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Favorite,
                                                contentDescription = null,
                                                tint = colors.attention,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "$bpm 次/分",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = colors.attention
                                            )
                                        }
                                    } else {
                                        Surface(
                                            onClick = { onQuickBackfillPulse(rec) },
                                            shape = RoundedCornerShape(10.dp),
                                            color = colors.attentionSoft.copy(alpha = 0.72f),
                                            border = BorderStroke(1.dp, colors.attention.copy(alpha = 0.35f))
                                        ) {
                                            Text(
                                                text = "+ 补录心率",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = colors.attention,
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.surfaceSoft)
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = rec.resolvedFeeling().label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.inkSecondary
                                    )
                                }
                            }

                            if (rec.note.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "“${rec.note}”",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.inkSecondary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
