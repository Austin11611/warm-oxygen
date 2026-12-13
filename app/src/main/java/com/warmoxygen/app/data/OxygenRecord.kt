package com.warmoxygen.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class MeasurementPhase(val label: String, val shortLabel: String) {
    PRE_OXYGEN("吸氧前", "前"),
    POST_OXYGEN("吸氧后", "后")
}

enum class MedicationStatus(val label: String) {
    NONE("未标记用药"),
    TAKEN("已按时服药"),
    ADJUSTED("调整用药")
}

enum class FeelingTag(val label: String) {
    COMFORTABLE("很舒服"),
    RELIEVED("轻松些了"),
    CALM("状态平稳"),
    TIRED("略微疲惫"),
    SHORT_BREATH("有些气短")
}

@Entity(tableName = "oxygen_records")
data class OxygenRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    /** Calendar day stored as LocalDate.toEpochDay() for stable 5-day grouping */
    val dateEpochDay: Long,
    /** User-selected measurement hour (0..23) */
    val measuredHour: Int,
    /** User-selected measurement minute (0..59) */
    val measuredMinute: Int,
    /** Epoch millis derived from date + measuredHour + measuredMinute for exact sorting */
    val timestampMillis: Long,
    /** MeasurementPhase.PRE_OXYGEN or MeasurementPhase.POST_OXYGEN */
    val phase: String = MeasurementPhase.PRE_OXYGEN.name,
    /** Single SpO2 measurement value (70..100) */
    val spo2: Int,
    /** Optional simultaneous heart rate / pulse reading in bpm (35..200) */
    val pulseBpm: Int? = null,
    val feelingTag: String = FeelingTag.CALM.name,
    /** Medication status to help evaluate whether medication improves SpO2 over 5-day cycles */
    val medicationStatus: String = MedicationStatus.NONE.name,
    val note: String = "",
    val isSample: Boolean = false
) {
    fun resolvedPhase(): MeasurementPhase =
        MeasurementPhase.entries.firstOrNull { it.name == phase } ?: MeasurementPhase.PRE_OXYGEN

    fun resolvedFeeling(): FeelingTag =
        FeelingTag.entries.firstOrNull { it.name == feelingTag } ?: FeelingTag.CALM

    fun resolvedMedication(): MedicationStatus =
        MedicationStatus.entries.firstOrNull { it.name == medicationStatus } ?: MedicationStatus.NONE

    val formattedTime: String
        get() = "%02d:%02d".format(measuredHour.coerceIn(0, 23), measuredMinute.coerceIn(0, 59))

    companion object {
        fun computeTimestampMillis(date: LocalDate, hour: Int, minute: Int): Long {
            val safeTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
            return date.atTime(safeTime).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
    }
}
