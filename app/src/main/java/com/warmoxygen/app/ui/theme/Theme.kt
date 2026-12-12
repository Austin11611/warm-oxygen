package com.warmoxygen.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalWarmColors = staticCompositionLocalOf { LightWarmColors }

private val WarmLightColorScheme = lightColorScheme(
    primary = SunriseCoral,
    onPrimary = Color.White,
    primaryContainer = SunriseCoralSoft,
    onPrimaryContainer = DeepEspressoInk,
    secondary = DustySage,
    onSecondary = Color.White,
    secondaryContainer = DustySageSoft,
    onSecondaryContainer = DeepEspressoInk,
    tertiary = BotanicalSage,
    onTertiary = Color.White,
    background = MorningLinen,
    onBackground = DeepEspressoInk,
    surface = WarmAlabaster,
    onSurface = DeepEspressoInk,
    surfaceVariant = SoftApricotSurface,
    onSurfaceVariant = WarmTaupeInk,
    outline = WarmBorderLight,
    outlineVariant = SubtleDividerLight,
    error = CaringRose,
    onError = Color.White
)

private val WarmDarkColorScheme = darkColorScheme(
    primary = EveningCoral,
    onPrimary = Color(0xFF28120B),
    primaryContainer = EveningCoralSoft,
    onPrimaryContainer = EveningInkPrimary,
    secondary = EveningSage,
    onSecondary = Color(0xFF14201B),
    secondaryContainer = EveningSageSoft,
    onSecondaryContainer = EveningInkPrimary,
    tertiary = EveningBotanical,
    onTertiary = Color(0xFF102418),
    background = EveningCanvas,
    onBackground = EveningInkPrimary,
    surface = EveningCard,
    onSurface = EveningInkPrimary,
    surfaceVariant = EveningSurfaceSoft,
    onSurfaceVariant = EveningInkSecondary,
    outline = EveningBorder,
    outlineVariant = EveningDivider,
    error = EveningCaringRose,
    onError = Color(0xFF2B110E)
)

val WarmShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

object WarmTheme {
    val colors: WarmSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalWarmColors.current
}

@Composable
fun WarmOxygenTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val semanticColors = if (darkTheme) DarkWarmColors else LightWarmColors
    val materialScheme = if (darkTheme) WarmDarkColorScheme else WarmLightColorScheme

    CompositionLocalProvider(LocalWarmColors provides semanticColors) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = WarmTypography,
            shapes = WarmShapes,
            content = content
        )
    }
}
