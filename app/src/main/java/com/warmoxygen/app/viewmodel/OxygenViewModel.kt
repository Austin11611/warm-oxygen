package com.warmoxygen.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.warmoxygen.app.data.FeelingTag
import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.MedicationStatus
import com.warmoxygen.app.data.OxygenRecord
import com.warmoxygen.app.data.OxygenRepository
import com.warmoxygen.app.domain.CurveMetric
import com.warmoxygen.app.domain.CurveRange
import com.warmoxygen.app.domain.DailyOxygenSummary
import com.warmoxygen.app.domain.FiveDayGroup
import com.warmoxygen.app.domain.OxygenAnalytics
import com.warmoxygen.app.domain.ParsedOxygenDraft
import com.warmoxygen.app.domain.WarmStatusFeedback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

enum class ComparisonMode(val label: String) {
    WITHIN_GROUP("组内每日对比"),
    ACROSS_GROUPS("各5天组均值")
}

data class OxygenUiState(
    val records: List<OxygenRecord> = emptyList(),
    val dailySummaries: List<DailyOxygenSummary> = emptyList(),
    val curveSummaries: List<DailyOxygenSummary> = emptyList(),
    val fiveDayGroups: List<FiveDayGroup> = emptyList(),
    val selectedGroupIndex: Int = 0,
    val curveRange: CurveRange = CurveRange.DAYS_15,
    val curveMetric: CurveMetric = CurveMetric.SPO2,
    val comparisonMode: ComparisonMode = ComparisonMode.WITHIN_GROUP,
    val latestRecord: OxygenRecord? = null,
    val todaySummary: DailyOxygenSummary? = null,
    val feedback: WarmStatusFeedback = OxygenAnalytics.buildWarmFeedback(null, null, null),
    val hasSampleData: Boolean = false,
    val useDarkModeOverride: Boolean? = null
) {
    val activeFiveDayGroup: FiveDayGroup?
        get() = fiveDayGroups.getOrNull(selectedGroupIndex)
            ?: fiveDayGroups.lastOrNull()
}

class OxygenViewModel(
    private val repository: OxygenRepository
) : ViewModel() {

    private val curveRange = MutableStateFlow(CurveRange.DAYS_15)
    private val curveMetric = MutableStateFlow(CurveMetric.SPO2)
    private val selectedGroupIdx = MutableStateFlow<Int?>(null)
    private val comparisonMode = MutableStateFlow(ComparisonMode.WITHIN_GROUP)
    private val darkModeOverride = MutableStateFlow<Boolean?>(null)

    init {
        viewModelScope.launch {
            repository.ensureSeededOnFirstLaunch()
        }
    }

    val uiState: StateFlow<OxygenUiState> = combine(
        repository.allRecords,
        curveRange,
        curveMetric,
        selectedGroupIdx,
        comparisonMode,
        darkModeOverride
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val records = values[0] as List<OxygenRecord>
        val range = values[1] as CurveRange
        val metric = values[2] as CurveMetric
        val chosenGroupIdx = values[3] as Int?
        val compMode = values[4] as ComparisonMode
        val darkOverride = values[5] as Boolean?

        val daily = OxygenAnalytics.buildDailySummaries(records)
        val groups = OxygenAnalytics.buildFiveDayGroups(daily)
        val safeGroupIdx = when {
            groups.isEmpty() -> 0
            chosenGroupIdx == null -> groups.lastIndex
            else -> chosenGroupIdx.coerceIn(0, groups.lastIndex)
        }
        val today = LocalDate.now()
        val todaySummary = daily.firstOrNull { it.date == today } ?: daily.lastOrNull()
        val latest = records.firstOrNull()
        val latestGroup = groups.lastOrNull()

        OxygenUiState(
            records = records,
            dailySummaries = daily,
            curveSummaries = OxygenAnalytics.filterForCurveRange(daily, range),
            fiveDayGroups = groups,
            selectedGroupIndex = safeGroupIdx,
            curveRange = range,
            curveMetric = metric,
            comparisonMode = compMode,
            latestRecord = latest,
            todaySummary = todaySummary,
            feedback = OxygenAnalytics.buildWarmFeedback(latest, todaySummary, latestGroup),
            hasSampleData = records.any { it.isSample },
            useDarkModeOverride = darkOverride
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = OxygenUiState()
    )

    fun setCurveRange(range: CurveRange) {
        curveRange.value = range
    }

    fun setCurveMetric(metric: CurveMetric) {
        curveMetric.value = metric
    }

    fun setComparisonMode(mode: ComparisonMode) {
        comparisonMode.value = mode
    }

    fun selectFiveDayGroup(index: Int) {
        selectedGroupIdx.value = index
    }

    fun toggleDarkMode(currentIsDark: Boolean) {
        darkModeOverride.value = !currentIsDark
    }

    fun saveMeasurement(
        date: LocalDate,
        hour: Int,
        minute: Int,
        phase: MeasurementPhase,
        spo2: Int,
        pulseBpm: Int?,
        medicationStatus: MedicationStatus,
        feeling: FeelingTag,
        note: String,
        editingRecord: OxygenRecord? = null
    ) {
        viewModelScope.launch {
            val safeHour = hour.coerceIn(0, 23)
            val safeMinute = minute.coerceIn(0, 59)
            val safePulse = pulseBpm?.coerceIn(35, 200)
            val ts = OxygenRecord.computeTimestampMillis(date, safeHour, safeMinute)

            if (editingRecord != null) {
                repository.updateRecord(
                    editingRecord.copy(
                        dateEpochDay = date.toEpochDay(),
                        measuredHour = safeHour,
                        measuredMinute = safeMinute,
                        timestampMillis = ts,
                        phase = phase.name,
                        spo2 = spo2.coerceIn(70, 100),
                        pulseBpm = safePulse,
                        medicationStatus = medicationStatus.name,
                        feelingTag = feeling.name,
                        note = note.trim(),
                        isSample = false
                    )
                )
            } else {
                repository.saveRecord(
                    OxygenRecord(
                        dateEpochDay = date.toEpochDay(),
                        measuredHour = safeHour,
                        measuredMinute = safeMinute,
                        timestampMillis = ts,
                        phase = phase.name,
                        spo2 = spo2.coerceIn(70, 100),
                        pulseBpm = safePulse,
                        medicationStatus = medicationStatus.name,
                        feelingTag = feeling.name,
                        note = note.trim(),
                        isSample = false
                    )
                )
                selectedGroupIdx.value = null
            }
        }
    }

    fun saveBatchMeasurements(drafts: List<ParsedOxygenDraft>) {
        if (drafts.isEmpty()) return
        viewModelScope.launch {
            val entities = drafts.map { d ->
                val safeH = d.hour.coerceIn(0, 23)
                val safeM = d.minute.coerceIn(0, 59)
                OxygenRecord(
                    dateEpochDay = d.date.toEpochDay(),
                    measuredHour = safeH,
                    measuredMinute = safeM,
                    timestampMillis = OxygenRecord.computeTimestampMillis(d.date, safeH, safeM),
                    phase = d.phase.name,
                    spo2 = d.spo2.coerceIn(70, 100),
                    pulseBpm = d.pulseBpm?.coerceIn(35, 200),
                    medicationStatus = d.medicationStatus.name,
                    feelingTag = d.feeling.name,
                    note = d.note.trim(),
                    isSample = false
                )
            }
            repository.saveAll(entities)
            selectedGroupIdx.value = null
        }
    }

    fun deleteRecord(record: OxygenRecord) {
        viewModelScope.launch {
            repository.deleteRecord(record)
        }
    }

    fun clearSampleData() {
        viewModelScope.launch {
            repository.clearSampleData()
        }
    }

    fun buildDoctorSummaryText(): String {
        val state = uiState.value
        return OxygenAnalytics.buildDoctorShareSummary(state.fiveDayGroups, state.records)
    }

    class Factory(private val repository: OxygenRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OxygenViewModel(repository) as T
        }
    }
}
