package com.slesdrafts.slengine.ui

import android.content.Context
import android.os.Build
import com.slesdrafts.slengine.model.L
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.slesdrafts.slengine.R

/** Static fallback: no wallpaper support, disabled, or an unreadable system palette. */
internal object FixedFrostSurfaces {
    val Background = Color(0xFF07111D)
    val Surface = Color(0xFF0E1C2A)
    val SurfaceElevated = Color(0xFF162838)
    val FrostDeep = Color(0xFF143147)
}

/** The app chrome follows the cached theme; game/team colours keep their semantic meaning. */
object SlesColors {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalFrostChrome.current.scheme.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalFrostChrome.current.scheme.surface
    val SurfaceElevated: Color @Composable @ReadOnlyComposable get() = LocalFrostChrome.current.scheme.surfaceVariant
    val Hairline = Color(0x26A6D5E8)
    val HairlineStrong = Color(0x48A6D5E8)
    val Frost = Color(0xFF81E5F7)
    val FrostDeep: Color @Composable @ReadOnlyComposable get() = LocalFrostChrome.current.deep
    val Blue = Color(0xFF5B9DFF)
    val Red = Color(0xFFFF6B81)
    val Green = Color(0xFF3ECF8E)
    val Yellow = Color(0xFFFFC94D)
    val Comfort = Color(0xFFF9A8D4)
    val TextPrimary = Color(0xFFF0F8FC)
    val TextSecondary = Color(0xFFAAC1D0)
    val TextMuted = Color(0xFF859BAB)
}

val Inter = FontFamily(
    Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_700, FontWeight.Bold),
    Font(R.font.inter_800, FontWeight.ExtraBold)
)

private val DarkScheme = darkColorScheme(
    primary = SlesColors.Frost,
    secondary = SlesColors.TextSecondary,
    background = FixedFrostSurfaces.Background,
    surface = FixedFrostSurfaces.Surface,
    surfaceVariant = FixedFrostSurfaces.SurfaceElevated,
    onPrimary = Color.Black,
    onBackground = SlesColors.TextPrimary,
    onSurface = SlesColors.TextPrimary
)

/** Wallpaper colors affect the Compose app chrome only: game/grade colours and native HUD stay fixed. */
internal data class FrostAppearance(
    val supported: Boolean = false, val wallpaperAccent: Boolean = false,
    val onWallpaperAccent: (Boolean) -> Unit = {}
)

internal val LocalFrostAppearance = staticCompositionLocalOf { FrostAppearance() }

private const val FROST_APPEARANCE_PREFS = "frost_appearance"
private const val WALLPAPER_ACCENT = "wallpaper_accent"

internal fun supportsWallpaperAccent(allowed: Boolean, sdk: Int) = allowed && sdk >= Build.VERSION_CODES.S

/** WCAG contrast guard for an accent used as both text and a filled action background. */
internal fun accentContrast(a: Color, b: Color): Float {
    val first = a.luminance()
    val second = b.luminance()
    return (maxOf(first, second) + .05f) / (minOf(first, second) + .05f)
}

internal data class FrostChrome(val scheme: ColorScheme, val deep: Color)

private val FixedFrostChrome = FrostChrome(DarkScheme, FixedFrostSurfaces.FrostDeep)
private val LocalFrostChrome = staticCompositionLocalOf { FixedFrostChrome }

/** Readability matters even for semantic red/blue reports and muted small text. */
private val AppChromeInks = listOf(
    SlesColors.TextPrimary, SlesColors.TextSecondary, SlesColors.TextMuted,
    SlesColors.Blue, SlesColors.Red, SlesColors.Green, SlesColors.Yellow, SlesColors.Comfort
)

// WCAG for light ink on a dark background: (ink + .05) / (surface + .05) >= 4.5.
private fun maxSurfaceLuminance(inkLuminance: Float) = (inkLuminance + .05f) / 4.5f - .05f
private val MaxFrostSurfaceLuminance = maxSurfaceLuminance(AppChromeInks.minOf { it.luminance() })

private fun Color.isOpaqueColor() = this != Color.Unspecified && alpha == 1f

/** Bound the dark surface tones; retain the wallpaper hue instead of brightening fixed text. */
private fun readableSurface(color: Color, maxLuminance: Float): Color? {
    if (!color.isOpaqueColor()) return null
    var candidate = color
    repeat(8) { step ->
        if (candidate.luminance() <= maxLuminance) return candidate
        if (step < 7) candidate = lerp(candidate, Color.Black, .16f)
    }
    return null
}

/** Construct and validate once per palette/configuration change, never inside rendering. */
internal fun frostChrome(wallpaper: ColorScheme?): FrostChrome {
    val source = wallpaper ?: return FixedFrostChrome
    val accent = source.primary
    if (!accent.isOpaqueColor() || accent.luminance() <= .18f ||
        !source.background.isOpaqueColor() || !source.surface.isOpaqueColor() ||
        !source.surfaceVariant.isOpaqueColor()) return FixedFrostChrome
    val ink = if (accentContrast(accent, Color.Black) >= accentContrast(accent, Color.White)) Color.Black else Color.White
    if (accentContrast(accent, ink) < 4.5f) return FixedFrostChrome

    val maxLuminance = minOf(MaxFrostSurfaceLuminance, maxSurfaceLuminance(accent.luminance()))
    if (maxLuminance <= 0f) return FixedFrostChrome
    // Dark Material You's background and surface can be identical. Tint the raised
    // level towards its neutral surface variant, then interpolate cards between them.
    val background = readableSurface(source.background, maxLuminance) ?: return FixedFrostChrome
    val elevated = readableSurface(lerp(source.surface, source.surfaceVariant, .60f), maxLuminance)
        ?: return FixedFrostChrome
    val surface = readableSurface(lerp(background, elevated, .50f), maxLuminance)
        ?: return FixedFrostChrome
    val deep = readableSurface(lerp(surface, accent, .16f), maxLuminance) ?: return FixedFrostChrome
    if (!(background.luminance() < surface.luminance() && surface.luminance() < elevated.luminance()))
        return FixedFrostChrome

    return FrostChrome(DarkScheme.copy(
        primary = accent, onPrimary = ink,
        background = background, surface = surface, surfaceVariant = elevated,
        onSurfaceVariant = SlesColors.TextSecondary, surfaceTint = accent
    ), deep)
}

private val Base = TextStyle(
    fontFamily = Inter,
    fontWeight = FontWeight.Medium,
    fontSize = 14.sp,
    letterSpacing = 0.sp,
    fontFeatureSettings = "tnum",
    platformStyle = PlatformTextStyle(includeFontPadding = false)
)

val LocalEnglish = staticCompositionLocalOf { false }

/** Changing it rebuilds every text on the screen. */
val LocalLang = staticCompositionLocalOf { "de" }

/** German / English text. */
@Composable
fun t(de: String, en: String): String { LocalLang.current; return if (LocalEnglish.current) L(en) else de }

@Composable
fun SlengineTheme(
    english: Boolean = false, lang: String = if (english) "en" else "de",
    allowWallpaperAccent: Boolean = false, content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val supported = supportsWallpaperAccent(allowWallpaperAccent, Build.VERSION.SDK_INT)
    val prefs = remember(context, supported) {
        if (supported) context.getSharedPreferences(FROST_APPEARANCE_PREFS, Context.MODE_PRIVATE) else null
    }
    var wallpaper by remember(prefs) { mutableStateOf(prefs?.getBoolean(WALLPAPER_ACCENT, true) ?: false) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == WALLPAPER_ACCENT) wallpaper = p.getBoolean(WALLPAPER_ACCENT, true)
        }
        prefs?.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs?.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    // Recomputed only for a configuration/palette preference change, never for draft frames.
    val chrome = remember(context, config, supported, wallpaper) {
        val palette = if (supported && wallpaper && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            runCatching { dynamicDarkColorScheme(context) }.getOrNull() else null
        frostChrome(palette)
    }
    val appearance = remember(supported, wallpaper, prefs) {
        FrostAppearance(supported, wallpaper) { selected ->
            if (supported && selected != wallpaper) {
                wallpaper = selected
                prefs?.edit()?.putBoolean(WALLPAPER_ACCENT, selected)?.apply()
            }
        }
    }
    CompositionLocalProvider(
        LocalEnglish provides english, LocalLang provides lang, LocalContentColor provides SlesColors.TextPrimary,
        LocalLayoutDirection provides if (lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalFrostAppearance provides appearance, LocalFrostChrome provides chrome
    ) {
        MaterialTheme(colorScheme = chrome.scheme, typography = Typography(bodyLarge = Base, bodyMedium = Base, labelLarge = Base), content = content)
    }
}

/** On the Arabic pages (right to left) "+2.1" would turn into "2.1+": the invisible marks keep the sign in front. */
internal fun signFirst(number: String) = if (com.slesdrafts.slengine.model.SlesLang.current == "ar") "\u200E$number\u200E" else number

internal fun shownPoints(value: Double, english: Boolean) = signFirst(com.slesdrafts.slengine.model.formatPoints(value, english))
