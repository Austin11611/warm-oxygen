package com.warmoxygen.app.ui

import android.app.Activity
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warmoxygen.app.data.MeasurementPhase
import com.warmoxygen.app.data.OxygenRecord
import com.warmoxygen.app.domain.ChartReportExporter
import com.warmoxygen.app.domain.ParsedOxygenDraft
import com.warmoxygen.app.ui.adaptive.AdaptivePosture
import com.warmoxygen.app.ui.adaptive.FoldableLayoutState
import com.warmoxygen.app.ui.adaptive.rememberFoldableLayoutState
import com.warmoxygen.app.ui.components.FiveDayComparisonChartCard
import com.warmoxygen.app.ui.components.OxygenCurveChartCard
import com.warmoxygen.app.ui.components.QuickRecordContent
import com.warmoxygen.app.ui.components.QuickRecordModalSheet
import com.warmoxygen.app.ui.components.SharedImportPayload
import com.warmoxygen.app.ui.components.SmartImportModalSheet
import com.warmoxygen.app.ui.screens.HistoryListSection
import com.warmoxygen.app.ui.screens.TodayHeroCard
import com.warmoxygen.app.ui.screens.WarmGreetingHeader
import com.warmoxygen.app.ui.theme.WarmOxygenTheme
import com.warmoxygen.app.ui.theme.WarmTheme
import com.warmoxygen.app.viewmodel.OxygenUiState
import com.warmoxygen.app.viewmodel.OxygenViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class WarmDestination(
    val label: String,
    val icon: ImageVector
) {
    TODAY("今日守护", Icons.Rounded.FavoriteBorder),
    CHARTS("趋势对比", Icons.Rounded.AutoGraph),
    JOURNAL("检测明细", Icons.Rounded.Book)
}

@Composable
fun WarmOxygenApp(
    viewModel: OxygenViewModel,
    activity: Activity?,
    incomingShareFlow: StateFlow<SharedImportPayload?> = remember { MutableStateFlow(null) },
    onConsumeIncomingShare: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val incomingShare by incomingShareFlow.collectAsStateWithLifecycle()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val isDark = uiState.useDarkModeOverride ?: systemDark

    WarmOxygenTheme(darkTheme = isDark) {
        val layoutState = rememberFoldableLayoutState(activity)
        val context = LocalContext.current
        val scope = rememberCoroutineScope()

        var currentTab by rememberSaveable { mutableStateOf(WarmDestination.TODAY) }
        var showRecordSheet by remember { mutableStateOf(false) }
        var initialPhase by remember { mutableStateOf(MeasurementPhase.PRE_OXYGEN) }
        var editingRecord by remember { mutableStateOf<OxygenRecord?>(null) }
        var prefillDraft by remember { mutableStateOf<ParsedOxygenDraft?>(null) }
        var autoExpandPulse by remember { mutableStateOf(false) }

        var showSmartImportSheet by remember { mutableStateOf(false) }
        var activeSharePayload by remember { mutableStateOf<SharedImportPayload?>(null) }

        // Automatically open Smart Import sheet when user shares an image or chat text from WeChat
        LaunchedEffect(incomingShare) {
            if (incomingShare != null) {
                activeSharePayload = incomingShare
                showSmartImportSheet = true
                onConsumeIncomingShare()
            }
        }

        val openRecordPre = {
            editingRecord = null
            prefillDraft = null
            autoExpandPulse = false
            initialPhase = MeasurementPhase.PRE_OXYGEN
            showRecordSheet = true
        }
        val openRecordPost = {
            editingRecord = null
            prefillDraft = null
            autoExpandPulse = false
            initialPhase = MeasurementPhase.POST_OXYGEN
            showRecordSheet = true
        }
        val openSmartImport = {
            activeSharePayload = null
            showSmartImportSheet = true
        }
        val openEditRecord: (OxygenRecord) -> Unit = { record ->
            editingRecord = record
            prefillDraft = null
            autoExpandPulse = false
            initialPhase = record.resolvedPhase()
            showRecordSheet = true
        }
        val openBackfillPulse: (OxygenRecord) -> Unit = { record ->
            editingRecord = record
            prefillDraft = null
            autoExpandPulse = true
            initialPhase = record.resolvedPhase()
            showRecordSheet = true
        }

        val shareCurvesImage = {
            scope.launch {
                val ok = ChartReportExporter.shareCurvesImage(
                    context = context,
                    summaries = uiState.curveSummaries,
                    rangeLabel = uiState.curveRange.label
                )
                if (!ok) {
                    Toast.makeText(context, "导出趋势图失败，请重试", Toast.LENGTH_SHORT).show()
                }
            }
            Unit
        }

        val saveCurvesImage = {
            scope.launch {
                val ok = ChartReportExporter.saveCurvesImageToGallery(
                    context = context,
                    summaries = uiState.curveSummaries,
                    rangeLabel = uiState.curveRange.label
                )
                Toast.makeText(
                    context,
                    if (ok) "趋势图已保存到相册「暖氧手记」，可在微信直接发给家人" else "保存失败，请重试",
                    Toast.LENGTH_LONG
                ).show()
            }
            Unit
        }

        val shareSummary = {
            val summary = viewModel.buildDoctorSummaryText()
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "暖氧手记 · 每日多次血氧与用药摘要")
                putExtra(Intent.EXTRA_TEXT, summary)
            }
            context.startActivity(Intent.createChooser(intent, "分享血氧与用药摘要给医生或家人"))
        }

        when (layoutState.posture) {
            AdaptivePosture.COMPACT_PORTRAIT -> {
                CompactSlabAndCoverScaffold(
                    uiState = uiState,
                    layoutState = layoutState,
                    currentTab = currentTab,
                    onSelectTab = { currentTab = it },
                    isDark = isDark,
                    onToggleTheme = { viewModel.toggleDarkMode(isDark) },
                    onRecordPre = openRecordPre,
                    onRecordPost = openRecordPost,
                    onSmartImport = openSmartImport,
                    onEditRecord = openEditRecord,
                    onQuickBackfillPulse = openBackfillPulse,
                    onDeleteRecord = viewModel::deleteRecord,
                    onClearSample = viewModel::clearSampleData,
                    onSelectRange = viewModel::setCurveRange,
                    onSelectMetric = viewModel::setCurveMetric,
                    onSelectGroup = viewModel::selectFiveDayGroup,
                    onSelectComparisonMode = viewModel::setComparisonMode,
                    onShareCurvesImage = shareCurvesImage,
                    onSaveCurvesImage = saveCurvesImage,
                    onShareToDoctor = shareSummary
                )
            }

            AdaptivePosture.UNFOLDED_DUAL_PANE -> {
                UnfoldedZFoldDualPaneScaffold(
                    uiState = uiState,
                    layoutState = layoutState,
                    currentTab = currentTab,
                    onSelectTab = { currentTab = it },
                    isDark = isDark,
                    onToggleTheme = { viewModel.toggleDarkMode(isDark) },
                    onRecordPre = openRecordPre,
                    onRecordPost = openRecordPost,
                    onSmartImport = openSmartImport,
                    onEditRecord = openEditRecord,
                    onQuickBackfillPulse = openBackfillPulse,
                    onDeleteRecord = viewModel::deleteRecord,
                    onClearSample = viewModel::clearSampleData,
                    onSelectRange = viewModel::setCurveRange,
                    onSelectMetric = viewModel::setCurveMetric,
                    onSelectGroup = viewModel::selectFiveDayGroup,
                    onSelectComparisonMode = viewModel::setComparisonMode,
                    onShareCurvesImage = shareCurvesImage,
                    onSaveCurvesImage = saveCurvesImage,
                    onShareToDoctor = shareSummary
                )
            }

            AdaptivePosture.TABLETOP_SPLIT -> {
                TabletopBedsideLayout(
                    uiState = uiState,
                    viewModel = viewModel,
                    isDark = isDark,
                    onToggleTheme = { viewModel.toggleDarkMode(isDark) }
                )
            }
        }

        if (showSmartImportSheet) {
            SmartImportModalSheet(
                initialPayload = activeSharePayload,
                onDismiss = {
                    showSmartImportSheet = false
                    activeSharePayload = null
                },
                onSaveDrafts = { drafts ->
                    viewModel.saveBatchMeasurements(drafts)
                    showSmartImportSheet = false
                    activeSharePayload = null
                },
                onFineTuneInGearRecorder = { draft ->
                    showSmartImportSheet = false
                    activeSharePayload = null
                    editingRecord = null
                    prefillDraft = draft
                    initialPhase = draft.phase
                    showRecordSheet = true
                }
            )
        }

        if (showRecordSheet) {
            QuickRecordModalSheet(
                initialPhase = initialPhase,
                editingRecord = editingRecord,
                prefillDraft = prefillDraft,
                autoExpandPulse = autoExpandPulse,
                onDismiss = {
                    showRecordSheet = false
                    editingRecord = null
                    prefillDraft = null
                    autoExpandPulse = false
                },
                onSave = { date, hour, minute, phase, spo2, pulseBpm, medStatus, feeling, note, editing ->
                    viewModel.saveMeasurement(
                        date = date,
                        hour = hour,
                        minute = minute,
                        phase = phase,
                        spo2 = spo2,
                        pulseBpm = pulseBpm,
                        medicationStatus = medStatus,
                        feeling = feeling,
                        note = note,
                        editingRecord = editing
                    )
                    showRecordSheet = false
                    editingRecord = null
                    prefillDraft = null
                    autoExpandPulse = false
                }
            )
        }
    }
}

@Composable
private fun CompactSlabAndCoverScaffold(
    uiState: OxygenUiState,
    layoutState: FoldableLayoutState,
    currentTab: WarmDestination,
    onSelectTab: (WarmDestination) -> Unit,
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    onRecordPre: () -> Unit,
    onRecordPost: () -> Unit,
    onSmartImport: () -> Unit,
    onEditRecord: (OxygenRecord) -> Unit,
    onQuickBackfillPulse: (OxygenRecord) -> Unit,
    onDeleteRecord: (OxygenRecord) -> Unit,
    onClearSample: () -> Unit,
    onSelectRange: (com.warmoxygen.app.domain.CurveRange) -> Unit,
    onSelectMetric: (com.warmoxygen.app.domain.CurveMetric) -> Unit,
    onSelectGroup: (Int) -> Unit,
    onSelectComparisonMode: (com.warmoxygen.app.viewmodel.ComparisonMode) -> Unit,
    onShareCurvesImage: () -> Unit,
    onSaveCurvesImage: () -> Unit,
    onShareToDoctor: () -> Unit
) {
    val colors = WarmTheme.colors

    Scaffold(
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            Surface(
                color = colors.card,
                border = BorderStroke(1.dp, colors.border)
            ) {
                NavigationBar(
                    containerColor = Color.Transparent,
                    tonalElevation = 0.dp,
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    WarmDestination.entries.forEach { dest ->
                        val selected = dest == currentTab
                        NavigationBarItem(
                            selected = selected,
                            onClick = { onSelectTab(dest) },
                            icon = { Icon(imageVector = dest.icon, contentDescription = dest.label) },
                            label = {
                                Text(
                                    text = dest.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = colors.postOxygen,
                                selectedTextColor = colors.postOxygen,
                                indicatorColor = colors.postOxygenSoft,
                                unselectedIconColor = colors.inkMuted,
                                unselectedTextColor = colors.inkSecondary
                            )
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (currentTab != WarmDestination.TODAY) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = onSmartImport,
                        containerColor = colors.surfaceSoft,
                        contentColor = colors.postOxygen,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "智能识图与文字速录"
                        )
                    }
                    FloatingActionButton(
                        onClick = onRecordPost,
                        containerColor = colors.postOxygen,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "记一条血氧"
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                horizontal = layoutState.horizontalPaddingDp,
                vertical = 14.dp
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                WarmGreetingHeader(isDark = isDark, onToggleTheme = onToggleTheme)
            }

            when (currentTab) {
                WarmDestination.TODAY -> {
                    item {
                        TodayHeroCard(
                            uiState = uiState,
                            onRecordPre = onRecordPre,
                            onRecordPost = onRecordPost,
                            onSmartImport = onSmartImport,
                            onEditRecord = onEditRecord,
                            onClearSampleData = onClearSample
                        )
                    }
                    item {
                        OxygenCurveChartCard(
                            summaries = uiState.curveSummaries,
                            selectedRange = uiState.curveRange,
                            selectedMetric = uiState.curveMetric,
                            onSelectRange = onSelectRange,
                            onSelectMetric = onSelectMetric,
                            onShareCurvesImage = onShareCurvesImage,
                            onSaveCurvesImage = onSaveCurvesImage
                        )
                    }
                    item {
                        FiveDayComparisonChartCard(
                            groups = uiState.fiveDayGroups,
                            selectedGroupIndex = uiState.selectedGroupIndex,
                            comparisonMode = uiState.comparisonMode,
                            onSelectGroup = onSelectGroup,
                            onSelectMode = onSelectComparisonMode
                        )
                    }
                }

                WarmDestination.CHARTS -> {
                    item {
                        OxygenCurveChartCard(
                            summaries = uiState.curveSummaries,
                            selectedRange = uiState.curveRange,
                            selectedMetric = uiState.curveMetric,
                            onSelectRange = onSelectRange,
                            onSelectMetric = onSelectMetric,
                            onShareCurvesImage = onShareCurvesImage,
                            onSaveCurvesImage = onSaveCurvesImage
                        )
                    }
                    item {
                        FiveDayComparisonChartCard(
                            groups = uiState.fiveDayGroups,
                            selectedGroupIndex = uiState.selectedGroupIndex,
                            comparisonMode = uiState.comparisonMode,
                            onSelectGroup = onSelectGroup,
                            onSelectMode = onSelectComparisonMode
                        )
                    }
                }

                WarmDestination.JOURNAL -> {
                    item {
                        HistoryListSection(
                            groups = uiState.fiveDayGroups,
                            onEditRecord = onEditRecord,
                            onDeleteRecord = onDeleteRecord,
                            onShareToDoctor = onShareToDoctor
                        )
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun UnfoldedZFoldDualPaneScaffold(
    uiState: OxygenUiState,
    layoutState: FoldableLayoutState,
    currentTab: WarmDestination,
    onSelectTab: (WarmDestination) -> Unit,
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    onRecordPre: () -> Unit,
    onRecordPost: () -> Unit,
    onSmartImport: () -> Unit,
    onEditRecord: (OxygenRecord) -> Unit,
    onQuickBackfillPulse: (OxygenRecord) -> Unit,
    onDeleteRecord: (OxygenRecord) -> Unit,
    onClearSample: () -> Unit,
    onSelectRange: (com.warmoxygen.app.domain.CurveRange) -> Unit,
    onSelectMetric: (com.warmoxygen.app.domain.CurveMetric) -> Unit,
    onSelectGroup: (Int) -> Unit,
    onSelectComparisonMode: (com.warmoxygen.app.viewmodel.ComparisonMode) -> Unit,
    onShareCurvesImage: () -> Unit,
    onSaveCurvesImage: () -> Unit,
    onShareToDoctor: () -> Unit
) {
    val colors = WarmTheme.colors

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Surface(
            color = colors.card,
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier.fillMaxHeight()
        ) {
            NavigationRail(
                containerColor = Color.Transparent,
                header = {
                    Spacer(Modifier.height(14.dp))
                    FloatingActionButton(
                        onClick = onRecordPost,
                        containerColor = colors.postOxygen,
                        contentColor = Color.White,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.size(54.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "记一条血氧"
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    SmallFloatingActionButton(
                        onClick = onSmartImport,
                        containerColor = colors.postOxygenSoft,
                        contentColor = colors.postOxygen,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "智能识图与文字速录"
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                }
            ) {
                WarmDestination.entries.forEach { dest ->
                    val selected = dest == currentTab
                    NavigationRailItem(
                        selected = selected,
                        onClick = { onSelectTab(dest) },
                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                        label = {
                            Text(
                                text = dest.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                            )
                        },
                        colors = NavigationRailItemDefaults.colors(
                            selectedIconColor = colors.postOxygen,
                            selectedTextColor = colors.postOxygen,
                            indicatorColor = colors.postOxygenSoft,
                            unselectedIconColor = colors.inkMuted,
                            unselectedTextColor = colors.inkSecondary
                        )
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = layoutState.horizontalPaddingDp, vertical = 14.dp)
        ) {
            WarmGreetingHeader(isDark = isDark, onToggleTheme = onToggleTheme)
            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (currentTab == WarmDestination.JOURNAL) {
                        item {
                            HistoryListSection(
                                groups = uiState.fiveDayGroups,
                                onEditRecord = onEditRecord,
                                onQuickBackfillPulse = onQuickBackfillPulse,
                                onDeleteRecord = onDeleteRecord,
                                onShareToDoctor = onShareToDoctor
                            )
                        }
                    } else {
                        item {
                            TodayHeroCard(
                                uiState = uiState,
                                onRecordPre = onRecordPre,
                                onRecordPost = onRecordPost,
                                onSmartImport = onSmartImport,
                                onEditRecord = onEditRecord,
                                onClearSampleData = onClearSample
                            )
                        }
                        item {
                            HistoryListSection(
                                groups = uiState.fiveDayGroups.takeLast(1),
                                onEditRecord = onEditRecord,
                                onQuickBackfillPulse = onQuickBackfillPulse,
                                onDeleteRecord = onDeleteRecord,
                                onShareToDoctor = onShareToDoctor
                            )
                        }
                    }
                }

                Spacer(Modifier.width(layoutState.hingeGapDp))

                LazyColumn(
                    modifier = Modifier
                        .weight(1.05f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item {
                        OxygenCurveChartCard(
                            summaries = uiState.curveSummaries,
                            selectedRange = uiState.curveRange,
                            selectedMetric = uiState.curveMetric,
                            onSelectRange = onSelectRange,
                            onSelectMetric = onSelectMetric,
                            onShareCurvesImage = onShareCurvesImage,
                            onSaveCurvesImage = onSaveCurvesImage
                        )
                    }
                    item {
                        FiveDayComparisonChartCard(
                            groups = uiState.fiveDayGroups,
                            selectedGroupIndex = uiState.selectedGroupIndex,
                            comparisonMode = uiState.comparisonMode,
                            onSelectGroup = onSelectGroup,
                            onSelectMode = onSelectComparisonMode
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletopBedsideLayout(
    uiState: OxygenUiState,
    viewModel: OxygenViewModel,
    isDark: Boolean,
    onToggleTheme: () -> Unit
) {
    val colors = WarmTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                WarmGreetingHeader(isDark = isDark, onToggleTheme = onToggleTheme)
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OxygenCurveChartCard(
                        summaries = uiState.curveSummaries,
                        selectedRange = uiState.curveRange,
                        selectedMetric = uiState.curveMetric,
                        onSelectRange = viewModel::setCurveRange,
                        onSelectMetric = viewModel::setCurveMetric,
                        modifier = Modifier.weight(1f)
                    )
                    FiveDayComparisonChartCard(
                        groups = uiState.fiveDayGroups,
                        selectedGroupIndex = uiState.selectedGroupIndex,
                        comparisonMode = uiState.comparisonMode,
                        onSelectGroup = viewModel::selectFiveDayGroup,
                        onSelectMode = viewModel::setComparisonMode,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(4.dp)
                    .background(colors.border, RoundedCornerShape(999.dp))
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            item {
                QuickRecordContent(
                    initialPhase = MeasurementPhase.PRE_OXYGEN,
                    editingRecord = null,
                    onClose = null,
                    onSave = { date, hour, minute, phase, spo2, pulseBpm, medStatus, feeling, note, editing ->
                        viewModel.saveMeasurement(
                            date = date,
                            hour = hour,
                            minute = minute,
                            phase = phase,
                            spo2 = spo2,
                            pulseBpm = pulseBpm,
                            medicationStatus = medStatus,
                            feeling = feeling,
                            note = note,
                            editingRecord = editing
                        )
                    }
                )
            }
        }
    }
}
