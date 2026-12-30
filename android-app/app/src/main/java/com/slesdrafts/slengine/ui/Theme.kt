package com.slesdrafts.slengine.ui

import com.slesdrafts.slengine.model.L
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.slesdrafts.slengine.R

/** Frost chrome uses cool navy and ice. Match/team colours keep their semantic meaning. */
object SlesColors {
    val Background = Color(0xFF07111D)
    val Surface = Color(0xFF0E1C2A)
    val SurfaceElevated = Color(0xFF162838)
    val Hairline = Color(0x26A6D5E8)
    val HairlineStrong = Color(0x48A6D5E8)
    val Frost = Color(0xFF81E5F7)
    val FrostDeep = Color(0xFF143147)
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
    background = SlesColors.Background,
    surface = SlesColors.Surface,
    surfaceVariant = SlesColors.SurfaceElevated,
    onPrimary = Color.Black,
    onBackground = SlesColors.TextPrimary,
    onSurface = SlesColors.TextPrimary
)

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
fun SlengineTheme(english: Boolean = false, lang: String = if (english) "en" else "de", content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalEnglish provides english, LocalLang provides lang, LocalContentColor provides SlesColors.TextPrimary,
        LocalLayoutDirection provides if (lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        MaterialTheme(colorScheme = DarkScheme, typography = Typography(bodyLarge = Base, bodyMedium = Base, labelLarge = Base), content = content)
    }
}

/** On the Arabic pages (right to left) "+2.1" would turn into "2.1+": the invisible marks keep the sign in front. */
internal fun signFirst(number: String) = if (com.slesdrafts.slengine.model.SlesLang.current == "ar") "\u200E$number\u200E" else number

internal fun shownPoints(value: Double, english: Boolean) = signFirst(com.slesdrafts.slengine.model.formatPoints(value, english))
