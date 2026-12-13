package com.warmoxygen.app.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.MedicationStatus
import com.warmoxygen.app.domain.ImageOxygenRecognizer
import com.warmoxygen.app.domain.ParsedOxygenDraft
import com.warmoxygen.app.domain.SmartOxygenParser
import com.warmoxygen.app.ui.theme.WarmTheme
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

sealed interface SharedImportPayload {
    data class SharedImage(val uri: Uri) : SharedImportPayload
    data class SharedText(val text: String) : SharedImportPayload
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartImportModalSheet(
    initialPayload: SharedImportPayload?,
    onDismiss: () -> Unit,
    onSaveDrafts: (List<ParsedOxygenDraft>) -> Unit,
    onFineTuneInGearRecorder: (ParsedOxygenDraft) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WarmTheme.colors.canvas,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
    ) {
        SmartImportContent(
            initialPayload = initialPayload,
            onDismiss = onDismiss,
            onSaveDrafts = onSaveDrafts,
            onFineTuneInGearRecorder = onFineTuneInGearRecorder
        )
    }
}

@Composable
private fun SmartImportContent(
    initialPayload: SharedImportPayload?,
    onDismiss: () -> Unit,
    onSaveDrafts: (List<ParsedOxygenDraft>) -> Unit,
    onFineTuneInGearRecorder: (ParsedOxygenDraft) -> Unit
) {
    val colors = WarmTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var inputText by remember { mutableStateOf("") }
    var drafts by remember { mutableStateOf<List<ParsedOxygenDraft>>(emptyList()) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRecognizing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var photoTimestampUsed by remember { mutableStateOf(false) }

    fun runTextParse(text: String, hint: String = "微信文字识别") {
        val result = SmartOxygenParser.parse(rawInput = text, sourceHint = hint)
        drafts = result.drafts
        photoTimestampUsed = false
        statusMessage = if (result.drafts.isEmpty() && text.isNotBlank()) {
            "未在文字中找到血氧数值（70–100），请检查是否包含具体数字。"
        } else null
    }

    fun runImageUriRecognition(uri: Uri) {
        scope.launch {
            isRecognizing = true
            statusMessage = null
            val outcome = runCatching {
                ImageOxygenRecognizer.recognizeFromUri(context, uri)
            }.getOrNull()
            isRecognizing = false
            if (outcome == null) {
                statusMessage = "读取图片失败，请重新选择或直接粘贴文字。"
                return@launch
            }
            previewBitmap = outcome.previewBitmap
            inputText = outcome.parseResult.rawText
            drafts = outcome.parseResult.drafts
            photoTimestampUsed = outcome.photoTimestampUsed
            if (drafts.isEmpty()) {
                statusMessage = "图片识别完成，但未提取到清晰的血氧数字（可核对下方识别文字或手动微调）。"
            }
        }
    }

    fun runBitmapRecognition(bitmap: Bitmap) {
        scope.launch {
            isRecognizing = true
            statusMessage = null
            val outcome = runCatching {
                ImageOxygenRecognizer.recognizeBitmap(bitmap)
            }.getOrNull()
            isRecognizing = false
            if (outcome == null) {
                statusMessage = "拍照识别失败，请重试。"
                return@launch
            }
            previewBitmap = outcome.previewBitmap
            inputText = outcome.parseResult.rawText
            drafts = outcome.parseResult.drafts
            photoTimestampUsed = false
            if (drafts.isEmpty()) {
                statusMessage = "画面光线较暗未能读出数字，建议对准血氧仪屏幕重试。"
            }
        }
    }

    // Auto-run when opened via WeChat Share Intent
    LaunchedEffect(initialPayload) {
        when (initialPayload) {
            is SharedImportPayload.SharedImage -> runImageUriRecognition(initialPayload.uri)
            is SharedImportPayload.SharedText -> {
                inputText = initialPayload.text
                runTextParse(initialPayload.text, "微信分享文字")
            }
            null -> Unit
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) runImageUriRecognition(uri)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) runBitmapRecognition(bitmap)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = colors.postOxygen,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "智能识图 & 微信文字速录",
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.inkPrimary
                    )
                }
                Text(
                    text = "纯本地离线识别，保护隐私；也支持微信直接「分享」到暖氧手记",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭智能导入",
                    tint = colors.inkSecondary
                )
            }
        }

        // 3 Primary Import Triggers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ImportActionTile(
                icon = Icons.Rounded.PhotoLibrary,
                label = "相册识图",
                sub = "血氧仪/截图",
                accent = colors.postOxygen,
                soft = colors.postOxygenSoft,
                onClick = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier.weight(1f)
            )
            ImportActionTile(
                icon = Icons.Rounded.CameraAlt,
                label = "拍照识别",
                sub = "对准屏幕拍",
                accent = colors.preOxygen,
                soft = colors.preOxygenSoft,
                onClick = { cameraLauncher.launch(null) },
                modifier = Modifier.weight(1f)
            )
            ImportActionTile(
                icon = Icons.Rounded.ContentPaste,
                label = "粘贴文字",
                sub = "读剪贴板",
                accent = colors.positive,
                soft = colors.positiveSoft,
                onClick = {
                    val clip = clipboard.getText()?.text?.trim().orEmpty()
                    if (clip.isBlank()) {
                        statusMessage = "剪贴板里暂时没有文字，可以先在微信里复制家人的消息。"
                    } else {
                        previewBitmap = null
                        inputText = clip
                        runTextParse(clip, "微信剪贴板")
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }

        // Image preview thumbnail (if recognizing a photo)
        previewBitmap?.let { bmp ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.card,
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "待识别图片预览",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isRecognizing) "正在本地识别血氧数字…" else "已载入图片",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary
                        )
                        Text(
                            text = if (photoTimestampUsed) "已自动读取照片拍摄时间作为参考" else "识别结果可在下方核对或微调",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary
                        )
                    }
                    if (isRecognizing) {
                        CircularProgressIndicator(
                            color = colors.postOxygen,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // Editable WeChat Text / OCR Output Box
        OutlinedTextField(
            value = inputText,
            onValueChange = { inputText = it },
            label = { Text("微信聊天文字 / 识图原文") },
            placeholder = { Text("粘贴家人发来的文字，如：上午9点半 吸氧前91，10:30吸氧后97，按时吃药了") },
            minLines = 2,
            maxLines = 4,
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.postOxygen,
                unfocusedBorderColor = colors.border,
                focusedContainerColor = colors.card,
                unfocusedContainerColor = colors.card
            ),
            modifier = Modifier.fillMaxWidth()
        )

        if (inputText.isNotBlank()) {
            OutlinedButton(
                onClick = { runTextParse(inputText) },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "重新解析上方文字",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.inkPrimary
                )
            }
        }

        // Friendly Status Hint
        statusMessage?.let { msg ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceSoft,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        // Parsed Drafts List
        if (drafts.isNotEmpty()) {
            Text(
                text = "已识别到 ${drafts.size} 条血氧记录（点选可快速调整）",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.inkPrimary
            )

            drafts.forEachIndexed { idx, draft ->
                ParsedDraftCard(
                    draft = draft,
                    photoTimestampUsed = photoTimestampUsed,
                    showRemove = drafts.size > 1,
                    onUpdate = { updated ->
                        drafts = drafts.toMutableList().also { it[idx] = updated }
                    },
                    onRemove = {
                        drafts = drafts.toMutableList().also { it.removeAt(idx) }
                    },
                    onFineTuneGear = { onFineTuneInGearRecorder(draft) }
                )
            }

            Button(
                onClick = { onSaveDrafts(drafts) },
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.postOxygen,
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
                Text(
                    text = if (drafts.size == 1) "确认保存这条血氧记录" else "一键保存全部 ${drafts.size} 条记录",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}

@Composable
private fun ImportActionTile(
    icon: ImageVector,
    label: String,
    sub: String,
    accent: Color,
    soft: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = WarmTheme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = colors.card,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(soft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.inkPrimary
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkMuted
            )
        }
    }
}

@Composable
private fun ParsedDraftCard(
    draft: ParsedOxygenDraft,
    photoTimestampUsed: Boolean,
    showRemove: Boolean,
    onUpdate: (ParsedOxygenDraft) -> Unit,
    onRemove: () -> Unit,
    onFineTuneGear: () -> Unit
) {
    val colors = WarmTheme.colors
    val isPre = draft.phase == MeasurementPhase.PRE_OXYGEN
    val accent = if (isPre) colors.preOxygen else colors.postOxygen
    val accentSoft = if (isPre) colors.preOxygenSoft else colors.postOxygenSoft
    val today = remember { LocalDate.now() }
    val dateLabel = when (draft.date) {
        today -> "今天"
        today.minusDays(1) -> "昨天"
        today.minusDays(2) -> "前天"
        else -> draft.date.format(DateTimeFormatter.ofPattern("M月d日"))
    }

    WarmCard(contentPadding = 16.dp, cornerRadius = 22.dp) {
        // Row 1: Phase toggle + Remove
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceSoft)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MeasurementPhase.entries.forEach { p ->
                    val selected = draft.phase == p
                    val pColor = if (p == MeasurementPhase.PRE_OXYGEN) colors.preOxygen else colors.postOxygen
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) pColor else Color.Transparent)
                            .clickable { onUpdate(draft.copy(phase = p, phaseDetectedFromText = true)) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = p.label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (selected) Color.White else colors.inkSecondary
                        )
                    }
                }
            }

            if (!draft.phaseDetectedFromText) {
                Text(
                    text = "请确认前后",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.postOxygen
                )
            } else if (showRemove) {
                IconButton(onClick = onRemove, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "移除此条",
                        tint = colors.inkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Row 2: Zoomed upright oximeter thumbnail (if from photo) + detected date/time + SpO2 stepper
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                draft.cropBitmap?.let { crop ->
                    Image(
                        bitmap = crop.asImageBitmap(),
                        contentDescription = "已扶正放大的血氧仪屏幕",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                Column {
                    Text(
                        text = "$dateLabel ${draft.formattedTime}",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary
                    )
                    val timeOrigin = when {
                        draft.matchSummary.isNotBlank() -> draft.matchSummary
                        draft.timeDetectedFromText -> "识别自消息时间"
                        photoTimestampUsed -> "识别自照片时间"
                        else -> "默认当前时间"
                    }
                    Text(
                        text = timeOrigin,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (draft.needsManualNumberCheck) colors.postOxygen else colors.inkMuted
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = { if (draft.spo2 > 70) onUpdate(draft.copy(spo2 = draft.spo2 - 1)) },
                    shape = CircleShape,
                    color = colors.surfaceSoft,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Remove, contentDescription = "血氧减1%", tint = colors.inkPrimary, modifier = Modifier.size(16.dp))
                    }
                }

                Text(
                    text = "${draft.spo2}%",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = accent
                )

                Surface(
                    onClick = { if (draft.spo2 < 100) onUpdate(draft.copy(spo2 = draft.spo2 + 1)) },
                    shape = CircleShape,
                    color = accentSoft,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, contentDescription = "血氧加1%", tint = accent, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Row 2b: Simultaneous Heart Rate quick stepper (PR bpm)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.canvas.copy(alpha = 0.75f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = colors.attention,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "同步心率",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.inkSecondary
                )
            }

            if (draft.pulseBpm != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { if (draft.pulseBpm > 40) onUpdate(draft.copy(pulseBpm = draft.pulseBpm - 1)) },
                        shape = CircleShape,
                        color = colors.surfaceSoft,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Remove, contentDescription = "心率减1", tint = colors.inkPrimary, modifier = Modifier.size(14.dp))
                        }
                    }
                    Text(
                        text = "${draft.pulseBpm} 次/分",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.attention
                    )
                    Surface(
                        onClick = { if (draft.pulseBpm < 180) onUpdate(draft.copy(pulseBpm = draft.pulseBpm + 1)) },
                        shape = CircleShape,
                        color = colors.attentionSoft,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Add, contentDescription = "心率加1", tint = colors.attention, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            } else {
                Surface(
                    onClick = { onUpdate(draft.copy(pulseBpm = 85)) },
                    shape = RoundedCornerShape(10.dp),
                    color = colors.attentionSoft
                ) {
                    Text(
                        text = "+ 补记心率",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.attention,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Row 3: Quick Medication Status + Gear Fine-Tune button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val medNext = when (draft.medicationStatus) {
                    MedicationStatus.NONE -> MedicationStatus.TAKEN
                    MedicationStatus.TAKEN -> MedicationStatus.ADJUSTED
                    MedicationStatus.ADJUSTED -> MedicationStatus.NONE
                }
                Surface(
                    onClick = { onUpdate(draft.copy(medicationStatus = medNext)) },
                    shape = RoundedCornerShape(10.dp),
                    color = when (draft.medicationStatus) {
                        MedicationStatus.NONE -> colors.surfaceSoft
                        MedicationStatus.TAKEN -> colors.positiveSoft
                        MedicationStatus.ADJUSTED -> colors.postOxygenSoft
                    }
                ) {
                    Text(
                        text = draft.medicationStatus.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = when (draft.medicationStatus) {
                            MedicationStatus.NONE -> colors.inkSecondary
                            MedicationStatus.TAKEN -> colors.positive
                            MedicationStatus.ADJUSTED -> colors.postOxygen
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Surface(
                onClick = onFineTuneGear,
                shape = RoundedCornerShape(10.dp),
                color = colors.canvas,
                border = BorderStroke(1.dp, colors.border)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = colors.inkSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "齿轮微调时间",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.inkPrimary
                    )
                }
            }
        }
    }
}
