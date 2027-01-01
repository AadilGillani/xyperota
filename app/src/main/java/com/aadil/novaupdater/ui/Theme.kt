package com.aadil.novaupdater.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** How the app is laid out: like a HyperOS system app, or XyperOTA's own look. */
enum class UiStyle(val label: String, val description: String) {
    HYPEROS("HyperOS", "Looks like HyperOS Settings and Updater"),
    STANDARD("Classic", "The original look, with gradients"),
}

/** Light or dark. */
enum class ThemeMode(val label: String, val description: String) {
    SYSTEM("System", "Follows your phone's dark mode"),
    LIGHT("Light", "Always light"),
    DARK("Dark", "Always dark"),
    AMOLED("AMOLED", "True black, saves battery on OLED screens"),
}

/** Colours you can pick in Settings. MONET takes them from your wallpaper (Android 12+). */
enum class Accent(val label: String, val primary: Color, val secondary: Color) {
    XYPER("XyperOTA", Color(0xFFFF7A1A), Color(0xFFFF9F33)),
    HYPER("HyperOS blue", Color(0xFF3482FF), Color(0xFF3482FF)),
    MONET("Monet", Color(0xFF3482FF), Color(0xFF3482FF)),
    TURBO("Violet", Color(0xFF4F8CFF), Color(0xFF8B5CFF)),
    VOLT("Green", Color(0xFF22B573), Color(0xFF00B3A1)),
    FLARE("Orange", Color(0xFFFF7A2F), Color(0xFFFF4F7B)),
    ROSE("Rose", Color(0xFFF2508F), Color(0xFFB45CFF)),
    AQUA("Aqua", Color(0xFF14A9E0), Color(0xFF4F8CFF)),
    AMBER("Amber", Color(0xFFF5A700), Color(0xFFFF8A3D));

    companion object {
        fun fromSetting(name: String?): Accent = entries.firstOrNull { it.name == name } ?: XYPER
    }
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
    val hyper: Boolean = false,
    val light: Boolean = false,
)

val NovaDarkPalette = NovaPalette(
    bgTop = Color(0xFF070B18), bgBottom = Color(0xFF101A36),
    card = Color(0xFF141C31), cardHigh = Color(0xFF1B2542), stroke = Color(0xFF26335A),
    accent = Color(0xFF4F8CFF), accent2 = Color(0xFF8B5CFF), cyan = Color(0xFF3FE0F5),
    green = Color(0xFF2ED47A), amber = Color(0xFFFFB648), red = Color(0xFFFF5C6C),
    text = Color(0xFFF2F5FF), textDim = Color(0xFFB0BCD5), textFaint = Color(0xFF9FAFD0),
    hero = listOf(Color(0xFF1D2B57), Color(0xFF16204A), Color(0xFF2A1F5C)),
)

val AmoledPalette = NovaDarkPalette.copy(
    bgTop = Color.Black, bgBottom = Color.Black,
    card = Color(0xFF0B0B0D), cardHigh = Color(0xFF141417), stroke = Color(0xFF222228),
    hero = listOf(Color(0xFF0B0F1F), Color(0xFF050505), Color(0xFF120B22)),
)

val NovaLightPalette = NovaPalette(
    bgTop = Color(0xFFF3F5FB), bgBottom = Color(0xFFE9EEFA),
    card = Color.White, cardHigh = Color(0xFFEDF0F7), stroke = Color(0xFFDCE1EE),
    accent = Color(0xFF3A6FF0), accent2 = Color(0xFF7B4DF2), cyan = Color(0xFF0098C7),
    green = Color(0xFF16A35A), amber = Color(0xFFD98700), red = Color(0xFFE5374A),
    text = Color(0xFF10172B), textDim = Color(0xFF5B6684), textFaint = Color(0xFF67718C),
    hero = listOf(Color(0xFFE3EAFF), Color(0xFFF1F3FC), Color(0xFFEDE5FF)),
    light = true,
)

/** HyperOS Settings colours: light grey page, white cards, no outlines. */
val HyperLightPalette = NovaPalette(
    bgTop = Color(0xFFF7F7F7), bgBottom = Color(0xFFF7F7F7),
    card = Color.White, cardHigh = Color(0xFFF0F0F0), stroke = Color(0xFFE8E8E8),
    accent = Color(0xFF3482FF), accent2 = Color(0xFF3482FF), cyan = Color(0xFF14A9E0),
    green = Color(0xFF1DB26B), amber = Color(0xFFFF8A00), red = Color(0xFFF2443A),
    text = Color(0xFF1A1A1A), textDim = Color(0xFF5E5E5E), textFaint = Color(0xFF666666),
    hero = listOf(Color.White, Color.White, Color.White),
    hyper = true, light = true,
)

val HyperDarkPalette = HyperLightPalette.copy(
    bgTop = Color(0xFF0E0E0E), bgBottom = Color(0xFF0E0E0E),
    card = Color(0xFF1E1E1E), cardHigh = Color(0xFF2A2A2A), stroke = Color(0xFF2C2C2C),
    accent = Color(0xFF4D93FF), accent2 = Color(0xFF4D93FF),
    green = Color(0xFF2BC37B), amber = Color(0xFFFF9F2E), red = Color(0xFFFF5A50),
    text = Color(0xFFF2F2F2), textDim = Color(0xFFBDBDBD), textFaint = Color(0xFFA6A6A6),
    hero = listOf(Color(0xFF1E1E1E), Color(0xFF1E1E1E), Color(0xFF1E1E1E)),
    light = false,
)

val HyperAmoledPalette = HyperDarkPalette.copy(
    bgTop = Color.Black, bgBottom = Color.Black,
    card = Color(0xFF141414), cardHigh = Color(0xFF222222), stroke = Color(0xFF1E1E1E),
    hero = listOf(Color(0xFF141414), Color(0xFF141414), Color(0xFF141414)),
)

/** Mohamed's XyperOTA colours. Keep AMOLED surfaces black in either layout. */
internal fun xyperPalette(base: NovaPalette, amoled: Boolean): NovaPalette {
    val light = base.light
    val page = when {
        amoled -> Color.Black
        light -> Color(0xFFF4F6F9)
        else -> Color(0xFF0B1B2E)
    }
    val card = if (amoled) base.card else if (light) Color.White else Color(0xFF14304D)
    val raised = if (amoled) base.cardHigh else if (light) Color(0xFFEDF2F7) else Color(0xFF193753)
    val dim = if (light) Color(0xFF4A5B6E) else Color(0xFFB4C2D3)
    return base.copy(
        bgTop = page, bgBottom = if (base.hyper || amoled) page else raised,
        card = card, cardHigh = raised,
        stroke = if (light) Color(0xFFDBE3EC) else Color(0xFF2C4761),
        text = if (light) Color(0xFF0F2A44) else Color.White, textDim = dim, textFaint = dim,
        accent = if (light) Color(0xFFB84A00) else Color(0xFFFF9F33),
        accent2 = if (light) Color(0xFFA94000) else Color(0xFFFF7A1A),
        hero = listOf(card, raised, card),
    )
}

internal fun accentInk(primary: Color, secondary: Color): Color =
    readableText(Color(0xFF0F2A44), listOf(primary, secondary))

/** Builds the app's palette from Monet colours, keeping the status colours of the base palette. */
fun paletteFrom(scheme: ColorScheme, base: NovaPalette, amoled: Boolean): NovaPalette = base.copy(
    bgTop = if (amoled) Color.Black else if (base.hyper) scheme.surfaceContainerLow else scheme.background,
    bgBottom = if (amoled) Color.Black else scheme.surfaceContainerLow,
    card = if (amoled) Color(0xFF121212) else if (base.hyper) scheme.surfaceContainerLowest.takeIf { base.light } ?: scheme.surfaceContainer else scheme.surfaceContainer,
    cardHigh = scheme.surfaceContainerHighest,
    stroke = scheme.outlineVariant,
    accent = scheme.primary,
    accent2 = if (base.hyper) scheme.primary else scheme.tertiary,
    cyan = scheme.secondary,
    text = scheme.onSurface,
    textDim = scheme.onSurfaceVariant,
    textFaint = scheme.outline,
    hero = listOf(scheme.primaryContainer, scheme.surfaceContainerHigh, scheme.tertiaryContainer),
)

val LocalNova = staticCompositionLocalOf { HyperLightPalette }

/** Theme colours. Read them only from composable code. */
object Nova {
    val BgTop: Color @Composable @ReadOnlyComposable get() = LocalNova.current.bgTop
    val BgBottom: Color @Composable @ReadOnlyComposable get() = LocalNova.current.bgBottom
    val Card: Color @Composable @ReadOnlyComposable get() = LocalNova.current.card
    val CardHigh: Color @Composable @ReadOnlyComposable get() = LocalNova.current.cardHigh
    val Stroke: Color @Composable @ReadOnlyComposable get() = LocalNova.current.stroke
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalNova.current.accent
    val OnAccent: Color @Composable @ReadOnlyComposable get() = accentInk(Accent, if (Hyper) Accent else Accent2)
    val Accent2: Color @Composable @ReadOnlyComposable get() = LocalNova.current.accent2
    val Cyan: Color @Composable @ReadOnlyComposable get() = LocalNova.current.cyan
    val Green: Color @Composable @ReadOnlyComposable get() = LocalNova.current.green
    val Amber: Color @Composable @ReadOnlyComposable get() = LocalNova.current.amber
    val Red: Color @Composable @ReadOnlyComposable get() = LocalNova.current.red
    val Text: Color @Composable @ReadOnlyComposable get() = LocalNova.current.text
    val TextDim: Color @Composable @ReadOnlyComposable get() = LocalNova.current.textDim
    val TextFaint: Color @Composable @ReadOnlyComposable get() = LocalNova.current.textFaint

    /** True in the HyperOS style. */
    val Hyper: Boolean @Composable @ReadOnlyComposable get() = LocalNova.current.hyper
    val Light: Boolean @Composable @ReadOnlyComposable get() = LocalNova.current.light

    /** Codes and build numbers: the system font in the HyperOS style (MiSans on HyperOS), monospace otherwise. */
    val Mono: FontFamily @Composable @ReadOnlyComposable get() = if (LocalNova.current.hyper) FontFamily.Default else FontFamily.Monospace

    private fun solid(c: Color) = Brush.linearGradient(listOf(c, c))

    val background: Brush
        @Composable @ReadOnlyComposable get() = if (Hyper) solid(BgTop) else Brush.verticalGradient(listOf(BgTop, BgBottom))
    val accentGradient: Brush
        @Composable @ReadOnlyComposable get() = if (Hyper) solid(Accent) else Brush.horizontalGradient(listOf(Accent, Accent2))
    val heroGradient: Brush
        @Composable @ReadOnlyComposable get() = if (Hyper) solid(Card) else Brush.linearGradient(LocalNova.current.hero)
    val greenGradient: Brush
        @Composable @ReadOnlyComposable get() = if (Hyper) solid(Card) else Brush.linearGradient(listOf(Green.copy(alpha = 0.22f), Card))
    val amberGradient: Brush
        @Composable @ReadOnlyComposable get() = if (Hyper) solid(Card) else Brush.linearGradient(listOf(Amber.copy(alpha = 0.22f), Card))
}

/** WCAG 2.x contrast ratio for opaque palette colours. */
internal fun textContrast(a: Color, b: Color): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}

/** Retain the original token when legible, otherwise use the better neutral foreground. */
internal fun readableText(requested: Color, backgrounds: List<Color>, minimum: Float = 4.5f): Color {
    if (backgrounds.isEmpty() || backgrounds.all { textContrast(requested, it) >= minimum }) return requested
    return listOf(Color.Black, Color.White).maxByOrNull { fg ->
        backgrounds.minOf { bg -> textContrast(fg, bg) }
    } ?: requested
}

private fun typography(hyper: Boolean) = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = if (hyper) FontWeight.SemiBold else FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = if (hyper) 0.sp else 0.4.sp),
)

/** Whether the app is showing light colours, for the status bar icons. */
@Composable
fun isLightTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.LIGHT -> true
    ThemeMode.SYSTEM -> !isSystemInDarkTheme()
    else -> false
}

@Composable
fun NovaTheme(style: UiStyle, mode: ThemeMode, accent: Accent, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val light = isLightTheme(mode)
    val amoled = mode == ThemeMode.AMOLED
    val hyper = style == UiStyle.HYPEROS
    val base = when {
        hyper && light -> HyperLightPalette
        hyper && amoled -> HyperAmoledPalette
        hyper -> HyperDarkPalette
        light -> NovaLightPalette
        amoled -> AmoledPalette
        else -> NovaDarkPalette
    }
    val dynamic = accent == Accent.MONET && Build.VERSION.SDK_INT >= 31
    val dynScheme = if (dynamic) (if (light) dynamicLightColorScheme(context) else dynamicDarkColorScheme(context)) else null
    val rawPalette = when {
        dynScheme != null -> paletteFrom(dynScheme, base, amoled)
        accent == Accent.XYPER -> xyperPalette(base, amoled)
        accent == Accent.MONET -> base
        hyper && (accent == Accent.HYPER) -> base
        else -> base.copy(accent = accent.primary, accent2 = if (hyper) accent.primary else accent.secondary)
    }
    // Neutral labels must remain readable on page and card backgrounds, including custom Monet.
    val backgrounds = listOf(rawPalette.bgTop, rawPalette.bgBottom, rawPalette.card, rawPalette.cardHigh)
    val palette = rawPalette.copy(
        text = readableText(rawPalette.text, backgrounds),
        textDim = readableText(rawPalette.textDim, backgrounds),
        textFaint = readableText(rawPalette.textFaint, backgrounds),
    )
    val scheme = (dynScheme ?: if (light) lightColorScheme() else darkColorScheme()).copy(
        primary = palette.accent, secondary = palette.accent2, tertiary = palette.cyan,
        background = palette.bgTop, surface = palette.card, surfaceVariant = palette.cardHigh,
        onPrimary = accentInk(palette.accent, palette.accent), onSecondary = accentInk(palette.accent2, palette.accent2), onBackground = palette.text, onSurface = palette.text,
        onSurfaceVariant = palette.textDim, outline = palette.stroke, error = palette.red,
        surfaceContainer = palette.card, surfaceContainerHigh = palette.cardHigh,
        surfaceContainerHighest = palette.cardHigh, surfaceContainerLow = palette.card,
    )
    CompositionLocalProvider(LocalNova provides palette) {
        MaterialTheme(colorScheme = scheme, typography = typography(hyper)) {
            // FullPage/Column are not Material surfaces. Unqualified Text must still inherit
            // a theme-appropriate foreground (otherwise some tools render black on dark).
            CompositionLocalProvider(LocalContentColor provides palette.text, content = content)
        }
    }
}
