package com.warmoxygen.app.domain

import com.warmoxygen.app.data.FeelingTag
import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.MedicationStatus
import java.time.LocalDate
import java.time.LocalTime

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
    val timeDetectedFromText: Boolean = false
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
 * Offline, privacy-first parser for:
 * 1) Family WeChat chat messages (single or multiple readings in one message)
 * 2) OCR output from pulse oximeter photos (SpO2 / PR LED screens) & WeChat screenshots
 */
object SmartOxygenParser {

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

        // Detect oximeter device screen style first (e.g. "%SpO2\n96\nPR bpm\n78" or bare "96\n78")
        if (looksLikeOximeterDisplay(cleaned)) {
            val oxDraft = parseOximeterDisplay(cleaned, fallbackDate, fallbackTime)
            if (oxDraft != null) {
                return SmartParseResult(rawInput, listOf(oxDraft), sourceHint)
            }
        }

        // Global cues that may apply across multiple readings in one chat message
        val globalDate = extractDateOrNull(cleaned, fallbackDate) ?: fallbackDate
        val globalMed = extractMedication(cleaned)
        val globalFeeling = extractFeeling(cleaned)

        // Split into reading segments if the message reports multiple measurements
        val segments = splitIntoReadingSegments(cleaned)
        val drafts = mutableListOf<ParsedOxygenDraft>()

        segments.forEachIndexed { idx, seg ->
            val segDate = extractDateOrNull(seg, fallbackDate) ?: globalDate
            val (time, timeFound) = extractTime(seg, fallbackTime)
            val (phase, phaseFound) = extractPhase(seg)
            val pulse = extractPulse(seg)
            val spo2 = extractSpo2FromChatSegment(seg, pulse)
            if (spo2 != null) {
                val segMed = extractMedication(seg).let { if (it != MedicationStatus.NONE) it else globalMed }
                val segFeeling = extractFeeling(seg).let { if (it != FeelingTag.CALM) it else globalFeeling }
                val noteParts = mutableListOf<String>()
                if (pulse != null) noteParts.add("心率 ${pulse}次/分")
                val conciseSeg = seg.trim().take(48)
                if (conciseSeg.isNotBlank() && conciseSeg.any { it.code >= 0x4E00 }) {
                    noteParts.add(conciseSeg)
                }

                drafts.add(
                    ParsedOxygenDraft(
                        id = idx + 1,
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
                        timeDetectedFromText = timeFound
                    )
                )
            }
        }

        // Fallback: if segmenting missed an oximeter-like block embedded in a screenshot
        if (drafts.isEmpty()) {
            val oxDraft = parseOximeterDisplay(cleaned, globalDate, fallbackTime)
            if (oxDraft != null) {
                drafts.add(oxDraft)
            }
        }

        return SmartParseResult(
            rawText = rawInput.trim(),
            drafts = drafts,
            sourceHint = sourceHint
        )
    }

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

        // Bare oximeter photo where OCR only picks up 1-3 short numbers (e.g. "96\n78")
        if (chineseCharCount == 0) {
            val numbers = Regex("\\b\\d{2,3}\\b").findAll(text).map { it.value.toInt() }.toList()
            if (numbers.isNotEmpty() && numbers.size <= 4) return true
        }
        return false
    }

    private fun parseOximeterDisplay(
        text: String,
        fallbackDate: LocalDate,
        fallbackTime: LocalTime
    ): ParsedOxygenDraft? {
        val (time, timeFound) = extractTime(text, fallbackTime)
        val (phase, phaseFound) = extractPhase(text)
        val pulse = extractPulse(text)

        // 1. Explicit SpO2 label followed by value (same line or next line)
        val spo2Labeled = Regex("(?i)(?:sp\\s*[o0]\\s*[2₂]|o2|血氧|氧饱)[\\s:=%/\\n]*([789]\\d|100)\\b")
            .find(text)?.groupValues?.get(1)?.toIntOrNull()

        // 2. Value immediately preceding "%SpO2" or "%"
        val spo2BeforeLabel = Regex("(?i)\\b([789]\\d|100)\\s*%\\s*(?:sp\\s*[o0]\\s*[2₂])?")
            .find(text)?.groupValues?.get(1)?.toIntOrNull()

        // 3. Heuristic for bare two-number oximeter readout (e.g. "96" and "78")
        var spo2 = spo2Labeled ?: spo2BeforeLabel
        var detectedPulse = pulse

        if (spo2 == null) {
            val stripped = stripTimeAndDateTokens(text)
            val candidates = Regex("\\b(\\d{2,3})\\b")
                .findAll(stripped)
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .filter { it != detectedPulse }
                .toList()

            val spo2Candidates = candidates.filter { it in 75..100 }
            if (spo2Candidates.size == 1) {
                spo2 = spo2Candidates.first()
                if (detectedPulse == null) {
                    detectedPulse = candidates.firstOrNull { it != spo2 && it in 40..160 }
                }
            } else if (spo2Candidates.size >= 2) {
                // On pulse oximeters, SpO2 is typically the higher 85..100 figure while PR is often 55..95
                val sorted = spo2Candidates.sortedDescending()
                spo2 = sorted.first()
                if (detectedPulse == null) {
                    detectedPulse = sorted[1]
                }
            }
        }

        if (spo2 == null) return null

        val note = detectedPulse?.let { "血氧仪识图 · 心率参考 ${it}次/分" } ?: "血氧仪识图录入"
        return ParsedOxygenDraft(
            id = 1,
            date = extractDateOrNull(text, fallbackDate) ?: fallbackDate,
            hour = time.hour,
            minute = time.minute,
            phase = phase,
            phaseDetectedFromText = phaseFound,
            spo2 = spo2,
            pulseBpm = detectedPulse,
            medicationStatus = extractMedication(text),
            feeling = extractFeeling(text),
            note = note,
            timeDetectedFromText = timeFound
        )
    }

    private fun splitIntoReadingSegments(text: String): List<String> {
        // First split by newlines or semicolons
        val coarse = text.split(Regex("[\\n;]+")).map { it.trim() }.filter { it.isNotBlank() }
        val result = mutableListOf<String>()

        // Further split a single line on commas/periods ONLY when multiple distinct readings exist
        val readingTrigger = Regex(
            "(吸氧前|吸氧后|吸完氧|未吸氧|静息|(?<!\\d)\\d{1,2}:\\d{2}(?!\\d)|[早上午中下晚凌][上晨午间后晚夜晨]?\\s*[\\d零一二两三四五六七八九十]{1,3}\\s*点)"
        )
        val spo2NumRegex = Regex("(?<!\\d)([789]\\d|100)(?!\\d)")
        for (line in coarse) {
            val parts = line.split(Regex("[,，。]+")).map { it.trim() }.filter { it.isNotBlank() }
            if (parts.size <= 1) {
                result.add(line)
                continue
            }
            val merged = mutableListOf<String>()
            for (part in parts) {
                val hasNumber = spo2NumRegex.containsMatchIn(stripNoiseForSpo2(part))
                val prevHasNumber = merged.lastOrNull()?.let {
                    spo2NumRegex.containsMatchIn(stripNoiseForSpo2(it))
                } ?: false

                if (merged.isEmpty()) {
                    merged.add(part)
                } else if (hasNumber && prevHasNumber) {
                    // Both parts have independent SpO2 numbers -> separate readings!
                    merged.add(part)
                } else if (!prevHasNumber && !hasNumber) {
                    merged[merged.lastIndex] = "${merged.last()}，$part"
                } else if (readingTrigger.containsMatchIn(part) && hasNumber) {
                    merged.add(part)
                } else {
                    // Attach medication/feeling commentary to the preceding reading
                    merged[merged.lastIndex] = "${merged.last()}，$part"
                }
            }
            result.addAll(merged)
        }
        return result
    }

    private fun extractSpo2FromChatSegment(segment: String, knownPulse: Int?): Int? {
        // 1. Explicit SpO2 / 血氧 keyword
        Regex("(?i)(?:sp\\s*[o0]\\s*[2₂]|血氧饱和度|氧饱和度|血氧|氧饱)\\s*(?:是|为|有|到了|升到|降到|测了|测得|[:=])?\\s*([789]\\d|100)\\s*%?")
            .find(segment)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }

        // 2. Explicit percentage in 70..100 (excluding PI like "PI 2.5%")
        Regex("(?<![\\d.])([789]\\d|100)\\s*%")
            .find(segment)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }

        // 3. Number right after phase or measurement verb
        Regex("(?:吸氧前|吸氧后|吸完氧|吸完|吸氧完|未吸氧|没吸氧|静息|测了一下|测了|测得|测出|测到|复测)\\s*(?:血氧)?\\s*(?:是|为|有|在|到)?\\s*([789]\\d|100)(?!\\d)")
            .find(segment)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }

        // 4. Clean out date, time, pulse, duration, flow rate and check remaining 75..100 integer
        val cleaned = stripNoiseForSpo2(segment)
        val nums = Regex("(?<!\\d)([789]\\d|100)(?!\\d)")
            .findAll(cleaned)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .filter { it in 75..100 && it != knownPulse }
            .toList()
        return nums.firstOrNull()
    }

    private fun extractPulse(text: String): Int? {
        Regex("(?i)(?:pr\\s*bpm|\\bpr\\b|\\bhr\\b|心率|脉搏|心跳)\\s*(?:是|为|[:=])?\\s*(\\d{2,3})\\b")
            .find(text)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 35..180 }
            ?.let { return it }

        Regex("\\b(\\d{2,3})\\s*(?:bpm|次/分|次每分)\\b", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 35..180 }
            ?.let { return it }

        return null
    }

    private fun extractPhase(text: String): Pair<MeasurementPhase, Boolean> {
        val postRegex = Regex("(吸氧后|吸完氧|吸完|吸了氧|吸氧完|吸过氧|停氧后|氧后|吸氧结束)")
        val preRegex = Regex("(吸氧前|未吸氧|没吸氧|没有吸氧|没吸|吸前|氧前|静息|吸氧之前)")

        val postMatch = postRegex.find(text)
        val preMatch = preRegex.find(text)

        return when {
            postMatch != null && preMatch == null -> MeasurementPhase.POST_OXYGEN to true
            preMatch != null && postMatch == null -> MeasurementPhase.PRE_OXYGEN to true
            postMatch != null && preMatch != null -> {
                // Pick whichever appears closer to the number or first in this segment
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

        // Explicit Chinese month/day: 12月10日 / 12月10号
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

        // Numeric M/d or M-d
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

        // 1. Digital HH:mm (e.g. 08:15, 9:30, 下午2:10)
        Regex("(?<!\\d)([01]?\\d|2[0-3]):([0-5]\\d)(?!\\d)").find(text)?.let { m ->
            var h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            h = applyDayPeriod(h, period)
            return LocalTime.of(h.coerceIn(0, 23), min.coerceIn(0, 59)) to true
        }

        // 2. Chinese clock expressions: "上午9点半", "下午2点05分", "晚上八点十五", "9点一刻", "14点"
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
        // E.g. "零五" -> 5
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
            .replace(Regex("\\b\\d{2,3}\\s*(?:bpm|次/分|次每分)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\d{1,3}\\s*(?:分钟|分|小时|升|L/min|ml|mg|粒|片)", RegexOption.IGNORE_CASE), " ")
    }
}
