package com.warmoxygen.app.domain

import com.warmoxygen.app.data.FeelingTag
import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.MedicationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class SmartOxygenParserTest {

    private val today = LocalDate.of(2026, 12, 12)
    private val now = LocalTime.of(12, 0)

    @Test
    fun parsesSingleWeChatMessageWithChineseClockAndMedication() {
        val res = SmartOxygenParser.parse(
            rawInput = "上午9点半 吸氧前91，吃了药，感觉有点气短",
            fallbackDate = today,
            fallbackTime = now
        )
        assertEquals(1, res.drafts.size)
        val d = res.drafts[0]
        assertEquals(today, d.date)
        assertEquals(9, d.hour)
        assertEquals(30, d.minute)
        assertEquals(MeasurementPhase.PRE_OXYGEN, d.phase)
        assertEquals(91, d.spo2)
        assertEquals(MedicationStatus.TAKEN, d.medicationStatus)
        assertEquals(FeelingTag.SHORT_BREATH, d.feeling)
    }

    @Test
    fun parsesMultipleReadingsInOneWeChatMessage() {
        val res = SmartOxygenParser.parse(
            rawInput = "妈今天早上8:10吸氧前92，10:30吸氧后97，按时吃药了",
            fallbackDate = today,
            fallbackTime = now
        )
        assertEquals(2, res.drafts.size)
        assertEquals(8, res.drafts[0].hour)
        assertEquals(10, res.drafts[0].minute)
        assertEquals(MeasurementPhase.PRE_OXYGEN, res.drafts[0].phase)
        assertEquals(92, res.drafts[0].spo2)
        assertEquals(MedicationStatus.TAKEN, res.drafts[0].medicationStatus)

        assertEquals(10, res.drafts[1].hour)
        assertEquals(30, res.drafts[1].minute)
        assertEquals(MeasurementPhase.POST_OXYGEN, res.drafts[1].phase)
        assertEquals(97, res.drafts[1].spo2)
        assertEquals(MedicationStatus.TAKEN, res.drafts[1].medicationStatus)
    }

    @Test
    fun parsesYesterdayEveningAndMedicationAdjustment() {
        val res = SmartOxygenParser.parse(
            rawInput = "昨天晚上8点15 吸氧后 98%，换了新药后轻松多了",
            fallbackDate = today,
            fallbackTime = now
        )
        assertEquals(1, res.drafts.size)
        val d = res.drafts[0]
        assertEquals(today.minusDays(1), d.date)
        assertEquals(20, d.hour)
        assertEquals(15, d.minute)
        assertEquals(MeasurementPhase.POST_OXYGEN, d.phase)
        assertEquals(98, d.spo2)
        assertEquals(MedicationStatus.ADJUSTED, d.medicationStatus)
        assertEquals(FeelingTag.RELIEVED, d.feeling)
    }

    @Test
    fun parsesOximeterOcrWithSpo2AndHeartRateLabels() {
        val res = SmartOxygenParser.parse(
            rawInput = "%SpO2\n95\nPR bpm\n78",
            fallbackDate = today,
            fallbackTime = LocalTime.of(14, 20)
        )
        assertEquals(1, res.drafts.size)
        val d = res.drafts[0]
        assertEquals(95, d.spo2)
        assertEquals(78, d.pulseBpm)
        assertEquals(14, d.hour)
        assertEquals(20, d.minute)
    }

    @Test
    fun parsesBareTwoNumberOximeterPhoto() {
        val res = SmartOxygenParser.parse(
            rawInput = "96\n74",
            fallbackDate = today,
            fallbackTime = now
        )
        assertEquals(1, res.drafts.size)
        assertEquals(96, res.drafts[0].spo2)
        assertEquals(74, res.drafts[0].pulseBpm)
    }

    @Test
    fun ignoresHeartRateInChatText() {
        val res = SmartOxygenParser.parse(
            rawInput = "下午2点05分 心率82 血氧96 吸氧后测的",
            fallbackDate = today,
            fallbackTime = now
        )
        assertEquals(1, res.drafts.size)
        val d = res.drafts[0]
        assertEquals(14, d.hour)
        assertEquals(5, d.minute)
        assertEquals(96, d.spo2)
        assertEquals(82, d.pulseBpm)
        assertTrue(d.phaseDetectedFromText)
        assertEquals(MeasurementPhase.POST_OXYGEN, d.phase)
    }
}
