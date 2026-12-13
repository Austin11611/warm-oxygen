package com.warmoxygen.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.WarmOxygenDatabase
import com.warmoxygen.app.domain.CurveRange
import com.warmoxygen.app.domain.OxygenAnalytics
import com.warmoxygen.app.ui.components.FiveDayComparisonChartCard
import com.warmoxygen.app.ui.components.OxygenCurveChartCard
import com.warmoxygen.app.ui.components.QuickRecordContent
import com.warmoxygen.app.ui.screens.TodayHeroCard
import com.warmoxygen.app.ui.screens.WarmGreetingHeader
import com.warmoxygen.app.ui.theme.WarmOxygenTheme
import com.warmoxygen.app.ui.theme.WarmTheme
import com.warmoxygen.app.viewmodel.ComparisonMode
import com.warmoxygen.app.viewmodel.OxygenUiState
import java.time.LocalDate

private fun samplePreviewState(): OxygenUiState {
    val sampleRecords = WarmOxygenDatabase.buildGentleSampleData(LocalDate.of(2026, 12, 11))
        .sortedByDescending { it.timestampMillis }
    val daily = OxygenAnalytics.buildDailySummaries(sampleRecords)
    val groups = OxygenAnalytics.buildFiveDayGroups(daily)
    val latest = sampleRecords.firstOrNull()
    val todaySummary = daily.lastOrNull()
    return OxygenUiState(
        records = sampleRecords,
        dailySummaries = daily,
        curveSummaries = daily,
        fiveDayGroups = groups,
        selectedGroupIndex = groups.lastIndex.coerceAtLeast(0),
        curveRange = CurveRange.DAYS_15,
        comparisonMode = ComparisonMode.WITHIN_GROUP,
        latestRecord = latest,
        todaySummary = todaySummary,
        feedback = OxygenAnalytics.buildWarmFeedback(latest, todaySummary, groups.lastOrNull()),
        hasSampleData = false
    )
}

@Preview(
    name = "直板机 · 晨光暖纸",
    showBackground = true,
    widthDp = 412,
    heightDp = 915
)
@Composable
fun SlabPhoneWarmLightPreview() {
    val state = samplePreviewState()
    WarmOxygenTheme(darkTheme = false) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(WarmTheme.colors.canvas)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            WarmGreetingHeader(isDark = false, onToggleTheme = {})
            TodayHeroCard(
                uiState = state,
                onRecordPre = {},
                onRecordPost = {},
                onSmartImport = {},
                onEditRecord = {},
                onClearSampleData = {}
            )
            OxygenCurveChartCard(
                summaries = state.curveSummaries,
                selectedRange = state.curveRange,
                onSelectRange = {}
            )
            FiveDayComparisonChartCard(
                groups = state.fiveDayGroups,
                selectedGroupIndex = state.selectedGroupIndex,
                comparisonMode = state.comparisonMode,
                onSelectGroup = {},
                onSelectMode = {}
            )
        }
    }
}

@Preview(
    name = "齿轮拨盘录入页",
    showBackground = true,
    widthDp = 412,
    heightDp = 860
)
@Composable
fun GearTimeRecorderPreview() {
    WarmOxygenTheme(darkTheme = false) {
        QuickRecordContent(
            initialPhase = MeasurementPhase.PRE_OXYGEN,
            editingRecord = null,
            onClose = {},
            onSave = { _, _, _, _, _, _, _, _, _, _ -> },
            modifier = Modifier
                .fillMaxSize()
                .background(WarmTheme.colors.canvas)
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        )
    }
}

@Preview(
    name = "Galaxy Z Fold8 · 展开双栏",
    showBackground = true,
    widthDp = 884,
    heightDp = 760
)
@Composable
fun ZFold8UnfoldedDualPanePreview() {
    val state = samplePreviewState()
    WarmOxygenTheme(darkTheme = false) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(WarmTheme.colors.canvas)
                .padding(22.dp)
        ) {
            WarmGreetingHeader(isDark = false, onToggleTheme = {})
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.weight(0.95f)) {
                    TodayHeroCard(
                        uiState = state,
                        onRecordPre = {},
                        onRecordPost = {},
                        onSmartImport = {},
                        onEditRecord = {},
                        onClearSampleData = {}
                    )
                }
                Spacer(Modifier.width(28.dp))
                Column(
                    modifier = Modifier.weight(1.05f),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    OxygenCurveChartCard(
                        summaries = state.curveSummaries,
                        selectedRange = state.curveRange,
                        onSelectRange = {}
                    )
                    FiveDayComparisonChartCard(
                        groups = state.fiveDayGroups,
                        selectedGroupIndex = state.selectedGroupIndex,
                        comparisonMode = state.comparisonMode,
                        onSelectGroup = {},
                        onSelectMode = {}
                    )
                }
            }
        }
    }
}
