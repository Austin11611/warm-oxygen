package com.warmoxygen.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warmoxygen.app.data.FeelingTag
import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.MedicationStatus
import com.warmoxygen.app.data.OxygenRecord
import com.warmoxygen.app.domain.ParsedOxygenDraft
import com.warmoxygen.app.ui.theme.WarmTheme
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickRecordModalSheet(
    initialPhase: MeasurementPhase,
    editingRecord: OxygenRecord?,
    prefillDraft: ParsedOxygenDraft? = null,
    autoExpandPulse: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (
        date: LocalDate,
        hour: Int,
        minute: Int,
        phase: MeasurementPhase,
        spo2: Int,
        pulseBpm: Int?,
        medicationStatus: MedicationStatus,
        feeling: FeelingTag,
        note: String,
        editing: OxygenRecord?
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WarmTheme.colors.canvas,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    ) {
        QuickRecordContent(
            initialPhase = initialPhase,
            editingRecord = editingRecord,
            prefillDraft = prefillDraft,
            autoExpandPulse = autoExpandPulse,
            onClose = onDismiss,
            onSave = onSave,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickRecordContent(
    initialPhase: MeasurementPhase,
    editingRecord: OxygenRecord?,
    prefillDraft: ParsedOxygenDraft? = null,
    autoExpandPulse: Boolean = false,
    onClose: (() -> Unit)?,
    onSave: (
        date: LocalDate,
        hour: Int,
        minute: Int,
        phase: MeasurementPhase,
        spo2: Int,
        pulseBpm: Int?,
        medicationStatus: MedicationStatus,
        feeling: FeelingTag,
        note: String,
        editing: OxygenRecord?
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = WarmTheme.colors
    val nowTime = remember { LocalTime.now() }

    var phase by remember(initialPhase, editingRecord, prefillDraft) {
        mutableStateOf(editingRecord?.resolvedPhase() ?: prefillDraft?.phase ?: initialPhase)
    }
    var selectedDate by remember(editingRecord, prefillDraft) {
        mutableStateOf(
            editingRecord?.let { LocalDate.ofEpochDay(it.dateEpochDay) }
                ?: prefillDraft?.date
                ?: LocalDate.now()
        )
    }
    var selectedHour by remember(editingRecord, prefillDraft) {
        mutableIntStateOf(editingRecord?.measuredHour ?: prefillDraft?.hour ?: nowTime.hour)
    }
    var selectedMinute by remember(editingRecord, prefillDraft) {
        mutableIntStateOf(editingRecord?.measuredMinute ?: prefillDraft?.minute ?: nowTime.minute)
    }
    var spo2 by remember(editingRecord, initialPhase, prefillDraft) {
        mutableIntStateOf(
            editingRecord?.spo2
                ?: prefillDraft?.spo2
                ?: if (initialPhase == MeasurementPhase.PRE_OXYGEN) 92 else 97
        )
    }
    val initialPulse = editingRecord?.pulseBpm ?: prefillDraft?.pulseBpm
    var recordPulse by remember(editingRecord, prefillDraft, autoExpandPulse) {
        mutableStateOf(autoExpandPulse || initialPulse != null || (editingRecord == null && prefillDraft == null))
    }
    var pulseBpm by remember(editingRecord, prefillDraft) {
        mutableIntStateOf(initialPulse ?: 86)
    }
    var medicationStatus by remember(editingRecord, prefillDraft) {
        mutableStateOf(
            editingRecord?.resolvedMedication()
                ?: prefillDraft?.medicationStatus
                ?: MedicationStatus.NONE
        )
    }
    var selectedFeeling by remember(editingRecord, prefillDraft) {
        mutableStateOf(
            editingRecord?.resolvedFeeling()
                ?: prefillDraft?.feeling
                ?: FeelingTag.CALM
        )
    }
    var note by remember(editingRecord, prefillDraft) {
        mutableStateOf(editingRecord?.note ?: prefillDraft?.note ?: "")
    }

    val accentColor = if (phase == MeasurementPhase.PRE_OXYGEN) colors.preOxygen else colors.postOxygen
    val accentSoft = if (phase == MeasurementPhase.PRE_OXYGEN) colors.preOxygenSoft else colors.postOxygenSoft
    val presets = if (phase == MeasurementPhase.PRE_OXYGEN) {
        listOf(88, 90, 92, 94, 96)
    } else {
        listOf(93, 95, 96, 97, 98, 99)
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Header Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = if (editingRecord != null) "修改本次血氧记录" else "记一条血氧检测",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.inkPrimary
                )
                Text(
                    text = "无需配对闭环，随时记下每一次测得的时间与数值",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary
                )
            }
            if (onClose != null) {
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭记录弹窗",
                        tint = colors.inkSecondary
                    )
                }
            }
        }

        // Step 1: Phase Switcher (吸氧前 / 吸氧后)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surfaceSoft)
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MeasurementPhase.entries.forEach { option ->
                val isSelected = phase == option
                val optAccent = if (option == MeasurementPhase.PRE_OXYGEN) colors.preOxygen else colors.postOxygen
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) optAccent else Color.Transparent)
                        .clickable {
                            phase = option
                            if (editingRecord == null) {
                                spo2 = if (option == MeasurementPhase.PRE_OXYGEN) 92 else 97
                            }
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (option == MeasurementPhase.PRE_OXYGEN) "吸氧前 / 静息" else "吸氧后测量",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (isSelected) Color.White else colors.inkSecondary
                    )
                }
            }
        }

        // Step 2: Mechanical Gear-Wheel Date & Time Picker
        WarmGearTimePicker(
            selectedDate = selectedDate,
            selectedHour = selectedHour,
            selectedMinute = selectedMinute,
            accentColor = accentColor,
            onDateChange = { selectedDate = it },
            onHourChange = { selectedHour = it },
            onMinuteChange = { selectedMinute = it },
            onResetToNow = {
                val now = LocalTime.now()
                selectedDate = LocalDate.now()
                selectedHour = now.hour
                selectedMinute = now.minute
            }
        )

        // Step 3: Single Tactile SpO2 Picker
        Spo2TactilePicker(
            title = "${phase.label}血氧值",
            subtitle = "点按加减号、滑动刻度或直接点常用数值",
            value = spo2,
            accentColor = accentColor,
            accentSoft = accentSoft,
            presets = presets,
            onValueChange = { spo2 = it }
        )

        // Step 3b: Simultaneous Heart Rate Picker (PR bpm)
        PulseTactilePicker(
            enabled = recordPulse,
            value = pulseBpm,
            onToggleEnabled = { recordPulse = !recordPulse },
            onValueChange = { pulseBpm = it }
        )

        // Step 4: Medication Status (for observing drug efficacy)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Medication,
                    contentDescription = null,
                    tint = colors.postOxygen,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "用药标记（方便观察药效变化）",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inkPrimary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MedicationStatus.entries.forEach { status ->
                    SelectableWarmChip(
                        label = status.label,
                        selected = medicationStatus == status,
                        accentColor = if (status == MedicationStatus.ADJUSTED) colors.postOxygen else colors.positive,
                        accentSoft = if (status == MedicationStatus.ADJUSTED) colors.postOxygenSoft else colors.positiveSoft,
                        onClick = { medicationStatus = status },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Gentle Feeling Tags
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "当时体感",
                style = MaterialTheme.typography.titleMedium,
                color = colors.inkPrimary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FeelingTag.entries.forEach { tag ->
                    SelectableWarmChip(
                        label = tag.label,
                        selected = selectedFeeling == tag,
                        accentColor = accentColor,
                        accentSoft = accentSoft,
                        onClick = { selectedFeeling = tag }
                    )
                }
            }
        }

        // Optional Note (medicine name, time after taking pills, symptoms)
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("用药或状态备注（选填）") },
            placeholder = { Text("例如：早饭后服药2小时复测，呼吸顺畅") },
            singleLine = false,
            maxLines = 2,
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = accentColor,
                unfocusedBorderColor = colors.border,
                focusedContainerColor = colors.card,
                unfocusedContainerColor = colors.card
            ),
            modifier = Modifier.fillMaxWidth()
        )

        // Primary Save CTA
        Button(
            onClick = {
                onSave(
                    selectedDate,
                    selectedHour,
                    selectedMinute,
                    phase,
                    spo2,
                    if (recordPulse) pulseBpm else null,
                    medicationStatus,
                    selectedFeeling,
                    note,
                    editingRecord
                )
            },
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            val pulseLabel = if (recordPulse) " · 心率$pulseBpm" else ""
            Text(
                text = if (editingRecord != null) {
                    "保存修改（${"%02d:%02d".format(selectedHour, selectedMinute)} · $spo2%$pulseLabel）"
                } else {
                    "保存${phase.label} ${spo2}%$pulseLabel"
                },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

@Composable
private fun PulseTactilePicker(
    enabled: Boolean,
    value: Int,
    onToggleEnabled: () -> Unit,
    onValueChange: (Int) -> Unit
) {
    val colors = WarmTheme.colors
    val haptic = LocalHapticFeedback.current
    val presets = listOf(70, 80, 90, 100, 110)

    WarmCard(
        modifier = if (!enabled) {
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .clickable(onClick = onToggleEnabled)
        } else {
            Modifier.fillMaxWidth()
        },
        contentPadding = 16.dp,
        cornerRadius = 22.dp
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
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = colors.attention,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = "同步心率（次/分）",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary
                    )
                    Text(
                        text = if (enabled) "拨动滑块或点按加减号设置心率" else "此条暂未记录心率，轻点右侧立即补录",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.inkMuted
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = onToggleEnabled,
                shape = RoundedCornerShape(12.dp),
                color = if (enabled) colors.surfaceSoft else colors.attention,
                border = if (enabled) BorderStroke(1.dp, colors.border) else null
            ) {
                Text(
                    text = if (enabled) "暂不记录" else "+ 补录心率",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (enabled) colors.inkSecondary else Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }

        if (enabled) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = {
                        if (value > 40) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onValueChange(value - 1)
                        }
                    },
                    shape = CircleShape,
                    color = colors.surfaceSoft,
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = "心率减1" }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Remove, contentDescription = null, tint = colors.inkPrimary)
                    }
                }

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "$value",
                        style = MaterialTheme.typography.displayMedium,
                        color = colors.attention
                    )
                    Text(
                        text = "次/分",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.attention.copy(alpha = 0.8f),
                        modifier = Modifier.padding(bottom = 6.dp, start = 4.dp)
                    )
                }

                Surface(
                    onClick = {
                        if (value < 180) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onValueChange(value + 1)
                        }
                    },
                    shape = CircleShape,
                    color = colors.attentionSoft,
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = "心率加1" }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = colors.attention)
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Slider(
                value = value.toFloat(),
                onValueChange = {
                    val next = it.roundToInt().coerceIn(40, 180)
                    if (next != value) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onValueChange(next)
                    }
                },
                valueRange = 40f..180f,
                colors = SliderDefaults.colors(
                    thumbColor = colors.attention,
                    activeTrackColor = colors.attention,
                    inactiveTrackColor = colors.surfaceSoft
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { preset ->
                    val active = value == preset
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) colors.attention else colors.surfaceSoft)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onValueChange(preset)
                            }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "$preset",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (active) Color.White else colors.inkSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Spo2TactilePicker(
    title: String,
    subtitle: String,
    value: Int,
    accentColor: Color,
    accentSoft: Color,
    presets: List<Int>,
    onValueChange: (Int) -> Unit
) {
    val colors = WarmTheme.colors
    val haptic = LocalHapticFeedback.current

    WarmCard(contentPadding = 16.dp, cornerRadius = 22.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.inkPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkMuted
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(accentSoft)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "SpO₂",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = accentColor
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                onClick = {
                    if (value > 75) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onValueChange(value - 1)
                    }
                },
                shape = CircleShape,
                color = colors.surfaceSoft,
                modifier = Modifier
                    .size(52.dp)
                    .semantics { contentDescription = "${title}减1%" }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = null,
                        tint = colors.inkPrimary
                    )
                }
            }

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "$value",
                    style = MaterialTheme.typography.displayLarge,
                    color = accentColor
                )
                Text(
                    text = "%",
                    style = MaterialTheme.typography.headlineSmall,
                    color = accentColor.copy(alpha = 0.8f),
                    modifier = Modifier.padding(bottom = 8.dp, start = 2.dp)
                )
            }

            Surface(
                onClick = {
                    if (value < 100) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onValueChange(value + 1)
                    }
                },
                shape = CircleShape,
                color = accentSoft,
                modifier = Modifier
                    .size(52.dp)
                    .semantics { contentDescription = "${title}加1%" }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = accentColor
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Slider(
            value = value.toFloat(),
            onValueChange = {
                val next = it.roundToInt().coerceIn(75, 100)
                if (next != value) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onValueChange(next)
                }
            },
            valueRange = 75f..100f,
            steps = 24,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = colors.surfaceSoft
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            presets.forEach { preset ->
                val active = value == preset
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) accentColor else colors.surfaceSoft)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onValueChange(preset)
                        }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$preset%",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (active) Color.White else colors.inkSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectableWarmChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    accentSoft: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = WarmTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accentSoft else colors.card,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accentColor else colors.border
        ),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (selected) accentColor else colors.inkSecondary,
                maxLines = 1
            )
        }
    }
}
