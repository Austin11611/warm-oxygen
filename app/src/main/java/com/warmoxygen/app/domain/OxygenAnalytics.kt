package com.warmoxygen.app.domain

import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.MedicationStatus
import com.warmoxygen.app.data.OxygenRecord
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

enum class CurveRange(val label: String, val days: Int?) {
    DAYS_7("近7天", 7),
    DAYS_15("近15天", 15),
    DAYS_30("近30天", 30),
    ALL("全部", null)
}

enum class CurveMetric(val label: String) {
    SPO2("血氧曲线"),
    PULSE("心率曲线")
}

data class DailyOxygenSummary(
    val date: LocalDate,
    val avgPreSpo2: Float?,
    val avgPostSpo2: Float?,
    val avgPrePulse: Float?,
    val avgPostPulse: Float?,
    val preCount: Int,
    val postCount: Int,
    val hasMedicationAdjusted: Boolean,
    val hasMedicationTaken: Boolean,
    val records: List<OxygenRecord>
) {
    val totalCount: Int
        get() = records.size

    val avgDelta: Float?
        get() = if (avgPreSpo2 != null && avgPostSpo2 != null) avgPostSpo2 - avgPreSpo2 else null

    val avgPulseOverall: Int?
        get() {
            val all = records.mapNotNull { it.pulseBpm }
            return if (all.isNotEmpty()) all.average().roundToInt() else null
        }

    val shortDateLabel: String
        get() = date.format(DateTimeFormatter.ofPattern("M/d"))

    val fullDateLabel: String
        get() = date.format(DateTimeFormatter.ofPattern("M月d日"))
}

data class FiveDaySlot(
    val dayIndexInGroup: Int, // 0..4
    val date: LocalDate,
    val summary: DailyOxygenSummary?
)

data class FiveDayGroup(
    val groupNumber: Int, // 1-based
    val startDate: LocalDate,
    val endDate: LocalDate,
    val slots: List<FiveDaySlot>,
    val avgPreSpo2: Float?,
    val avgPostSpo2: Float?,
    val avgDelta: Float?,
    val avgPrePulse: Int?,
    val avgPostPulse: Int?,
    val preDeltaFromPreviousGroup: Float?,
    val recordedDaysCount: Int,
    val totalReadingsCount: Int,
    val hasMedicationAdjusted: Boolean
) {
    val dateRangeLabel: String
        get() {
            val fmt = DateTimeFormatter.ofPattern("M/d")
            return "${startDate.format(fmt)} – ${endDate.format(fmt)}"
        }

    val titleLabel: String
        get() = "第${groupNumber}组 · $dateRangeLabel"
}

data class WarmStatusFeedback(
    val headline: String,
    val subline: String,
    val isAttentionNeeded: Boolean
)

object OxygenAnalytics {

    fun buildDailySummaries(records: List<OxygenRecord>): List<DailyOxygenSummary> {
        if (records.isEmpty()) return emptyList()
        return records
            .groupBy { LocalDate.ofEpochDay(it.dateEpochDay) }
            .toSortedMap()
            .map { (date, dayRecords) ->
                val sortedDay = dayRecords.sortedBy { it.timestampMillis }
                val preList = sortedDay.filter { it.resolvedPhase() == MeasurementPhase.PRE_OXYGEN }
                val postList = sortedDay.filter { it.resolvedPhase() == MeasurementPhase.POST_OXYGEN }

                val avgPre = if (preList.isNotEmpty()) preList.map { it.spo2 }.average().toFloat() else null
                val avgPost = if (postList.isNotEmpty()) postList.map { it.spo2 }.average().toFloat() else null
                val prePulses = preList.mapNotNull { it.pulseBpm }
                val postPulses = postList.mapNotNull { it.pulseBpm }
                val avgPrePulse = if (prePulses.isNotEmpty()) prePulses.average().toFloat() else null
                val avgPostPulse = if (postPulses.isNotEmpty()) postPulses.average().toFloat() else null

                DailyOxygenSummary(
                    date = date,
                    avgPreSpo2 = avgPre,
                    avgPostSpo2 = avgPost,
                    avgPrePulse = avgPrePulse,
                    avgPostPulse = avgPostPulse,
                    preCount = preList.size,
                    postCount = postList.size,
                    hasMedicationAdjusted = sortedDay.any { it.resolvedMedication() == MedicationStatus.ADJUSTED },
                    hasMedicationTaken = sortedDay.any { it.resolvedMedication() == MedicationStatus.TAKEN },
                    records = sortedDay
                )
            }
    }

    fun filterForCurveRange(
        dailySummaries: List<DailyOxygenSummary>,
        range: CurveRange
    ): List<DailyOxygenSummary> {
        val maxDays = range.days ?: return dailySummaries
        if (dailySummaries.isEmpty()) return emptyList()
        val latestDate = dailySummaries.last().date
        val cutoff = latestDate.minusDays((maxDays - 1).toLong())
        return dailySummaries.filter { !it.date.isBefore(cutoff) }
    }

    fun buildFiveDayGroups(dailySummaries: List<DailyOxygenSummary>): List<FiveDayGroup> {
        if (dailySummaries.isEmpty()) return emptyList()
        val summaryByDate = dailySummaries.associateBy { it.date }
        val anchorDate = dailySummaries.first().date
        val latestDate = dailySummaries.last().date
        val totalSpanDays = (latestDate.toEpochDay() - anchorDate.toEpochDay()).toInt()
        val groupCount = (totalSpanDays / 5) + 1

        var previousAvgPre: Float? = null

        return (0 until groupCount).map { groupIdx ->
            val start = anchorDate.plusDays((groupIdx * 5).toLong())
            val end = start.plusDays(4)
            val slots = (0 until 5).map { offset ->
                val slotDate = start.plusDays(offset.toLong())
                FiveDaySlot(
                    dayIndexInGroup = offset,
                    date = slotDate,
                    summary = summaryByDate[slotDate]
                )
            }
            val filledDays = slots.mapNotNull { it.summary }
            val allGroupRecords = filledDays.flatMap { it.records }
            val preRecs = allGroupRecords.filter { it.resolvedPhase() == MeasurementPhase.PRE_OXYGEN }
            val postRecs = allGroupRecords.filter { it.resolvedPhase() == MeasurementPhase.POST_OXYGEN }

            val avgPre = if (preRecs.isNotEmpty()) preRecs.map { it.spo2 }.average().toFloat() else null
            val avgPost = if (postRecs.isNotEmpty()) postRecs.map { it.spo2 }.average().toFloat() else null
            val avgDelta = if (avgPre != null && avgPost != null) avgPost - avgPre else null
            val preDeltaPrev = if (avgPre != null && previousAvgPre != null) avgPre - previousAvgPre!! else null

            val prePulses = preRecs.mapNotNull { it.pulseBpm }
            val postPulses = postRecs.mapNotNull { it.pulseBpm }
            val avgPrePulse = if (prePulses.isNotEmpty()) prePulses.average().roundToInt() else null
            val avgPostPulse = if (postPulses.isNotEmpty()) postPulses.average().roundToInt() else null

            if (avgPre != null) {
                previousAvgPre = avgPre
            }

            FiveDayGroup(
                groupNumber = groupIdx + 1,
                startDate = start,
                endDate = end,
                slots = slots,
                avgPreSpo2 = avgPre,
                avgPostSpo2 = avgPost,
                avgDelta = avgDelta,
                avgPrePulse = avgPrePulse,
                avgPostPulse = avgPostPulse,
                preDeltaFromPreviousGroup = preDeltaPrev,
                recordedDaysCount = filledDays.size,
                totalReadingsCount = allGroupRecords.size,
                hasMedicationAdjusted = filledDays.any { it.hasMedicationAdjusted }
            )
        }
    }

    fun buildWarmFeedback(
        latest: OxygenRecord?,
        todaySummary: DailyOxygenSummary?,
        latestGroup: FiveDayGroup?
    ): WarmStatusFeedback {
        if (latest == null) {
            return WarmStatusFeedback(
                headline = "随时记下每一次血氧与心率，陪伴慢慢好转",
                subline = "支持直接上传微信聊天截图自动读取血氧仪屏幕，或拨动齿轮手动记录。",
                isAttentionNeeded = false
            )
        }

        val baselineTrend = latestGroup?.preDeltaFromPreviousGroup
        val trendNote = if (baselineTrend != null && baselineTrend >= 0.5f) {
            "本 5 天组吸氧前基础均值较上一组回升 ${String.format(Locale.US, "+%.1f%%", baselineTrend)}，用药调理正在起效。"
        } else {
            val count = todaySummary?.totalCount ?: 1
            "今日已温和记录 $count 次血氧与心率，持续记录能帮助医生更准确评估药效。"
        }

        val phaseLabel = latest.resolvedPhase().label
        val pulsePart = latest.pulseBpm?.let { " · 心率 ${it}" } ?: ""
        return when {
            latest.spo2 >= 95 -> WarmStatusFeedback(
                headline = "最近一次${phaseLabel} ${latest.spo2}%$pulsePart，状态安稳",
                subline = trendNote,
                isAttentionNeeded = false
            )
            latest.spo2 in 90..94 -> WarmStatusFeedback(
                headline = "最近一次${phaseLabel} ${latest.spo2}%$pulsePart，请舒缓休息",
                subline = trendNote,
                isAttentionNeeded = false
            )
            else -> WarmStatusFeedback(
                headline = "最近一次${phaseLabel} ${latest.spo2}%$pulsePart，请多留意呼吸",
                subline = "若伴有胸闷或明显气短，建议及时吸氧并联系家人或医生。",
                isAttentionNeeded = true
            )
        }
    }

    fun buildDoctorShareSummary(
        groups: List<FiveDayGroup>,
        allRecords: List<OxygenRecord>
    ): String {
        if (allRecords.isEmpty()) return "暖氧手记：暂无血氧记录。"
        val sb = StringBuilder()
        sb.appendLine("【暖氧手记 · 每日多次血氧/心率与用药观察摘要】")
        sb.appendLine("累计测量：${allRecords.size} 次（每 5 天为一组统计均值）")
        sb.appendLine()
        groups.reversed().forEach { g ->
            val preStr = g.avgPreSpo2?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--"
            val postStr = g.avgPostSpo2?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--"
            val deltaStr = g.avgDelta?.let { String.format(Locale.US, "%+.1f%%", it) } ?: "--"
            sb.appendLine("${g.titleLabel}（共测 ${g.totalReadingsCount} 次）")
            sb.appendLine("  5日血氧均值：吸氧前 $preStr ｜ 吸氧后 $postStr（差值 $deltaStr）")
            if (g.avgPrePulse != null || g.avgPostPulse != null) {
                val pPre = g.avgPrePulse?.let { "${it}次/分" } ?: "--"
                val pPost = g.avgPostPulse?.let { "${it}次/分" } ?: "--"
                sb.appendLine("  5日心率均值：吸氧前 $pPre ｜ 吸氧后 $pPost")
            }
            g.preDeltaFromPreviousGroup?.let { shift ->
                sb.appendLine("  基础趋势：吸氧前血氧较上一组 ${String.format(Locale.US, "%+.1f%%", shift)}")
            }
            g.slots.mapNotNull { it.summary }.forEach { day ->
                val dayItems = day.records.joinToString("、") { rec ->
                    val pulseTag = rec.pulseBpm?.let { "/心率$it" } ?: ""
                    val medTag = when (rec.resolvedMedication()) {
                        MedicationStatus.ADJUSTED -> "[调药]"
                        MedicationStatus.TAKEN -> "[服药]"
                        MedicationStatus.NONE -> ""
                    }
                    "${rec.formattedTime} ${rec.resolvedPhase().shortLabel}${rec.spo2}%$pulseTag$medTag"
                }
                sb.appendLine("  · ${day.fullDateLabel}：$dayItems")
            }
            sb.appendLine()
        }
        return sb.toString().trimEnd()
    }
}
