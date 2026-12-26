package com.aadil.novaupdater.ui

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class ThemeMode(val label: String, val description: String) {
    NOVA("Midnight", "Deep navy with a soft glow"),
    MATERIAL_YOU("Material You", "Colours from your wallpaper (Android 12+)"),
    AMOLED("AMOLED Black", "True black background, saves battery on OLED screens"),
}

/** Accent colours you can pick in Settings (ignored by Material You, which uses your wallpaper). */
enum class Accent(val label: String, val primary: Color, val secondary: Color) {
    TURBO("Turbo blue", Color(0xFF4F8CFF), Color(0xFF8B5CFF)),
    VOLT("Volt", Color(0xFF2ED47A), Color(0xFF00C2A8)),
    FLARE("Flare", Color(0xFFFF8A3D), Color(0xFFFF4F7B)),
    ROSE("Rose", Color(0xFFFF5FA2), Color(0xFFB45CFF)),
    AQUA("Aqua", Color(0xFF29C5F6), Color(0xFF4F8CFF)),
    AMBER("Amber", Color(0xFFFFC233), Color(0xFFFF8A3D)),
}

@Immutable
data class NovaPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val card: Color,
    val cardHigh: Color,
    val stroke: Color,
    val accent: Color,
    val accent2: Color,
    val cyan: Color,
    val green: Color,
    val amber: Color,
    val red: Color,
    val text: Color,
    val textDim: Color,
    val textFaint: Color,
    val hero: List<Color>,
)

val NovaDarkPalette = NovaPalette(
    bgTop = Color(0xFF070B18), bgBottom = Color(0xFF101A36),
    card = Color(0xFF141C31), cardHigh = Color(0xFF1B2542), stroke = Color(0xFF26335A),
    accent = Color(0xFF4F8CFF), accent2 = Color(0xFF8B5CFF), cyan = Color(0xFF3FE0F5),
    green = Color(0xFF2ED47A), amber = Color(0xFFFFB648), red = Color(0xFFFF5C6C),
    text = Color(0xFFF2F5FF), textDim = Color(0xFF9AA6C4), textFaint = Color(0xFF66729A),
    hero = listOf(Color(0xFF1D2B57), Color(0xFF16204A), Color(0xFF2A1F5C)),
)

val AmoledPalette = NovaDarkPalette.copy(
    bgTop = Color.Black, bgBottom = Color.Black,
    card = Color(0xFF0B0B0D), cardHigh = Color(0xFF141417), stroke = Color(0xFF222228),
    hero = listOf(Color(0xFF0B0F1F), Color(0xFF050505), Color(0xFF120B22)),
)

fun paletteFrom(scheme: ColorScheme): NovaPalette = NovaDarkPalette.copy(
    bgTop = scheme.background,
    bgBottom = scheme.surfaceContainerLow,
    card = scheme.surfaceContainer,
    cardHigh = scheme.surfaceContainerHighest,
    stroke = scheme.outlineVariant,
    accent = scheme.primary,
    accent2 = scheme.tertiary,
    cyan = scheme.secondary,
    text = scheme.onSurface,
    textDim = scheme.onSurfaceVariant,
    textFaint = scheme.outline,
    hero = listOf(scheme.primaryContainer, scheme.surfaceContainerHigh, scheme.tertiaryContainer),
)

val LocalNova = staticCompositionLocalOf { NovaDarkPalette }

/** Theme colours. Read them only from composable code. */
object Nova {
    val BgTop: Color @Composable @ReadOnlyComposable get() = LocalNova.current.bgTop
    val BgBottom: Color @Composable @ReadOnlyComposable get() = LocalNova.current.bgBottom
    val Card: Color @Composable @ReadOnlyComposable get() = LocalNova.current.card
    val CardHigh: Color @Composable @ReadOnlyComposable get() = LocalNova.current.cardHigh
    val Stroke: Color @Composable @ReadOnlyComposable get() = LocalNova.current.stroke
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalNova.current.accent
    val Accent2: Color @Composable @ReadOnlyComposable get() = LocalNova.current.accent2
    val Cyan: Color @Composable @ReadOnlyComposable get() = LocalNova.current.cyan
    val Green: Color @Composable @ReadOnlyComposable get() = LocalNova.current.green
    val Amber: Color @Composable @ReadOnlyComposable get() = LocalNova.current.amber
    val Red: Color @Composable @ReadOnlyComposable get() = LocalNova.current.red
    val Text: Color @Composable @ReadOnlyComposable get() = LocalNova.current.text
    val TextDim: Color @Composable @ReadOnlyComposable get() = LocalNova.current.textDim
    val TextFaint: Color @Composable @ReadOnlyComposable get() = LocalNova.current.textFaint

    val background: Brush @Composable @ReadOnlyComposable get() = Brush.verticalGradient(listOf(BgTop, BgBottom))
    val accentGradient: Brush @Composable @ReadOnlyComposable get() = Brush.horizontalGradient(listOf(Accent, Accent2))
    val heroGradient: Brush @Composable @ReadOnlyComposable get() = Brush.linearGradient(LocalNova.current.hero)
    val greenGradient: Brush
        @Composable @ReadOnlyComposable get() = Brush.linearGradient(listOf(Green.copy(alpha = 0.22f), Card))
    val amberGradient: Brush
        @Composable @ReadOnlyComposable get() = Brush.linearGradient(listOf(Amber.copy(alpha = 0.22f), Card))
}

private val type = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
)

@Composable
fun NovaTheme(mode: ThemeMode, accent: Accent = Accent.TURBO, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dynamic = mode == ThemeMode.MATERIAL_YOU && Build.VERSION.SDK_INT >= 31
    val palette = when {
        dynamic -> paletteFrom(dynamicDarkColorScheme(context))
        mode == ThemeMode.AMOLED -> AmoledPalette.copy(accent = accent.primary, accent2 = accent.secondary)
        else -> NovaDarkPalette.copy(accent = accent.primary, accent2 = accent.secondary)
    }
    val scheme = if (dynamic) {
        dynamicDarkColorScheme(context).let { if (mode == ThemeMode.AMOLED) it.copy(background = Color.Black) else it }
    } else {
        darkColorScheme(
            primary = palette.accent, secondary = palette.accent2, tertiary = palette.cyan,
            background = palette.bgTop, surface = palette.card, surfaceVariant = palette.cardHigh,
            onPrimary = Color.White, onBackground = palette.text, onSurface = palette.text,
            onSurfaceVariant = palette.textDim, outline = palette.stroke, error = palette.red,
            surfaceContainer = palette.card, surfaceContainerHigh = palette.cardHigh,
        )
    }
    CompositionLocalProvider(LocalNova provides palette) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
