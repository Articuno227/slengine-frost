package com.slesdrafts.slengine.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
class PermissionSetupScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun setupOnlyOpensRequestedActionAndRefreshesStatusWithoutReprompt() {
        var status by mutableStateOf(PermissionSetupState(runtimeNotifications = true))
        val calls = mutableListOf<String>()
        rule.setContent {
            SlengineTheme(true, "en") {
                PermissionSetupContent(status, null, { calls += "info:$it" },
                    { calls += "overlay" }, { calls += "notification" }, { calls += "finish" })
            }
        }
        assertEquals(emptyList<String>(), calls) // composing the menu does not send Android anywhere
        rule.onNodeWithText("Open app info, then notifications").performScrollTo().performClick()
        assertEquals(listOf("info:true"), calls)
        // Simulates returning after an explicit notification choice. No new callback comes from recomposition.
        rule.runOnIdle { status = status.copy(notificationsAsked = true) }
        rule.onNodeWithText("Open app info, then notifications").assertDoesNotExist()
        assertEquals(listOf("info:true"), calls)
        rule.onNodeWithText("Open app info").performScrollTo().performClick()
        rule.onNodeWithText("Allow overlay").performScrollTo().performClick()
        rule.onNodeWithText("Open notification settings").performScrollTo().performClick()
        assertEquals(listOf("info:true", "info:false", "overlay", "notification"), calls)
        rule.runOnIdle { status = status.copy(overlayAllowed = true, notificationsAllowed = true) }
        rule.onNodeWithText("Allow overlay").assertDoesNotExist()
        rule.onNodeWithText("Open notification settings").assertDoesNotExist()
        rule.onNodeWithText("Continue").assertIsDisplayed().performClick()
        assertEquals(listOf("info:true", "info:false", "overlay", "notification", "finish"), calls)
    }

    @Test @Config(qualifiers = "w320dp-h480dp-xhdpi")
    fun skipRemainsReachableWithLargeTextAndOlderAndroidHasNoRuntimePrompt() {
        var skips = 0
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                SlengineTheme(true, "en") {
                    PermissionSetupContent(PermissionSetupState(runtimeNotifications = false), null,
                        {}, {}, {}, { skips++ })
                }
            }
        }
        rule.onNodeWithText("Allow notifications").assertDoesNotExist()
        rule.onNodeWithText("Open app info, then notifications").assertDoesNotExist()
        rule.onNodeWithText("Skip for now").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, skips)
    }

    @Test fun missingOverlayRemainsActionableAfterSkipAndNoCaptureStartsFromSetupEntry() {
        var opened = 0
        var capture = 0
        var overlay by mutableStateOf(false)
        val state = OverlayHudState(settings = SlengineSettings(english = true, reduceMotion = true))
        rule.setContent {
            SlengineTheme(true, "en") {
                MainContent(state, overlay, null, MainActions(
                    onPermissionsSetup = { opened++ },
                    onStartLive = { capture++ }),
                    notificationPermissionPending = true)
            }
        }
        rule.onNodeWithText("Permissions setup").assertIsDisplayed().performClick()
        assertEquals(1, opened)
        rule.onNodeWithText("Start live").performScrollTo().performClick()
        assertEquals(2, opened)
        assertEquals(0, capture)
        rule.runOnIdle { overlay = true }
        rule.onNodeWithText("Allowed").assertIsDisplayed()
        rule.onNodeWithText("Start live").performScrollTo().performClick()
        assertEquals(1, capture)
        rule.runOnIdle { overlay = false }
        rule.onNodeWithText("Not allowed").assertIsDisplayed()
        rule.onNodeWithText("Permissions setup").performScrollTo().performClick()
        assertEquals(3, opened)
    }

    @Test fun optionalNotificationsDoNotBlockContinueWhenOverlayGranted() {
        var completed = 0
        rule.setContent {
            SlengineTheme(true, "en") {
                PermissionSetupContent(PermissionSetupState(overlayAllowed = true, runtimeNotifications = true), null,
                    {}, {}, {}, { completed++ })
            }
        }
        rule.onNodeWithText("Continue").assertIsDisplayed().performClick()
        assertEquals(1, completed)
    }

    @Test fun permissionsSetupCanBeReopenedFromGeneralSettings() {
        var opened = 0
        val state = OverlayHudState(settings = SlengineSettings(english = true, reduceMotion = true))
        rule.setContent {
            SlengineTheme(true, "en") {
                MainContent(state, true, null, MainActions(onPermissionsSetup = { opened++ }), initialTab = Tab.Settings)
            }
        }
        rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText("Permissions setup"))
        rule.onNodeWithText("Permissions setup").performClick()
        assertEquals(1, opened)
    }
}
