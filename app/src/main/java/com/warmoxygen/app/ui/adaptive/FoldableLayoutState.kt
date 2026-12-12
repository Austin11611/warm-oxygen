package com.warmoxygen.app.ui.adaptive

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker

enum class AdaptivePosture {
    /** Standard slab phone or Z Fold8 folded cover screen */
    COMPACT_PORTRAIT,
    /** Z Fold8 unfolded inner screen or tablet: hinge-aware dual pane */
    UNFOLDED_DUAL_PANE,
    /** Z Fold8 half-opened horizontally (Tabletop bedside posture) */
    TABLETOP_SPLIT
}

@Immutable
data class FoldableLayoutState(
    val posture: AdaptivePosture,
    val hingeGapDp: Dp,
    val horizontalPaddingDp: Dp,
    val isNarrowCoverScreen: Boolean
)

@Composable
fun rememberFoldableLayoutState(activity: Activity?): FoldableLayoutState {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenWidthDp = configuration.screenWidthDp
    var foldingFeature by remember { mutableStateOf<FoldingFeature?>(null) }

    LaunchedEffect(activity) {
        if (activity == null) return@LaunchedEffect
        WindowInfoTracker.getOrCreate(activity)
            .windowLayoutInfo(activity)
            .collect { info ->
                foldingFeature = info.displayFeatures
                    .filterIsInstance<FoldingFeature>()
                    .firstOrNull()
            }
    }

    val feature = foldingFeature
    val isTabletop = feature != null &&
        feature.state == FoldingFeature.State.HALF_OPENED &&
        feature.orientation == FoldingFeature.Orientation.HORIZONTAL

    val isBookOrUnfolded = (feature != null &&
        feature.orientation == FoldingFeature.Orientation.VERTICAL) ||
        screenWidthDp >= 640

    val posture = when {
        isTabletop -> AdaptivePosture.TABLETOP_SPLIT
        isBookOrUnfolded -> AdaptivePosture.UNFOLDED_DUAL_PANE
        else -> AdaptivePosture.COMPACT_PORTRAIT
    }

    val hingeGapDp = if (feature != null && feature.isSeparating) {
        with(density) { feature.bounds.width().toDp().coerceAtLeast(24.dp) }
    } else {
        24.dp
    }

    val horizontalPaddingDp = when {
        posture == AdaptivePosture.UNFOLDED_DUAL_PANE -> 24.dp
        screenWidthDp <= 370 -> 14.dp // Z Fold8 narrow cover screen comfortable breathing margin
        else -> 18.dp
    }

    return FoldableLayoutState(
        posture = posture,
        hingeGapDp = hingeGapDp,
        horizontalPaddingDp = horizontalPaddingDp,
        isNarrowCoverScreen = screenWidthDp <= 380
    )
}
