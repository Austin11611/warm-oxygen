package com.warmoxygen.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// --- Light Palette: Morning Linen & Sunlit Terracotta ---
val MorningLinen = Color(0xFFFAF5EF)
val WarmAlabaster = Color(0xFFFFFDF9)
val SoftApricotSurface = Color(0xFFF4EAE0)
val WarmBorderLight = Color(0xFFEBDED0)
val SubtleDividerLight = Color(0xFFF0E5D9)

val DeepEspressoInk = Color(0xFF2E241E)
val WarmTaupeInk = Color(0xFF6B5A4F)
val MutedSandInk = Color(0xFF8C7B70)

// Primary & Post-Oxygen: Sunrise Terracotta Coral
val SunriseCoral = Color(0xFFC85F42)
val SunriseCoralBright = Color(0xFFD97254)
val SunriseCoralSoft = Color(0xFFFBECE6)
val WarmHoneyGold = Color(0xFFE5A46A)

// Pre-Oxygen: Calm Dusty Sage-Slate (peaceful, non-alarming)
val DustySage = Color(0xFF6E8077)
val DustySageLight = Color(0xFF889A91)
val DustySageSoft = Color(0xFFECF1EE)

// Positive Improvement / Comfort Zone: Warm Botanical Green
val BotanicalSage = Color(0xFF3E6F50)
val BotanicalSageSoft = Color(0xFFE9F3EC)

// Gentle Caring Attention (Low SpO2 < 90%): Soft Terracotta Rose
val CaringRose = Color(0xFFB34436)
val CaringRoseSoft = Color(0xFFFAEAE7)

// --- Dark Palette: Evening Warm Lamp ---
val EveningCanvas = Color(0xFF1A1512)
val EveningCard = Color(0xFF251F1B)
val EveningSurfaceSoft = Color(0xFF302722)
val EveningBorder = Color(0xFF3D322B)
val EveningDivider = Color(0xFF332A24)

val EveningInkPrimary = Color(0xFFF4ECE3)
val EveningInkSecondary = Color(0xFFC3B4A7)
val EveningInkMuted = Color(0xFF96877B)

val EveningCoral = Color(0xFFE88263)
val EveningCoralSoft = Color(0xFF3D261F)
val EveningSage = Color(0xFF93ABA0)
val EveningSageSoft = Color(0xFF25302B)
val EveningBotanical = Color(0xFF7BB38E)
val EveningBotanicalSoft = Color(0xFF203227)
val EveningCaringRose = Color(0xFFE2786B)
val EveningCaringRoseSoft = Color(0xFF3D221F)

@Immutable
data class WarmSemanticColors(
    val canvas: Color,
    val card: Color,
    val surfaceSoft: Color,
    val border: Color,
    val divider: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val postOxygen: Color,
    val postOxygenBright: Color,
    val postOxygenSoft: Color,
    val preOxygen: Color,
    val preOxygenSoft: Color,
    val ribbonTop: Color,
    val ribbonBottom: Color,
    val positive: Color,
    val positiveSoft: Color,
    val attention: Color,
    val attentionSoft: Color,
    val comfortBand: Color,
    val isDark: Boolean
)

val LightWarmColors = WarmSemanticColors(
    canvas = MorningLinen,
    card = WarmAlabaster,
    surfaceSoft = SoftApricotSurface,
    border = WarmBorderLight,
    divider = SubtleDividerLight,
    inkPrimary = DeepEspressoInk,
    inkSecondary = WarmTaupeInk,
    inkMuted = MutedSandInk,
    postOxygen = SunriseCoral,
    postOxygenBright = SunriseCoralBright,
    postOxygenSoft = SunriseCoralSoft,
    preOxygen = DustySage,
    preOxygenSoft = DustySageSoft,
    ribbonTop = Color(0x47E5A46A),
    ribbonBottom = Color(0x14D97254),
    positive = BotanicalSage,
    positiveSoft = BotanicalSageSoft,
    attention = CaringRose,
    attentionSoft = CaringRoseSoft,
    comfortBand = Color(0x143E6F50),
    isDark = false
)

val DarkWarmColors = WarmSemanticColors(
    canvas = EveningCanvas,
    card = EveningCard,
    surfaceSoft = EveningSurfaceSoft,
    border = EveningBorder,
    divider = EveningDivider,
    inkPrimary = EveningInkPrimary,
    inkSecondary = EveningInkSecondary,
    inkMuted = EveningInkMuted,
    postOxygen = EveningCoral,
    postOxygenBright = Color(0xFFF09A7E),
    postOxygenSoft = EveningCoralSoft,
    preOxygen = EveningSage,
    preOxygenSoft = EveningSageSoft,
    ribbonTop = Color(0x3DE88263),
    ribbonBottom = Color(0x1293ABA0),
    positive = EveningBotanical,
    positiveSoft = EveningBotanicalSoft,
    attention = EveningCaringRose,
    attentionSoft = EveningCaringRoseSoft,
    comfortBand = Color(0x1A7BB38E),
    isDark = true
)
