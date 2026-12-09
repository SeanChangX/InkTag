package app.inktag.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Accent presets, Telegram-style. The default red (#DE272C) is the brand red of the author's packman/QBIT projects. */
enum class Accent(val color: Long, val dark: Long) {
    Red(0xFFDE272C, 0xFFE5383D),
    Sunset(0xFFFF6600, 0xFFFF8A3D),
    Amber(0xFFE6A100, 0xFFFFC233),
    Emerald(0xFF0E9F6E, 0xFF34D399),
    Teal(0xFF0D9488, 0xFF2DD4BF),
    Ocean(0xFF2563EB, 0xFF60A5FA),
    Violet(0xFF7C3AED, 0xFFA78BFA),
    Pink(0xFFDB2777, 0xFFF472B6),
    Graphite(0xFF3F3F46, 0xFFD4D4D8),
}

enum class ThemeMode { System, Light, Dark }

/** Appearance settings, observable from Compose and persisted in SharedPreferences. */
object Appearance {
    var accent by mutableStateOf(Accent.Red)
    var mode by mutableStateOf(ThemeMode.System)
    var dynamicColor by mutableStateOf(false)
    /** A colour entered by the user; used instead of [accent] while [useCustom] is on. */
    var custom by mutableStateOf<Long?>(null)
    var useCustom by mutableStateOf(false)

    /** The colour the user picked (preset or custom), before contrast adjustment. */
    val base: Long get() = custom?.takeIf { useCustom } ?: accent.color

    private fun sp(ctx: Context) = ctx.getSharedPreferences("inktag", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        val p = sp(ctx)
        accent = runCatching { Accent.valueOf(p.getString("accent", null)!!) }.getOrDefault(Accent.Red)
        mode = runCatching { ThemeMode.valueOf(p.getString("themeMode", null)!!) }.getOrDefault(ThemeMode.System)
        dynamicColor = p.getBoolean("dynamicColor", false)
        custom = if (p.contains("customColor")) p.getLong("customColor", 0L) else null
        useCustom = p.getBoolean("useCustom", false) && custom != null
    }

    fun save(ctx: Context) {
        sp(ctx).edit().putString("accent", accent.name).putString("themeMode", mode.name).putBoolean("dynamicColor", dynamicColor)
            .putBoolean("useCustom", useCustom).apply { custom?.let { putLong("customColor", it) } }.apply()
    }
}

private val OnDark = Color(0xFF0B0B0C)

/** WCAG contrast ratio between two colours. */
fun contrast(a: Color, b: Color): Float {
    val l1 = a.luminance(); val l2 = b.luminance()
    return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
}

/** Text/icon colour for content on [c]: whichever of white or near-black reads better. */
fun onColor(c: Color): Color = if (contrast(c, Color.White) >= contrast(c, OnDark)) Color.White else OnDark

/**
 * Nudges an accent darker (light theme) or lighter (dark theme) in small HSL steps until it
 * reaches [target] contrast against [bg] and its own on-colour. Brand colours that already pass
 * are returned unchanged.
 */
private fun accessible(accent: Color, bg: Color, darken: Boolean, target: Float = 4.5f): Color {
    var c = accent
    repeat(40) {
        if (contrast(c, bg) >= target && contrast(c, onColor(c)) >= target) return c
        val hsl = FloatArray(3); androidx.core.graphics.ColorUtils.colorToHSL(c.toArgb(), hsl)
        hsl[2] = (hsl[2] + if (darken) -0.015f else 0.015f).coerceIn(0f, 1f)
        c = Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
    }
    return c
}

private fun lightScheme(accent: Color): ColorScheme {
    val bg = Color(0xFFF5F5F7)
    return lightColorScheme(
        primary = accent, onPrimary = onColor(accent),
        primaryContainer = accent.copy(alpha = 0.14f).compositeOver(Color.White), onPrimaryContainer = accent.copy(alpha = 0.9f).compositeOver(Color.Black),
        secondary = Color(0xFF52525B), onSecondary = Color.White,
        secondaryContainer = Color(0xFFEDEDEF), onSecondaryContainer = Color(0xFF18181B),
        tertiary = Color(0xFF52525B), onTertiary = Color.White,
        tertiaryContainer = Color(0xFFEDEDEF), onTertiaryContainer = Color(0xFF18181B),
        background = bg, onBackground = Color(0xFF111111),
        surface = bg, onSurface = Color(0xFF111111),
        surfaceVariant = Color(0xFFE8E8ED), onSurfaceVariant = Color(0xFF6E6E73),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF1F1F3),
        surfaceContainer = Color(0xFFECECEF),
        surfaceContainerHigh = Color(0xFFE7E7EA),
        surfaceContainerHighest = Color(0xFFE0E0E4),
        outline = Color(0xFF8B8B93), outlineVariant = Color(0xFFD9D9DE),
        error = Color(0xFFB3261E), errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF410E0B),
    )
}

/** Dark neutrals follow packman: bg #050505, surface #151517, elevated #2C2C2E, text #F5F5F7 / #A1A1A6. */
private fun darkScheme(accent: Color): ColorScheme = darkColorScheme(
    primary = accent, onPrimary = onColor(accent),
    primaryContainer = accent.copy(alpha = 0.22f).compositeOver(Color(0xFF151517)), onPrimaryContainer = Color(0xFFF5F5F7),
    secondary = Color(0xFFA1A1A6), onSecondary = Color(0xFF050505),
    secondaryContainer = Color(0xFF2C2C2E), onSecondaryContainer = Color(0xFFF5F5F7),
    tertiary = Color(0xFFA1A1A6), onTertiary = Color(0xFF050505),
    tertiaryContainer = Color(0xFF2C2C2E), onTertiaryContainer = Color(0xFFF5F5F7),
    background = Color(0xFF050505), onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF050505), onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF2C2C2E), onSurfaceVariant = Color(0xFFA1A1A6),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF1A1A1C),
    surfaceContainer = Color(0xFF1C1C1E),
    surfaceContainerHigh = Color(0xFF242426),
    surfaceContainerHighest = Color(0xFF2E2E30),
    outline = Color(0xFF737373), outlineVariant = Color(0xFF38383A),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410), errorContainer = Color(0xFF8C1D18), onErrorContainer = Color(0xFFF9DEDC),
)

private val Base = Typography()
/**
 * Compose's two presets: [Heading] balances short titles (no lone last word or character);
 * [Paragraph] fills body lines and only avoids very short last lines, so supporting text stays
 * on as few lines as it needs.
 */
private val Balanced = androidx.compose.ui.text.style.LineBreak.Heading
private val Body = androidx.compose.ui.text.style.LineBreak.Paragraph
private val AppTypography = Typography(
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, lineBreak = Balanced),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp, lineBreak = Balanced),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, lineBreak = Balanced),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.SemiBold, lineBreak = Balanced),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold, lineBreak = Balanced),
    bodyLarge = Base.bodyLarge.copy(lineBreak = Body),
    bodyMedium = Base.bodyMedium.copy(lineBreak = Body),
    bodySmall = Base.bodySmall.copy(lineBreak = Body),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun isAppInDarkTheme(): Boolean = when (Appearance.mode) {
    ThemeMode.System -> isSystemInDarkTheme()
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

@Composable
fun InkTagTheme(content: @Composable () -> Unit) {
    val dark = isAppInDarkTheme()
    val ctx = LocalContext.current
    val a = Appearance.accent
    val scheme = when {
        Appearance.dynamicColor && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkScheme(accessible(Color(if (Appearance.useCustom) Appearance.base else a.dark), Color(0xFF050505), darken = false))
        else -> lightScheme(accessible(Color(Appearance.base), Color(0xFFF5F5F7), darken = true))
    }
    MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes, content = content)
}

val MonoNumber = TextStyle(fontFeatureSettings = "tnum")
