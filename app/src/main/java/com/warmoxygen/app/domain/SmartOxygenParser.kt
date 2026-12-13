package com.warmoxygen.app.domain

import android.graphics.Bitmap
import com.warmoxygen.app.data.FeelingTag
import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.MedicationStatus
import java.time.LocalDate
import java.time.LocalTime

data class OcrLineItem(
    val text: String,
    /** Normalized coordinates in 0f..1f relative to image width/height */
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val cropBitmap: Bitmap? = null
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val height: Float get() = (bottom - top).coerceAtLeast(0.001f)
    val width: Float get() = (right - left).coerceAtLeast(0.001f)
}

data class ParsedOxygenDraft(
    val id: Int,
    val date: LocalDate,
    val hour: Int,
    val minute: Int,
    val phase: MeasurementPhase,
    val phaseDetectedFromText: Boolean,
    val spo2: Int,
    val pulseBpm: Int? = null,
    val medicationStatus: MedicationStatus = MedicationStatus.NONE,
    val feeling: FeelingTag = FeelingTag.CALM,
    val note: String = "",
    val timeDetectedFromText: Boolean = false,
    val matchSummary: String = "",
    val cropBitmap: Bitmap? = null,
    val needsManualNumberCheck: Boolean = false
) {
    val formattedTime: String
        get() = "%02d:%02d".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
}

data class SmartParseResult(
    val rawText: String,
    val drafts: List<ParsedOxygenDraft>,
    val sourceHint: String
)

/**
 * Offline, privacy-first parser engineered for:
 * 1) Mixed WeChat chat screenshots containing BOTH text bubbles AND embedded oximeter photos
 * 2) Direct pulse oximeter photos (LED/OLED SpO2 + PR screens)
 * 3) Pasted or shared WeChat text messages (single or multiple readings)
 */
object SmartOxygenParser {

    private val spo2StandaloneRegex = Regex("(?<!\\d)([789]\\d|100)(?!\\d)")

    /**
     * Public helper used by ImageOxygenRecognizer when evaluating 4-way rotated OLED screen crops.
     */
    fun parseOximeterFromLines(
        lines: List<OcrLineItem>,
        date: LocalDate = LocalDate.now(),
        time: LocalTime = LocalTime.now()
    ): ParsedOxygenDraft? {
        val normalized = lines.map { it.copy(text = normalizeText(it.text)) }.filter { it.text.isNotBlank() }
        if (normalized.isEmpty()) return null
        return parseOximeterCluster(normalized, date, time, timeDetected = false)
    }

    /**
     * Spatial + contextual parser for OCR output with 2D bounding boxes (ideal for WeChat screenshots
     * containing both text bubbles and embedded oximeter photo thumbnails).
     */
    fun parseOcrLayout(
        lines: List<OcrLineItem>,
        isTallScreenshot: Boolean,
        fallbackDate: LocalDate = LocalDate.now(),
        fallbackTime: LocalTime = LocalTime.now(),
        sourceHint: String = "截图智能识别"
    ): SmartParseResult {
        if (lines.isEmpty()) {
            return SmartParseResult("", emptyList(), sourceHint)
        }

        val normalizedLines = lines
            .map { it.copy(text = normalizeText(it.text)) }
            .filter { it.text.isNotBlank() }

        val looksLikeWeChat = isTallScreenshot || detectWeChatScreenshotCues(normalizedLines)

        // 1. Filter out phone status bar (battery %, signal, phone clock) & WeChat header/footer chrome
        val contentLines = if (looksLikeWeChat) {
            filterScreenshotChrome(normalizedLines)
        } else {
            normalizedLines
        }

        val rawSummaryText = contentLines.joinToString("\n") { it.text }
        if (contentLines.isEmpty()) {
            return SmartParseResult("", emptyList(), sourceHint)
        }

        // 2. If this is NOT a chat screenshot and looks like a standalone oximeter photo, use dedicated oximeter parser
        if (!looksLikeWeChat && looksLikeOximeterDisplay(rawSummaryText)) {
            val oxDraft = parseOximeterCluster(
                lines = contentLines,
                date = extractDateOrNull(rawSummaryText, fallbackDate) ?: fallbackDate,
                time = extractTime(rawSummaryText, fallbackTime).first,
                timeDetected = extractTime(rawSummaryText, fallbackTime).second
            )
            if (oxDraft != null) {
                return SmartParseResult(rawSummaryText, listOf(oxDraft), "血氧仪识图")
            }
        }

        // 3. Group spatially close OCR lines into visual "blocks" (timestamp divider, text bubble, or embedded photo)
        val sorted = contentLines.sortedWith(compareBy<OcrLineItem>({ it.top }, { it.left }))
        val blocks = groupIntoVisualBlocks(sorted)

        // 4. Walk top-to-bottom like a human reading a WeChat conversation!
        var activeDate = fallbackDate
        var activeTime = fallbackTime
        var activeTimeDetected = false

        data class PendingContext(
            val phase: MeasurementPhase?,
            val med: MedicationStatus,
            val feeling: FeelingTag,
            val note: String,
            val bottomY: Float
        )

        var pendingContext: PendingContext? = null
        val drafts = mutableListOf<ParsedOxygenDraft>()
        val draftBottomYs = mutableListOf<Float>()

        for (block in blocks) {
            val blockText = block.joinToString("\n") { it.text }.trim()
            if (blockText.isBlank()) continue
            val blockTop = block.minOf { it.top }
            val blockBottom = block.maxOf { it.bottom }

            // A) Centered WeChat timestamp divider (e.g. "昨天 14:20", "10:35", "12月10日 下午3:15")
            if (looksLikeWeChat && isTimestampDividerBlock(block, blockText)) {
                val parsedDate = extractDateOrNull(blockText, fallbackDate)
                if (parsedDate != null) activeDate = parsedDate
                val (parsedTime, foundTime) = extractTime(blockText, activeTime)
                if (foundTime) {
                    activeTime = parsedTime
                    activeTimeDetected = true
                }
                // A new time section resets stale pending context
                pendingContext = null
                continue
            }

            // B) Embedded Oximeter Photo Block inside the chat screenshot!
            val manualPlaceholder = block.firstOrNull { it.text == "OXIMETER_MANUAL_CHECK" }
            if (manualPlaceholder != null) {
                val ctx = pendingContext?.takeIf { blockTop - it.bottomY < 0.34f }
                val placeholderDraft = ParsedOxygenDraft(
                    id = drafts.size + 1,
                    date = activeDate,
                    hour = activeTime.hour,
                    minute = activeTime.minute,
                    phase = ctx?.phase ?: MeasurementPhase.PRE_OXYGEN,
                    phaseDetectedFromText = ctx?.phase != null,
                    spo2 = if (ctx?.phase == MeasurementPhase.POST_OXYGEN) 96 else 92,
                    pulseBpm = 90,
                    medicationStatus = ctx?.med ?: MedicationStatus.NONE,
                    feeling = ctx?.feeling ?: FeelingTag.CALM,
                    note = ctx?.note.orEmpty(),
                    timeDetectedFromText = activeTimeDetected,
                    matchSummary = "检测到血氧仪照片 · 请对照小图核对数值",
                    cropBitmap = manualPlaceholder.cropBitmap,
                    needsManualNumberCheck = true
                )
                drafts.add(placeholderDraft)
                draftBottomYs.add(blockBottom)
                pendingContext = null
                continue
            }

            if (isOximeterPhotoBlock(block, blockText)) {
                val oxDraft = parseOximeterCluster(
                    lines = block,
                    date = activeDate,
                    time = activeTime,
                    timeDetected = activeTimeDetected
                )
                if (oxDraft != null) {
                    val cropBmp = block.firstNotNullOfOrNull { it.cropBitmap }
                    // Merge with forward context from text bubble right above (e.g. "吸氧前" or "吸氧一分钟")
                    val ctx = pendingContext?.takeIf { blockTop - it.bottomY < 0.34f }
                    val merged = applyContextToDraft(
                        draft = oxDraft.copy(cropBitmap = cropBmp),
                        phaseOverride = ctx?.phase,
                        medOverride = ctx?.med ?: MedicationStatus.NONE,
                        feelingOverride = ctx?.feeling ?: FeelingTag.CALM,
                        extraNote = ctx?.note.orEmpty(),
                        sourceTag = if (ctx != null) "聊天文字 + 血氧仪照片" else "聊天内血氧仪照片"
                    )
                    drafts.add(merged.copy(id = drafts.size + 1))
                    draftBottomYs.add(blockBottom)
                    pendingContext = null
                    continue
                }
            }

            // C) Regular Chat Text Bubble
            val blockDate = extractDateOrNull(blockText, fallbackDate) ?: activeDate
            val (blockTime, blockTimeFound) = extractTime(blockText, activeTime)
            val parsedFromText = parseTextBlockToDrafts(
                blockText = blockText,
                baseDate = blockDate,
                baseTime = if (blockTimeFound) blockTime else activeTime,
                inheritedTimeDetected = blockTimeFound || activeTimeDetected,
                fallbackDate = fallbackDate
            )

            if (parsedFromText.isNotEmpty()) {
                // Apply any waiting context if this text bubble only had a bare number like "96%"
                val ctx = pendingContext?.takeIf { blockTop - it.bottomY < 0.18f }
                parsedFromText.forEach { d ->
                    val enriched = if (ctx != null && !d.phaseDetectedFromText) {
                        applyContextToDraft(
                            draft = d,
                            phaseOverride = ctx.phase,
                            medOverride = ctx.med,
                            feelingOverride = ctx.feeling,
                            extraNote = ctx.note,
                            sourceTag = "聊天文字"
                        )
                    } else {
                        d.copy(matchSummary = d.matchSummary.ifBlank { "聊天文字" })
                    }
                    drafts.add(enriched.copy(id = drafts.size + 1))
                    draftBottomYs.add(blockBottom)
                }
                pendingContext = null
            } else {
                // Text bubble has NO SpO2 number — check if it explains 1 or 2 photos right above OR below!
                val (phase, phaseFound) = extractPhase(blockText)
                val med = extractMedication(blockText)
                val feeling = extractFeeling(blockText)
                val hasUsefulCue = phaseFound || med != MedicationStatus.NONE || feeling != FeelingTag.CALM || blockTimeFound

                // Dual-photo retrospective explanation: e.g. "晚上 18:00 左右前面没吸氧，后面吸氧的"
                val dualPreThenPost = Regex("(前面|第一张|先).*(没吸氧|未吸氧|吸氧前).*(后面|第二张|后).*(吸氧|吸完)").containsMatchIn(blockText)
                val dualPostThenPre = Regex("(前面|第一张|先).*(吸氧后|吸完|吸氧的).*(后面|第二张|后).*(没吸氧|未吸氧|吸氧前)").containsMatchIn(blockText)

                if ((dualPreThenPost || dualPostThenPre) && drafts.size >= 2) {
                    val idx1 = drafts.size - 2
                    val idx2 = drafts.size - 1
                    val p1 = if (dualPreThenPost) MeasurementPhase.PRE_OXYGEN else MeasurementPhase.POST_OXYGEN
                    val p2 = if (dualPreThenPost) MeasurementPhase.POST_OXYGEN else MeasurementPhase.PRE_OXYGEN
                    val d1 = applyTimeOverride(drafts[idx1], blockDate, blockTime, blockTimeFound)
                    val d2 = applyTimeOverride(drafts[idx2], blockDate, blockTime, blockTimeFound)
                    drafts[idx1] = applyContextToDraft(d1, p1, med, feeling, blockText.take(40), "血氧仪照片 + 聊天说明")
                    drafts[idx2] = applyContextToDraft(d2, p2, med, feeling, blockText.take(40), "血氧仪照片 + 聊天说明")
                    pendingContext = null
                } else if (hasUsefulCue) {
                    // Single-photo backward linking: e.g. photo right above followed by "晚上19:00没吸氧上完厕所"
                    val lastIdx = drafts.lastIndex
                    val lastDraft = drafts.getOrNull(lastIdx)
                    val lastBottom = draftBottomYs.getOrNull(lastIdx) ?: -1f
                    val canAttachBackward = lastDraft != null &&
                        (blockTop - lastBottom) < 0.28f &&
                        (!lastDraft.phaseDetectedFromText ||
                            (blockTimeFound && !lastDraft.timeDetectedFromText) ||
                            (med != MedicationStatus.NONE && lastDraft.medicationStatus == MedicationStatus.NONE))

                    if (canAttachBackward) {
                        val timeUpdated = applyTimeOverride(lastDraft, blockDate, blockTime, blockTimeFound)
                        drafts[lastIdx] = applyContextToDraft(
                            draft = timeUpdated,
                            phaseOverride = if (phaseFound && !lastDraft.phaseDetectedFromText) phase else null,
                            medOverride = med,
                            feelingOverride = feeling,
                            extraNote = blockText.take(40),
                            sourceTag = "血氧仪照片 + 聊天说明"
                        )
                        pendingContext = null
                    } else {
                        if (blockTimeFound) {
                            activeDate = blockDate
                            activeTime = blockTime
                            activeTimeDetected = true
                        }
                        // Store as forward context for the photo/reading immediately below
                        pendingContext = PendingContext(
                            phase = if (phaseFound) phase else null,
                            med = med,
                            feeling = feeling,
                            note = blockText.take(40),
                            bottomY = blockBottom
                        )
                    }
                }
            }
        }

        // Deduplicate near-identical drafts (e.g. if OCR pass overlapped)
        val deduped = deduplicateDrafts(drafts)

        return SmartParseResult(
            rawText = rawSummaryText,
            drafts = deduped,
            sourceHint = sourceHint
        )
    }

    /**
     * Text-only parser for copied/shared WeChat chat messages (also supports multi-line
     * contextual messages like "14:20\n刚吸完氧\n97").
     */
    fun parse(
        rawInput: String,
        fallbackDate: LocalDate = LocalDate.now(),
        fallbackTime: LocalTime = LocalTime.now(),
        sourceHint: String = "聊天文字"
    ): SmartParseResult {
        val cleaned = normalizeText(rawInput)
        if (cleaned.isBlank()) {
            return SmartParseResult(rawInput, emptyList(), sourceHint)
        }

        if (looksLikeOximeterDisplay(cleaned)) {
            val fakeLines = cleaned.lines().mapIndexed { i, t ->
                OcrLineItem(t, 0.2f, i * 0.1f, 0.8f, (i + 1) * 0.1f)
            }
            val oxDraft = parseOximeterCluster(
                lines = fakeLines,
                date = extractDateOrNull(cleaned, fallbackDate) ?: fallbackDate,
                time = extractTime(cleaned, fallbackTime).first,
                timeDetected = extractTime(cleaned, fallbackTime).second
            )
            if (oxDraft != null) {
                return SmartParseResult(rawInput.trim(), listOf(oxDraft), sourceHint)
            }
        }

        val globalDate = extractDateOrNull(cleaned, fallbackDate) ?: fallbackDate
        val globalMed = extractMedication(cleaned)
        val globalFeeling = extractFeeling(cleaned)

        val rawLines = cleaned.split("\n").map { it.trim() }.filter { it.isNotBlank() }
        val drafts = mutableListOf<ParsedOxygenDraft>()
        var activeDate = globalDate
        var activeTime = fallbackTime
        var activeTimeDetected = false
        var pendingPhase: MeasurementPhase? = null
        var pendingMed = MedicationStatus.NONE
        var pendingFeeling = FeelingTag.CALM
        var pendingNote = ""

        for (line in rawLines) {
            if (isStandaloneTimestampLine(line)) {
                extractDateOrNull(line, fallbackDate)?.let { activeDate = it }
                val (t, found) = extractTime(line, activeTime)
                if (found) {
                    activeTime = t
                    activeTimeDetected = true
                }
                continue
            }

            val lineDrafts = parseTextBlockToDrafts(
                blockText = line,
                baseDate = extractDateOrNull(line, fallbackDate) ?: activeDate,
                baseTime = activeTime,
                inheritedTimeDetected = activeTimeDetected,
                fallbackDate = fallbackDate,
                globalMed = if (pendingMed != MedicationStatus.NONE) pendingMed else globalMed,
                globalFeeling = if (pendingFeeling != FeelingTag.CALM) pendingFeeling else globalFeeling
            )

            if (lineDrafts.isNotEmpty()) {
                lineDrafts.forEach { d ->
                    val merged = if (pendingPhase != null && !d.phaseDetectedFromText) {
                        applyContextToDraft(d, pendingPhase, pendingMed, pendingFeeling, pendingNote, sourceHint)
                    } else {
                        d.copy(matchSummary = d.matchSummary.ifBlank { sourceHint })
                    }
                    drafts.add(merged.copy(id = drafts.size + 1))
                }
                pendingPhase = null
                pendingMed = MedicationStatus.NONE
                pendingFeeling = FeelingTag.CALM
                pendingNote = ""
            } else {
                val (p, pFound) = extractPhase(line)
                val m = extractMedication(line)
                val f = extractFeeling(line)
                if (pFound || m != MedicationStatus.NONE || f != FeelingTag.CALM) {
                    if (drafts.isNotEmpty() && !drafts.last().phaseDetectedFromText && pFound) {
                        drafts[drafts.lastIndex] = applyContextToDraft(
                            drafts.last(), p, m, f, line.take(40), sourceHint
                        )
                    } else {
                        if (pFound) pendingPhase = p
                        if (m != MedicationStatus.NONE) pendingMed = m
                        if (f != FeelingTag.CALM) pendingFeeling = f
                        pendingNote = line.take(40)
                    }
                }
            }
        }

        return SmartParseResult(
            rawText = rawInput.trim(),
            drafts = deduplicateDrafts(drafts),
            sourceHint = sourceHint
        )
    }

    // --- Screenshot Filtering & Spatial Clustering ---

    private fun detectWeChatScreenshotCues(lines: List<OcrLineItem>): Boolean {
        val hasBottomInput = lines.any { it.top > 0.88f && Regex("(按住\\s*说话|发送|输入)").containsMatchIn(it.text) }
        val hasStatusBar = lines.any { it.top < 0.06f && Regex("(?i)(5G|4G|Wi-?Fi|HD|VoLTE|\\d{1,3}%)").containsMatchIn(it.text) }
        val hasCenteredTimestamp = lines.any {
            it.top in 0.08f..0.88f && it.centerX in 0.32f..0.68f && isStandaloneTimestampLine(it.text)
        }
        return hasBottomInput || hasStatusBar || hasCenteredTimestamp
    }

    private fun filterScreenshotChrome(lines: List<OcrLineItem>): List<OcrLineItem> {
        val hasRealTopStatusBar = lines.any {
            it.top < 0.06f && Regex("(?i)(5G|4G|Wi-?Fi|HD|VoLTE|\\d{1,2}:\\d{2}|\\d{2,3}%?)").containsMatchIn(it.text)
        }
        return lines.filter { item ->
            val t = item.text
            // 1. Drop phone status bar & WeChat header ONLY when top chrome actually exists (cropped chat screenshots start with content at y=0!)
            if (hasRealTopStatusBar) {
                if (item.bottom < 0.065f) return@filter false
                if (item.top < 0.115f && !Regex("(?i)(血氧|吸氧|spo2|sp02|oximeter)").containsMatchIn(t)) {
                    return@filter false
                }
            }

            // 2. Drop bottom WeChat input bar & Android gesture bar
            if (item.top > 0.895f && !Regex("(?i)(spo2|oximeter|血氧|吸氧)").containsMatchIn(t)) return@filter false

            // 3. Drop left/right avatar columns (e.g. "2026" inside a decorative profile picture)
            if (item.right < 0.145f || item.left > 0.88f) return@filter false

            // 4. Drop pure network / UI chrome tokens
            if (Regex("^(?i)(5G|4G|3G|HD|VoLTE|Wi-?Fi|按住\\s*说话|可按住\\s*转文字|发送|返回|更多|语音|视频通话|\\.\\.\\.|…)$").matches(t)) {
                return@filter false
            }
            if (Regex("^(撤回了一条消息|以上是打招呼的内容|以下为新消息)$").containsMatchIn(t)) {
                return@filter false
            }

            true
        }
    }

    private fun groupIntoVisualBlocks(sorted: List<OcrLineItem>): List<List<OcrLineItem>> {
        if (sorted.isEmpty()) return emptyList()
        val blocks = mutableListOf<MutableList<OcrLineItem>>()

        for (line in sorted) {
            val isTs = isStandaloneTimestampLine(line.text) && line.centerX in 0.30f..0.70f
            if (isTs) {
                blocks.add(mutableListOf(line))
                continue
            }

            // Pre-resolved single-photo OLED readouts are already complete independent photos — never merge two photos together!
            val isSelfContainedPhoto = line.cropBitmap != null ||
                line.text == "OXIMETER_MANUAL_CHECK" ||
                Regex("(?i)^SpO2\\s+\\d{2,3}%").containsMatchIn(line.text)
            if (isSelfContainedPhoto) {
                blocks.add(mutableListOf(line))
                continue
            }

            val prevBlock = blocks.lastOrNull()
            if (prevBlock == null) {
                blocks.add(mutableListOf(line))
                continue
            }

            val prevIsSelfContainedPhoto = prevBlock.any {
                it.cropBitmap != null ||
                    it.text == "OXIMETER_MANUAL_CHECK" ||
                    Regex("(?i)^SpO2\\s+\\d{2,3}%").containsMatchIn(it.text)
            }
            if (prevIsSelfContainedPhoto) {
                blocks.add(mutableListOf(line))
                continue
            }

            val prevText = prevBlock.joinToString(" ") { it.text }
            val prevIsTs = prevBlock.size == 1 && isStandaloneTimestampLine(prevText) && prevBlock[0].centerX in 0.30f..0.70f
            if (prevIsTs) {
                blocks.add(mutableListOf(line))
                continue
            }

            val prevBottom = prevBlock.maxOf { it.bottom }
            val prevLeft = prevBlock.minOf { it.left }
            val prevRight = prevBlock.maxOf { it.right }
            val avgH = prevBlock.map { it.height }.average().toFloat().coerceAtLeast(0.015f)
            val verticalGap = line.top - prevBottom

            // Keep embedded oximeter photo tokens strictly separate from Chinese chat text bubbles
            // so the bidirectional context linker can associate them without breaking SpO2/PR pairing!
            val lineIsOximeter = isOximeterToken(line.text)
            val prevIsOximeter = prevBlock.all { isOximeterToken(it.text) }
            if (lineIsOximeter != prevIsOximeter) {
                blocks.add(mutableListOf(line))
                continue
            }

            // Same message bubble or same embedded oximeter photo thumbnail if vertically close & horizontally overlapping
            val horizontalOverlap = minOf(prevRight, line.right) - maxOf(prevLeft, line.left) > -0.25f
            val maxAllowedGap = if (lineIsOximeter) maxOf(avgH * 3.2f, 0.085f) else maxOf(avgH * 1.35f, 0.028f)

            if (verticalGap <= maxAllowedGap && horizontalOverlap) {
                prevBlock.add(line)
            } else {
                blocks.add(mutableListOf(line))
            }
        }
        return blocks
    }

    private fun isTimestampDividerBlock(block: List<OcrLineItem>, text: String): Boolean {
        if (block.size > 2) return false
        val avgCenterX = block.map { it.centerX }.average().toFloat()
        return avgCenterX in 0.28f..0.72f && isStandaloneTimestampLine(text)
    }

    private fun isStandaloneTimestampLine(text: String): Boolean {
        val t = text.trim()
        if (t.length > 22) return false
        if (Regex("(血氧|吸氧|吃药|服药|心率|脉搏|SpO2)", RegexOption.IGNORE_CASE).containsMatchIn(t)) return false
        return Regex(
            "^((今天|昨天|前天|星期[一二三四五六日天]|周[一二三四五六日天]|\\d{1,2}月\\d{1,2}[日号]?)\\s*)?((凌晨|早上|上午|中午|下午|晚上|晚间)?\\s*\\d{1,2}:\\d{2})$"
        ).matches(t)
    }

    private fun isOximeterToken(text: String): Boolean {
        val t = text.trim()
        if (Regex("(?i)(sp\\s*[o0]\\s*[2₂]|pr\\s*bpm|\\bpr\\b|\\bpi\\b|%\\s*o2|bpm|oximeter|yuwell|鱼跃|康泰|欧姆龙)").containsMatchIn(t)) {
            return true
        }
        // Short numeric readout typical of an oximeter LED display (e.g. "96", "78", "97%", "2.4")
        return Regex("^\\d{1,3}(\\.\\d)?\\s*%?$").matches(t)
    }

    private fun isOximeterPhotoBlock(block: List<OcrLineItem>, blockText: String): Boolean {
        val chineseChars = blockText.count { it.code in 0x4E00..0x9FFF }
        val hasDeviceKeyword = Regex("(?i)(sp\\s*[o0]\\s*[2₂]|pr\\s*bpm|\\bpr\\b|\\bpi\\b|%\\s*o2|bpm|yuwell|鱼跃|康泰)").containsMatchIn(blockText)
        if (hasDeviceKeyword && chineseChars < 8) return true

        // Pure numeric cluster (e.g. "96" and "78" stacked inside an embedded photo)
        val tokenRatio = block.count { isOximeterToken(it.text) }.toFloat() / block.size.coerceAtLeast(1)
        if (chineseChars == 0 && tokenRatio >= 0.65f) {
            val nums = Regex("(?<!\\d)\\d{2,3}(?!\\d)").findAll(blockText).toList()
            if (nums.isNotEmpty() && nums.size <= 5) return true
        }
        return false
    }

    /**
     * Parses a pulse oximeter display (either full-photo or embedded inside a WeChat screenshot).
     * Uses label proximity + numeric range + physical digit height (SpO2 digits are usually larger than PR!).
     */
    private fun parseOximeterCluster(
        lines: List<OcrLineItem>,
        date: LocalDate,
        time: LocalTime,
        timeDetected: Boolean
    ): ParsedOxygenDraft? {
        val fullText = lines.joinToString("\n") { it.text }
        val (phase, phaseFound) = extractPhase(fullText)

        // 1. Same-line explicit label+value matches ONLY (do NOT cross newlines so 2-column oximeters never cross-match PR with SpO2!)
        var spo2: Int? = null
        var detectedPulse: Int? = null
        for (line in lines) {
            if (spo2 == null) {
                Regex("(?i)(?:sp\\s*[o0]\\s*[2₂]|%\\s*o2|血氧|氧饱)[ \\t:=%/]*([789]\\d|100)(?!\\d)")
                    .find(line.text)?.groupValues?.get(1)?.toIntOrNull()?.let { spo2 = it }
            }
            if (spo2 == null) {
                Regex("(?i)(?<![\\d.])([789]\\d|100)\\s*%")
                    .find(line.text)?.groupValues?.get(1)?.toIntOrNull()?.let { spo2 = it }
            }
            if (detectedPulse == null) {
                Regex("(?i)(?:pr\\s*bpm|\\bpr\\b|\\bhr\\b|心率|脉搏)[ \\t:=]*(\\d{2,3})(?!\\d)")
                    .find(line.text)?.groupValues?.get(1)?.toIntOrNull()
                    ?.takeIf { it in 35..180 }
                    ?.let { detectedPulse = it }
            }
            if (detectedPulse == null) {
                Regex("(?<!\\d)(\\d{2,3})[ \\t]*(?:bpm|次/分)", RegexOption.IGNORE_CASE)
                    .find(line.text)?.groupValues?.get(1)?.toIntOrNull()
                    ?.takeIf { it in 35..180 }
                    ?.let { detectedPulse = it }
            }
        }

        // 2. 2D Spatial label association for multi-line & two-column oximeters (e.g. %SpO2 | PR bpm above 97 | 78)
        val spo2LabelLine = lines.firstOrNull { Regex("(?i)(sp\\s*[o0]\\s*[2₂]|%\\s*o2)").containsMatchIn(it.text) }
        val prLabelLine = lines.firstOrNull { Regex("(?i)(\\bpr\\b|pr\\s*bpm|bpm)").containsMatchIn(it.text) }

        data class NumToken(val value: Int, val line: OcrLineItem)
        val strippedNumericTokens = lines.flatMap { line ->
            val cleanLine = stripTimeAndDateTokens(line.text)
                .replace(Regex("\\d+\\.\\d+"), " ")
            Regex("(?<!\\d)(\\d{2,3})(?!\\d)").findAll(cleanLine).mapNotNull { m ->
                val v = m.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                if (v in 35..180) NumToken(v, line) else null
            }.toList()
        }

        // Prefer tokens physically aligned with each label (weighted 2D distance emphasizing column alignment)
        if (spo2 == null && spo2LabelLine != null) {
            spo2 = strippedNumericTokens
                .filter { it.value in 70..100 && it.value != detectedPulse }
                .minByOrNull { labelToValueDist(spo2LabelLine, it.line) }
                ?.value
        }

        if (detectedPulse == null && prLabelLine != null) {
            detectedPulse = strippedNumericTokens
                .filter { it.value != spo2 }
                .minByOrNull { labelToValueDist(prLabelLine, it.line) }
                ?.value
        }

        // 3. Smart unlabeled heuristic (bare "96" + "78" LED photo):
        //    Combines SpO2 physiological range (85..100) + larger physical font height on oximeter displays!
        if (spo2 == null) {
            val candidates = strippedNumericTokens.filter { it.value != detectedPulse }
            val spo2Range = candidates.filter { it.value in 75..100 }
            if (spo2Range.size == 1) {
                spo2 = spo2Range.first().value
                if (detectedPulse == null) {
                    detectedPulse = candidates.firstOrNull { it.value != spo2 && it.value in 40..170 }?.value
                }
            } else if (spo2Range.size >= 2) {
                val maxH = spo2Range.maxOf { it.line.height }.coerceAtLeast(0.001f)
                val ranked = spo2Range.sortedByDescending { tok ->
                    val rangeBonus = if (tok.value in 85..100) 2.0f else 0.5f
                    val valueScore = (tok.value - 70) / 30f
                    val sizeScore = (tok.line.height / maxH) * 1.1f
                    rangeBonus + valueScore + sizeScore
                }
                spo2 = ranked.first().value
                if (detectedPulse == null) {
                    detectedPulse = ranked.getOrNull(1)?.value
                }
            }
        }

        if (spo2 == null) return null

        val note = detectedPulse?.let { "血氧仪识图 · 心率 ${it}次/分" } ?: "血氧仪识图录入"
        return ParsedOxygenDraft(
            id = 1,
            date = date,
            hour = time.hour,
            minute = time.minute,
            phase = phase,
            phaseDetectedFromText = phaseFound,
            spo2 = spo2,
            pulseBpm = detectedPulse,
            medicationStatus = extractMedication(fullText),
            feeling = extractFeeling(fullText),
            note = note,
            timeDetectedFromText = timeDetected,
            matchSummary = "血氧仪照片识别"
        )
    }

    private fun labelToValueDist(label: OcrLineItem, value: OcrLineItem): Float {
        val dx = label.centerX - value.centerX
        val dy = value.centerY - label.centerY
        // Slightly prefer values directly below/right of their header label, with stronger horizontal column penalty
        val abovePenalty = if (dy < -0.02f) 0.04f else 0f
        return (dx * dx * 2.5f) + (dy * dy) + abovePenalty
    }

    private fun parseTextBlockToDrafts(
        blockText: String,
        baseDate: LocalDate,
        baseTime: LocalTime,
        inheritedTimeDetected: Boolean,
        fallbackDate: LocalDate,
        globalMed: MedicationStatus = MedicationStatus.NONE,
        globalFeeling: FeelingTag = FeelingTag.CALM
    ): List<ParsedOxygenDraft> {
        val blockMed = extractMedication(blockText).let { if (it != MedicationStatus.NONE) it else globalMed }
        val blockFeeling = extractFeeling(blockText).let { if (it != FeelingTag.CALM) it else globalFeeling }
        val segments = splitIntoReadingSegments(blockText)
        val drafts = mutableListOf<ParsedOxygenDraft>()

        for (seg in segments) {
            val segDate = extractDateOrNull(seg, fallbackDate) ?: baseDate
            val (time, timeFound) = extractTime(seg, baseTime)
            val (phase, phaseFound) = extractPhase(seg)
            val pulse = extractPulse(seg)
            val spo2 = extractSpo2FromChatSegment(seg, pulse)
            if (spo2 != null) {
                val segMed = extractMedication(seg).let { if (it != MedicationStatus.NONE) it else blockMed }
                val segFeeling = extractFeeling(seg).let { if (it != FeelingTag.CALM) it else blockFeeling }
                val noteParts = mutableListOf<String>()
                if (pulse != null) noteParts.add("心率 ${pulse}次/分")
                val conciseSeg = seg.trim().take(48)
                if (conciseSeg.isNotBlank() && conciseSeg.any { it.code >= 0x4E00 }) {
                    noteParts.add(conciseSeg)
                }
                drafts.add(
                    ParsedOxygenDraft(
                        id = drafts.size + 1,
                        date = segDate,
                        hour = time.hour,
                        minute = time.minute,
                        phase = phase,
                        phaseDetectedFromText = phaseFound,
                        spo2 = spo2,
                        pulseBpm = pulse,
                        medicationStatus = segMed,
                        feeling = segFeeling,
                        note = noteParts.joinToString(" · "),
                        timeDetectedFromText = timeFound || inheritedTimeDetected,
                        matchSummary = "聊天文字识别"
                    )
                )
            }
        }
        return drafts
    }

    private fun applyTimeOverride(
        draft: ParsedOxygenDraft,
        date: LocalDate,
        time: LocalTime,
        timeFound: Boolean
    ): ParsedOxygenDraft {
        return if (timeFound) {
            draft.copy(date = date, hour = time.hour, minute = time.minute, timeDetectedFromText = true)
        } else {
            draft
        }
    }

    private fun applyContextToDraft(
        draft: ParsedOxygenDraft,
        phaseOverride: MeasurementPhase?,
        medOverride: MedicationStatus,
        feelingOverride: FeelingTag,
        extraNote: String,
        sourceTag: String
    ): ParsedOxygenDraft {
        val newPhase = phaseOverride ?: draft.phase
        val newPhaseDetected = draft.phaseDetectedFromText || (phaseOverride != null)
        val newMed = if (draft.medicationStatus != MedicationStatus.NONE) draft.medicationStatus else medOverride
        val newFeeling = if (draft.feeling != FeelingTag.CALM) draft.feeling else feelingOverride
        val combinedNote = listOf(extraNote.trim(), draft.note.trim())
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" · ")
            .take(64)

        return draft.copy(
            phase = newPhase,
            phaseDetectedFromText = newPhaseDetected,
            medicationStatus = newMed,
            feeling = newFeeling,
            note = combinedNote,
            matchSummary = sourceTag
        )
    }

    private fun deduplicateDrafts(drafts: List<ParsedOxygenDraft>): List<ParsedOxygenDraft> {
        val result = mutableListOf<ParsedOxygenDraft>()
        for (d in drafts) {
            val isDup = result.any {
                it.date == d.date && it.hour == d.hour && it.minute == d.minute && it.spo2 == d.spo2 && it.phase == d.phase
            }
            if (!isDup) {
                result.add(d.copy(id = result.size + 1))
            }
        }
        return result
    }

    private fun dist(a: OcrLineItem, b: OcrLineItem): Float {
        val dx = a.centerX - b.centerX
        val dy = a.centerY - b.centerY
        return dx * dx + dy * dy
    }

    // --- Normalization & Token Extraction ---

    internal fun normalizeText(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val mapped = when (ch) {
                in '０'..'９' -> ('0'.code + (ch.code - '０'.code)).toChar()
                '：' -> ':'
                '％' -> '%'
                '，', '、' -> ','
                '。' -> '.'
                '；' -> ';'
                else -> ch
            }
            sb.append(mapped)
        }
        return sb.toString()
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
    }

    private fun looksLikeOximeterDisplay(text: String): Boolean {
        val hasDeviceLabel = Regex("(?i)(sp\\s*[o0]\\s*[2₂]|pr\\s*bpm|\\bpr\\b|\\bpi\\b|%\\s*o2)").containsMatchIn(text)
        val chineseCharCount = text.count { it.code in 0x4E00..0x9FFF }
        if (hasDeviceLabel && chineseCharCount < 6) return true

        if (chineseCharCount == 0) {
            val numbers = Regex("(?<!\\d)\\d{2,3}(?!\\d)").findAll(text).map { it.value.toInt() }.toList()
            if (numbers.isNotEmpty() && numbers.size <= 4) return true
        }
        return false
    }

    private fun splitIntoReadingSegments(text: String): List<String> {
        val coarse = text.split(Regex("[\\n;]+")).map { it.trim() }.filter { it.isNotBlank() }
        val result = mutableListOf<String>()

        val readingTrigger = Regex(
            "(吸氧前|吸氧后|吸完氧|未吸氧|静息|(?<!\\d)\\d{1,2}:\\d{2}(?!\\d)|[早上午中下晚凌][上晨午间后晚夜晨]?\\s*[\\d零一二两三四五六七八九十]{1,3}\\s*点)"
        )
        for (line in coarse) {
            val parts = line.split(Regex("[,，。]+")).map { it.trim() }.filter { it.isNotBlank() }
            if (parts.size <= 1) {
                result.add(line)
                continue
            }
            val merged = mutableListOf<String>()
            for (part in parts) {
                val hasNumber = spo2StandaloneRegex.containsMatchIn(stripNoiseForSpo2(part))
                val prevHasNumber = merged.lastOrNull()?.let {
                    spo2StandaloneRegex.containsMatchIn(stripNoiseForSpo2(it))
                } ?: false

                if (merged.isEmpty()) {
                    merged.add(part)
                } else if (hasNumber && prevHasNumber) {
                    merged.add(part)
                } else if (!prevHasNumber && !hasNumber) {
                    merged[merged.lastIndex] = "${merged.last()}，$part"
                } else if (readingTrigger.containsMatchIn(part) && hasNumber) {
                    merged.add(part)
                } else {
                    merged[merged.lastIndex] = "${merged.last()}，$part"
                }
            }
            result.addAll(merged)
        }
        return result
    }

    private fun extractSpo2FromChatSegment(segment: String, knownPulse: Int?): Int? {
        Regex("(?i)(?:sp\\s*[o0]\\s*[2₂]|血氧饱和度|氧饱和度|血氧|氧饱)\\s*(?:是|为|有|到了|升到|降到|测了|测得|[:=])?\\s*([789]\\d|100)\\s*%?")
            .find(segment)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }

        Regex("(?<![\\d.])([789]\\d|100)\\s*%")
            .find(segment)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }

        Regex("(?:吸氧前|吸氧后|吸完氧|吸完|吸氧完|未吸氧|没吸氧|静息|测了一下|测了|测得|测出|测到|复测)\\s*(?:血氧)?\\s*(?:是|为|有|在|到)?\\s*([789]\\d|100)(?!\\d)")
            .find(segment)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }

        val cleaned = stripNoiseForSpo2(segment)
        val nums = spo2StandaloneRegex
            .findAll(cleaned)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .filter { it in 75..100 && it != knownPulse }
            .toList()
        return nums.firstOrNull()
    }

    private fun extractPulse(text: String): Int? {
        Regex("(?i)(?:pr\\s*bpm|\\bpr\\b|\\bhr\\b|心率|脉搏|心跳)\\s*(?:是|为|[:=])?\\s*(\\d{2,3})(?!\\d)")
            .find(text)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 35..180 }
            ?.let { return it }

        Regex("(?<!\\d)(\\d{2,3})\\s*(?:bpm|次/分|次每分)", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 35..180 }
            ?.let { return it }

        return null
    }

    private fun extractPhase(text: String): Pair<MeasurementPhase, Boolean> {
        val postRegex = Regex("(吸氧后|吸完氧|吸完|吸了氧|吸氧完|吸过氧|停氧后|氧后|吸氧结束|吸氧[一二两三四五六七八九十半\\d]+[分钟小时秒]|吸氧中|吸着氧)")
        val preRegex = Regex("(吸氧前|未吸氧|没吸氧|没有吸氧|没吸|吸前|氧前|静息|吸氧之前)")

        val postMatch = postRegex.find(text)
        val preMatch = preRegex.find(text)

        return when {
            postMatch != null && preMatch == null -> MeasurementPhase.POST_OXYGEN to true
            preMatch != null && postMatch == null -> MeasurementPhase.PRE_OXYGEN to true
            postMatch != null && preMatch != null -> {
                if (postMatch.range.first < preMatch.range.first) {
                    MeasurementPhase.POST_OXYGEN to true
                } else {
                    MeasurementPhase.PRE_OXYGEN to true
                }
            }
            else -> MeasurementPhase.PRE_OXYGEN to false
        }
    }

    private fun extractDateOrNull(text: String, referenceDate: LocalDate): LocalDate? {
        if (text.contains("前天")) return referenceDate.minusDays(2)
        if (text.contains("昨天") || text.contains("昨晚")) return referenceDate.minusDays(1)
        if (text.contains("今天") || text.contains("今早") || text.contains("今晚")) return referenceDate

        Regex("(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*[日号]?")
            .find(text)?.let { m ->
                val month = m.groupValues[1].toIntOrNull()
                val day = m.groupValues[2].toIntOrNull()
                if (month != null && day != null && month in 1..12 && day in 1..31) {
                    runCatching {
                        val candidate = LocalDate.of(referenceDate.year, month, day)
                        return if (candidate.isAfter(referenceDate.plusDays(1))) {
                            candidate.minusYears(1)
                        } else {
                            candidate
                        }
                    }
                }
            }

        Regex("(?<!\\d)(1[0-2]|0?[1-9])[/-](3[01]|[12]\\d|0?[1-9])(?!\\d)")
            .find(text)?.let { m ->
                val month = m.groupValues[1].toIntOrNull()
                val day = m.groupValues[2].toIntOrNull()
                if (month != null && day != null) {
                    runCatching {
                        val candidate = LocalDate.of(referenceDate.year, month, day)
                        return if (candidate.isAfter(referenceDate.plusDays(1))) {
                            candidate.minusYears(1)
                        } else {
                            candidate
                        }
                    }
                }
            }

        return null
    }

    private fun extractTime(text: String, fallbackTime: LocalTime): Pair<LocalTime, Boolean> {
        val period = detectDayPeriod(text)

        Regex("(?<!\\d)([01]?\\d|2[0-3]):([0-5]\\d)(?!\\d)").find(text)?.let { m ->
            var h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            h = applyDayPeriod(h, period)
            return LocalTime.of(h.coerceIn(0, 23), min.coerceIn(0, 59)) to true
        }

        val cnClock = Regex(
            "([\\d零一二两三四五六七八九十]{1,3})\\s*[点时]\\s*(半|一刻|三刻|[\\d零一二三四五六七八九十]{1,3})?\\s*分?"
        ).find(text)
        if (cnClock != null) {
            val rawH = parseChineseOrArabicNumber(cnClock.groupValues[1])
            if (rawH != null && rawH in 0..23) {
                val minToken = cnClock.groupValues[2]
                val min = when {
                    minToken.isBlank() -> 0
                    minToken == "半" -> 30
                    minToken == "一刻" -> 15
                    minToken == "三刻" -> 45
                    else -> parseChineseOrArabicNumber(minToken)?.coerceIn(0, 59) ?: 0
                }
                val h = applyDayPeriod(rawH, period)
                return LocalTime.of(h.coerceIn(0, 23), min) to true
            }
        }

        return fallbackTime to false
    }

    private enum class DayPeriod { NONE, MORNING, NOON, AFTERNOON, EVENING }

    private fun detectDayPeriod(text: String): DayPeriod = when {
        Regex("(晚上|晚间|昨晚|今晚|夜里|夜间|睡前)").containsMatchIn(text) -> DayPeriod.EVENING
        Regex("(下午|午后|傍晚)").containsMatchIn(text) -> DayPeriod.AFTERNOON
        Regex("(中午|午间|午休)").containsMatchIn(text) -> DayPeriod.NOON
        Regex("(早上|早晨|今早|上午|清晨|早起|凌晨)").containsMatchIn(text) -> DayPeriod.MORNING
        else -> DayPeriod.NONE
    }

    private fun applyDayPeriod(hour: Int, period: DayPeriod): Int {
        return when (period) {
            DayPeriod.AFTERNOON -> if (hour in 1..11) hour + 12 else hour
            DayPeriod.EVENING -> if (hour in 1..11) hour + 12 else hour
            DayPeriod.NOON -> if (hour in 1..5) hour + 12 else hour
            DayPeriod.MORNING -> if (hour == 12) 0 else hour
            DayPeriod.NONE -> hour
        }
    }

    private fun parseChineseOrArabicNumber(token: String): Int? {
        token.toIntOrNull()?.let { return it }
        val digits = mapOf(
            '零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3,
            '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
        )
        if (token == "十") return 10
        if (token.contains('十')) {
            val parts = token.split('十')
            val tens = if (parts[0].isEmpty()) 1 else (digits[parts[0][0]] ?: return null)
            val ones = if (parts.size > 1 && parts[1].isNotEmpty()) (digits[parts[1][0]] ?: 0) else 0
            return tens * 10 + ones
        }
        var value = 0
        for (c in token) {
            val d = digits[c] ?: return null
            value = value * 10 + d
        }
        return value
    }

    private fun extractMedication(text: String): MedicationStatus {
        return when {
            Regex("(调药|调整用药|调整药量|换药|换了新药|加药|减药|改药|新开的药|加量|减量)").containsMatchIn(text) ->
                MedicationStatus.ADJUSTED
            Regex("(吃药|吃了药|服药|按时服药|按时吃药|刚吃药|吃过药|已服|用药|吃完药)").containsMatchIn(text) ->
                MedicationStatus.TAKEN
            else -> MedicationStatus.NONE
        }
    }

    private fun extractFeeling(text: String): FeelingTag {
        return when {
            Regex("(气短|喘|胸闷|憋|呼吸困难|费力)").containsMatchIn(text) -> FeelingTag.SHORT_BREATH
            Regex("(疲惫|累|乏力|困|没精神|虚弱)").containsMatchIn(text) -> FeelingTag.TIRED
            Regex("(轻松|好些|好点|缓解|顺畅|舒服多|好转)").containsMatchIn(text) -> FeelingTag.RELIEVED
            Regex("(很舒服|精神不错|精神好|气色好|挺好|踏实|安心)").containsMatchIn(text) -> FeelingTag.COMFORTABLE
            else -> FeelingTag.CALM
        }
    }

    private fun stripTimeAndDateTokens(text: String): String {
        return text
            .replace(Regex("(?<!\\d)\\d{1,2}:\\d{2}(?!\\d)"), " ")
            .replace(Regex("\\d{1,2}\\s*月\\s*\\d{1,2}\\s*[日号]?"), " ")
            .replace(Regex("(?<!\\d)(1[0-2]|0?[1-9])[/-](3[01]|[12]\\d|0?[1-9])(?!\\d)"), " ")
            .replace(Regex("[\\d零一二两三四五六七八九十]{1,3}\\s*[点时]\\s*(半|一刻|三刻|[\\d零一二三四五六七八九十]{1,3})?\\s*分?"), " ")
    }

    private fun stripNoiseForSpo2(text: String): String {
        return stripTimeAndDateTokens(text)
            .replace(Regex("(?i)(?:pr\\s*bpm|\\bpr\\b|\\bhr\\b|心率|脉搏|心跳)\\s*[:=]?\\s*\\d{2,3}"), " ")
            .replace(Regex("(?<!\\d)\\d{2,3}\\s*(?:bpm|次/分|次每分)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\d{1,3}\\s*(?:分钟|分|小时|升|L/min|ml|mg|粒|片)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\d+\\.\\d+"), " ")
    }
}
