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
    private val now = LocalTime.of(17, 0)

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

    @Test
    fun ignoresStatusBarBatteryAndLinksTextAboveEmbeddedOximeterPhoto() {
        // Realistic WeChat screenshot with status bar battery "92%", centered timestamp, text bubble, and oximeter photo
        val ocrLines = listOf(
            // Status bar noise (must be ignored!)
            OcrLineItem("17:05", 0.04f, 0.01f, 0.16f, 0.035f),
            OcrLineItem("5G", 0.72f, 0.01f, 0.78f, 0.035f),
            OcrLineItem("92%", 0.86f, 0.01f, 0.96f, 0.035f),
            // Chat title bar noise
            OcrLineItem("家人群(4)", 0.36f, 0.065f, 0.64f, 0.095f),
            // Centered chat timestamp divider
            OcrLineItem("昨天 14:20", 0.38f, 0.15f, 0.62f, 0.175f),
            // Family text bubble explaining context (no number)
            OcrLineItem("刚吸完氧测的，按时吃药了", 0.16f, 0.21f, 0.70f, 0.245f),
            // Embedded oximeter photo thumbnail right below the text
            OcrLineItem("%SpO2", 0.20f, 0.29f, 0.34f, 0.31f),
            OcrLineItem("97", 0.20f, 0.32f, 0.36f, 0.37f),
            OcrLineItem("PR bpm", 0.40f, 0.29f, 0.54f, 0.31f),
            OcrLineItem("78", 0.40f, 0.33f, 0.50f, 0.365f),
            // Bottom WeChat input bar noise
            OcrLineItem("按住 说话", 0.35f, 0.93f, 0.65f, 0.965f)
        )

        val res = SmartOxygenParser.parseOcrLayout(
            lines = ocrLines,
            isTallScreenshot = true,
            fallbackDate = today,
            fallbackTime = now
        )

        assertEquals(1, res.drafts.size)
        val d = res.drafts[0]
        assertEquals(today.minusDays(1), d.date)
        assertEquals(14, d.hour)
        assertEquals(20, d.minute)
        assertEquals(MeasurementPhase.POST_OXYGEN, d.phase)
        assertTrue(d.phaseDetectedFromText)
        assertEquals(97, d.spo2)
        assertEquals(78, d.pulseBpm)
        assertEquals(MedicationStatus.TAKEN, d.medicationStatus)
    }

    @Test
    fun linksEmbeddedPhotoWithExplanationTextBelowAndLaterTextReading() {
        val ocrLines = listOf(
            // Status bar battery 88% (noise)
            OcrLineItem("88%", 0.85f, 0.015f, 0.95f, 0.038f),
            // Reading 1: Photo first, explanation right below!
            OcrLineItem("09:10", 0.42f, 0.14f, 0.58f, 0.165f),
            OcrLineItem("91", 0.20f, 0.20f, 0.36f, 0.255f), // larger SpO2 font
            OcrLineItem("84", 0.40f, 0.22f, 0.50f, 0.250f), // smaller PR font
            OcrLineItem("吸氧前测的，有点气短", 0.18f, 0.29f, 0.68f, 0.325f),
            // Reading 2: Later text-only message
            OcrLineItem("11:25", 0.42f, 0.45f, 0.58f, 0.475f),
            OcrLineItem("吸氧后97%，感觉轻松多了", 0.18f, 0.51f, 0.72f, 0.545f)
        )

        val res = SmartOxygenParser.parseOcrLayout(
            lines = ocrLines,
            isTallScreenshot = true,
            fallbackDate = today,
            fallbackTime = now
        )

        assertEquals(2, res.drafts.size)

        assertEquals(9, res.drafts[0].hour)
        assertEquals(10, res.drafts[0].minute)
        assertEquals(MeasurementPhase.PRE_OXYGEN, res.drafts[0].phase)
        assertEquals(91, res.drafts[0].spo2)
        assertEquals(84, res.drafts[0].pulseBpm)
        assertEquals(FeelingTag.SHORT_BREATH, res.drafts[0].feeling)

        assertEquals(11, res.drafts[1].hour)
        assertEquals(25, res.drafts[1].minute)
        assertEquals(MeasurementPhase.POST_OXYGEN, res.drafts[1].phase)
        assertEquals(97, res.drafts[1].spo2)
        assertEquals(FeelingTag.RELIEVED, res.drafts[1].feeling)
    }

    @Test
    fun parsesExactUserMedisanaWeChatScreenshotFlow() {
        // Mirrors the exact real screenshot uploaded by the user:
        // status bar 12:43 + 97 battery, header 春天, avatar "2026", timestamp 12:35,
        // "吸氧前" + ROI #1 (90% / 110 bpm), "吸氧一分钟" + ROI #2 (96% / 108 bpm)
        val ocrLines = listOf(
            OcrLineItem("12:43", 0.12f, 0.02f, 0.24f, 0.045f),
            OcrLineItem("97", 0.85f, 0.02f, 0.91f, 0.045f),
            OcrLineItem("春天", 0.45f, 0.075f, 0.55f, 0.10f),
            OcrLineItem("12:35", 0.45f, 0.18f, 0.55f, 0.20f),
            OcrLineItem("2026", 0.03f, 0.23f, 0.13f, 0.26f),
            OcrLineItem("吸氧前", 0.19f, 0.23f, 0.33f, 0.26f),
            OcrLineItem("2026", 0.03f, 0.30f, 0.13f, 0.33f),
            OcrLineItem("SpO2 90% PR 110 bpm", 0.18f, 0.43f, 0.26f, 0.48f),
            OcrLineItem("2026", 0.03f, 0.55f, 0.13f, 0.58f),
            OcrLineItem("吸氧一分钟", 0.19f, 0.55f, 0.41f, 0.58f),
            OcrLineItem("2026", 0.03f, 0.62f, 0.13f, 0.65f),
            OcrLineItem("SpO2 96% PR 108 bpm", 0.19f, 0.73f, 0.29f, 0.81f),
            OcrLineItem("12:44", 0.45f, 0.87f, 0.55f, 0.89f),
            OcrLineItem("可按住 转文字", 0.32f, 0.91f, 0.68f, 0.94f)
        )

        val res = SmartOxygenParser.parseOcrLayout(
            lines = ocrLines,
            isTallScreenshot = true,
            fallbackDate = today,
            fallbackTime = now
        )

        assertEquals(2, res.drafts.size)

        assertEquals(12, res.drafts[0].hour)
        assertEquals(35, res.drafts[0].minute)
        assertEquals(MeasurementPhase.PRE_OXYGEN, res.drafts[0].phase)
        assertEquals(90, res.drafts[0].spo2)
        assertEquals(110, res.drafts[0].pulseBpm)

        assertEquals(12, res.drafts[1].hour)
        assertEquals(35, res.drafts[1].minute)
        assertEquals(MeasurementPhase.POST_OXYGEN, res.drafts[1].phase)
        assertEquals(96, res.drafts[1].spo2)
        assertEquals(108, res.drafts[1].pulseBpm)
    }

    @Test
    fun parsesCroppedThreePhotoScreenshotWithRetrospectiveDualExplanation() {
        // Mirrors the user's exact 2nd screenshot (cropped, no status bar!):
        // Photo 1 (91/121) + Photo 2 (97/115) -> "晚上 18:00 左右前面没吸氧，后面吸氧的"
        // Photo 3 (94/122) -> "晚上19:00没吸氧上完厕所"
        val ocrLines = listOf(
            OcrLineItem("SpO2 91% PR 121 bpm", 0.32f, 0.07f, 0.49f, 0.15f),
            OcrLineItem("SpO2 97% PR 115 bpm", 0.30f, 0.35f, 0.47f, 0.43f),
            OcrLineItem("晚上 18:00 左右前面没吸氧，后面吸氧的", 0.18f, 0.54f, 0.80f, 0.59f),
            OcrLineItem("SpO2 94% PR 122 bpm", 0.34f, 0.65f, 0.53f, 0.73f),
            OcrLineItem("晚上19:00没吸氧上完厕所", 0.18f, 0.88f, 0.68f, 0.91f)
        )

        val res = SmartOxygenParser.parseOcrLayout(
            lines = ocrLines,
            isTallScreenshot = true,
            fallbackDate = today,
            fallbackTime = now
        )

        assertEquals(3, res.drafts.size)

        assertEquals(18, res.drafts[0].hour)
        assertEquals(0, res.drafts[0].minute)
        assertEquals(MeasurementPhase.PRE_OXYGEN, res.drafts[0].phase)
        assertEquals(91, res.drafts[0].spo2)
        assertEquals(121, res.drafts[0].pulseBpm)

        assertEquals(18, res.drafts[1].hour)
        assertEquals(0, res.drafts[1].minute)
        assertEquals(MeasurementPhase.POST_OXYGEN, res.drafts[1].phase)
        assertEquals(97, res.drafts[1].spo2)
        assertEquals(115, res.drafts[1].pulseBpm)

        assertEquals(19, res.drafts[2].hour)
        assertEquals(0, res.drafts[2].minute)
        assertEquals(MeasurementPhase.PRE_OXYGEN, res.drafts[2].phase)
        assertEquals(94, res.drafts[2].spo2)
        assertEquals(122, res.drafts[2].pulseBpm)
    }
}
