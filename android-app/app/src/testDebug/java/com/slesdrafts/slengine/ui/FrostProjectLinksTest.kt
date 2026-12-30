package com.slesdrafts.slengine.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.slesdrafts.slengine.model.OverlayHudState
import com.slesdrafts.slengine.model.SlengineSettings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h860dp-xhdpi")
class FrostProjectLinksTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun attributionAndHelpOpenOnlyTheirExplicitDestinations() {
        val opened = mutableListOf<String>()
        val state = OverlayHudState(settings = SlengineSettings(english = true, reduceMotion = true))
        rule.setContent {
            SlengineTheme(true, "en") {
                MainContent(state, true, null, MainActions(onOpenUrl = { opened += it }), initialTab = Tab.Settings)
            }
        }
        fun find(text: String): SemanticsNodeInteraction {
            rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText(text))
            return rule.onNodeWithText(text).assertIsDisplayed()
        }
        find("Slengine Frost is made by Articuno227.")
        assertEquals(emptyList<String>(), opened) // credit and help are never opened automatically
        find("Report bugs of this app here, not to Slengine.").performClick()
        find("Unofficial fork of Slengine by Slesta.").performClick()
        find("Slengine API by slesdrafts.com.").performClick()
        find("Not working?").performClick()
        find("Copy error report") // copying remains a separate explicit action
        find("Report a Frost bug").performClick()
        assertEquals(listOf(
            "https://github.com/Articuno227/slengine-frost/issues",
            "https://github.com/Slesta21/slengine-ios",
            "https://slesdrafts.com",
            "https://github.com/Articuno227/slengine-frost/issues"
        ), opened)
    }
}
