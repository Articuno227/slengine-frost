package com.slesdrafts.slengine.ui

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h860dp-xhdpi")
class FrostAppearanceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun wallpaper(accent: Color = Color(0xFFFFD6F2)) = darkColorScheme(
        primary = accent,
        background = Color(0xFF19131A),
        surface = Color(0xFF19131A),
        surfaceVariant = Color(0xFF453641)
    )

    private val fixedSurfaces = listOf(FixedFrostSurfaces.Background, FixedFrostSurfaces.Surface,
        FixedFrostSurfaces.SurfaceElevated, FixedFrostSurfaces.FrostDeep)

    private fun FrostChrome.surfaces() = listOf(scheme.background, scheme.surface, scheme.surfaceVariant, deep)

    @Test fun wallpaperPaletteKeepsReadableFrostFallback() {
        val fixed = frostChrome(null)
        assertEquals(SlesColors.Frost, fixed.scheme.primary)
        assertEquals(fixedSurfaces, fixed.surfaces())
        for (invalid in listOf(Color.Unspecified, Color(0xFF101010), Color(0x80FFFFFF))) {
            assertEquals(fixed, frostChrome(wallpaper(invalid)))
        }
        assertEquals(fixed, frostChrome(wallpaper().copy(surfaceVariant = Color.Unspecified)))
        assertEquals(fixed, frostChrome(wallpaper().copy(background = Color(0xFF19131A),
            surface = Color(0xFF19131A), surfaceVariant = Color(0xFF19131A))))
        assertFalse(supportsWallpaperAccent(true, 30))
        assertFalse(supportsWallpaperAccent(false, 35))
        assertTrue(supportsWallpaperAccent(true, 31))
    }

    @Test fun wallpaperPaletteChangesSurfacesAndPreservesTextContrastAndHierarchy() {
        val source = wallpaper()
        val chrome = frostChrome(source)
        assertEquals(source.primary, chrome.scheme.primary)
        assertEquals(source.background, chrome.scheme.background)
        for ((fixed, dynamic) in fixedSurfaces.zip(chrome.surfaces())) {
            assertNotEquals(fixed, dynamic)
        }
        assertTrue(accentContrast(chrome.scheme.primary, chrome.scheme.onPrimary) >= 4.5f)
        val inks = listOf(SlesColors.TextPrimary, SlesColors.TextSecondary, SlesColors.TextMuted,
            SlesColors.Blue, SlesColors.Red, SlesColors.Green, SlesColors.Yellow, SlesColors.Comfort, source.primary)
        for (surface in chrome.surfaces()) {
            assertEquals(1f, surface.alpha, 0f)
            for (ink in inks) assertTrue("contrast $ink on $surface", accentContrast(ink, surface) >= 4.5f)
        }
        assertTrue(accentContrast(chrome.scheme.surfaceVariant, Color.Black) >
            accentContrast(chrome.scheme.surface, Color.Black))
        assertTrue(accentContrast(chrome.scheme.surface, Color.Black) >
            accentContrast(chrome.scheme.background, Color.Black))
    }

    @Test fun settingsTogglePersistsAndRestoresFixedAccent() {
        val prefs = rule.activity.getSharedPreferences("frost_appearance", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        var actualColors = emptyList<Color>()
        var schemeColors = emptyList<Color>()
        rule.setContent {
            SlengineTheme(true, "en", allowWallpaperAccent = true) {
                val colors = listOf(SlesColors.Background, SlesColors.Surface, SlesColors.SurfaceElevated, SlesColors.FrostDeep)
                val scheme = MaterialTheme.colorScheme
                SideEffect {
                    actualColors = colors
                    schemeColors = listOf(scheme.background, scheme.surface, scheme.surfaceVariant)
                }
                Column { WallpaperAccentSetting() }
            }
        }
        val label = "Wallpaper colors (Material You)"
        rule.onNodeWithText(label).assertIsOn().performClick()
        rule.onNodeWithText(label).assertIsOff()
        rule.runOnIdle {
            assertFalse(prefs.getBoolean("wallpaper_accent", true))
            assertEquals(fixedSurfaces, actualColors)
            assertEquals(actualColors.take(3), schemeColors)
        }
        rule.onNodeWithText(label).performClick().assertIsOn()
        rule.runOnIdle {
            assertTrue(prefs.getBoolean("wallpaper_accent", false))
            assertEquals(actualColors.take(3), schemeColors)
            prefs.edit().clear().commit()
        }
    }
}
