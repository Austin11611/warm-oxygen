package com.warmoxygen.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.warmoxygen.app.ui.theme.WarmTheme

@Composable
fun WarmCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    containerColor: Color = WarmTheme.colors.card,
    contentPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = BorderStroke(1.dp, WarmTheme.colors.border),
        shadowElevation = if (WarmTheme.colors.isDark) 0.dp else 2.dp,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun LegendDot(
    color: Color,
    label: String,
    isDashed: Boolean = false
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (isDashed) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(
                    Modifier
                        .size(width = 6.dp, height = 3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(color)
                )
                Box(
                    Modifier
                        .size(width = 4.dp, height = 3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(color.copy(alpha = 0.7f))
                )
            }
        } else {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = WarmTheme.colors.inkSecondary
        )
    }
}

@Composable
fun DeltaBadge(
    deltaText: String,
    isPositive: Boolean = true,
    modifier: Modifier = Modifier
) {
    val bg = if (isPositive) WarmTheme.colors.positiveSoft else WarmTheme.colors.attentionSoft
    val fg = if (isPositive) WarmTheme.colors.positive else WarmTheme.colors.attention
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = deltaText,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = fg
        )
    }
}

/**
 * Gentle slow breathing orb symbolizing calm, unhurried oxygen therapy.
 */
@Composable
fun WarmBreathingHalo(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    animate: Boolean = true
) {
    val colors = WarmTheme.colors
    val scale = if (animate) {
        val transition = rememberInfiniteTransition(label = "breathHalo")
        val animated by transition.animateFloat(
            initialValue = 0.84f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "breathScale"
        )
        animated
    } else {
        0.92f
    }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = (this.size.minDimension / 2f) * scale
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.postOxygenBright.copy(alpha = 0.36f),
                        colors.postOxygen.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    radius = r
                ),
                radius = r
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.postOxygenBright,
                        colors.postOxygen
                    ),
                    radius = this.size.minDimension * 0.24f
                ),
                radius = this.size.minDimension * 0.22f
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = WarmTheme.colors.inkPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarmTheme.colors.inkSecondary
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}
