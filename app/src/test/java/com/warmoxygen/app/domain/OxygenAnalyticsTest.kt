package com.warmoxygen.app.domain

import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.MedicationStatus
import com.warmoxygen.app.data.OxygenRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class OxygenAnalyticsTest {

    @Test
    fun fiveDayGroupingPartitionsTwelveDaysIntoThreeGroupsAndTracksBaselineShift() {
        val start = LocalDate.of(2026, 12, 1)
        val records = mutableListOf<OxygenRecord>()
        var idCounter = 1L
        for (day in 0 until 12) {
            val d = start.plusDays(day.toLong())
            val baseline = if (day < 5) 90 else 92
            records.add(
                OxygenRecord(
                    id = idCounter++,
                    dateEpochDay = d.toEpochDay(),
                    measuredHour = 8,
                    measuredMinute = 30,
                    timestampMillis = OxygenRecord.computeTimestampMillis(d, 8, 30),
                    phase = MeasurementPhase.PRE_OXYGEN.name,
                    spo2 = baseline,
                    medicationStatus = if (day == 5) MedicationStatus.ADJUSTED.name else MedicationStatus.TAKEN.name
                )
            )
            records.add(
                OxygenRecord(
                    id = idCounter++,
                    dateEpochDay = d.toEpochDay(),
                    measuredHour = 11,
                    measuredMinute = 15,
                    timestampMillis = OxygenRecord.computeTimestampMillis(d, 11, 15),
                    phase = MeasurementPhase.POST_OXYGEN.name,
                    spo2 = baseline + 5
                )
            )
        }

        val daily = OxygenAnalytics.buildDailySummaries(records)
        val groups = OxygenAnalytics.buildFiveDayGroups(daily)

        assertEquals(3, groups.size)
        assertEquals(5, groups[0].recordedDaysCount)
        assertEquals(5, groups[1].recordedDaysCount)
        assertEquals(2, groups[2].recordedDaysCount)
        assertNull(groups[0].preDeltaFromPreviousGroup)
        assertEquals(2.0f, groups[1].preDeltaFromPreviousGroup!!, 0.01f)
        assertEquals(5, groups[2].slots.size)
        assertNotNull(groups[2].slots[1].summary)
        assertNull(groups[2].slots[2].summary)
    }

    @Test
    fun unevenMultipleDailyPreAndPostReadingsAreAggregatedIndependently() {
        val day = LocalDate.of(2026, 12, 10)
        val records = listOf(
            OxygenRecord(
                id = 1,
                dateEpochDay = day.toEpochDay(),
                measuredHour = 8,
                measuredMinute = 10,
                timestampMillis = OxygenRecord.computeTimestampMillis(day, 8, 10),
                phase = MeasurementPhase.PRE_OXYGEN.name,
                spo2 = 90
            ),
            OxygenRecord(
                id = 2,
                dateEpochDay = day.toEpochDay(),
                measuredHour = 14,
                measuredMinute = 20,
                timestampMillis = OxygenRecord.computeTimestampMillis(day, 14, 20),
                phase = MeasurementPhase.PRE_OXYGEN.name,
                spo2 = 92
            ),
            OxygenRecord(
                id = 3,
                dateEpochDay = day.toEpochDay(),
                measuredHour = 19,
                measuredMinute = 45,
                timestampMillis = OxygenRecord.computeTimestampMillis(day, 19, 45),
                phase = MeasurementPhase.POST_OXYGEN.name,
                spo2 = 97
            )
        )

        val daily = OxygenAnalytics.buildDailySummaries(records)
        assertEquals(1, daily.size)
        assertEquals(2, daily[0].preCount)
        assertEquals(1, daily[0].postCount)
        assertEquals(91f, daily[0].avgPreSpo2!!, 0.01f)
        assertEquals(97f, daily[0].avgPostSpo2!!, 0.01f)
        assertEquals(6f, daily[0].avgDelta!!, 0.01f)
    }
}
