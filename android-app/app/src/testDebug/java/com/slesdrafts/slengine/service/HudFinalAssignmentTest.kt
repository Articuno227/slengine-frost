package com.slesdrafts.slengine.service

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import coil.map.Mapper
import com.slesdrafts.slengine.engine.BuildAdvice
import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.OverlayHudState
import com.slesdrafts.slengine.model.OverlayStyle
import com.slesdrafts.slengine.model.SlengineSettings
import com.slesdrafts.slengine.model.TeamColor
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HudFinalAssignmentTest {
    @Before fun noNetwork() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        BuildAdvice.load(File("src/main/assets/builds.json").readText())
        Coil.setImageLoader(ImageLoader.Builder(app).allowHardware(false)
            .dispatcher(Dispatchers.Unconfined).interceptorDispatcher(Dispatchers.Unconfined).components {
                add(Mapper<String, File> { url, _ -> if (url.startsWith("http")) File("/no-network-image") else null })
            }.build())
    }

    @Test fun frostStartsAtNinetyButPreservesSavedOneHundred() {
        val view = FloatingHudView(Robolectric.setupActivity(ComponentActivity::class.java),
            { _, _ -> }, { _, _ -> }, {}, {}, {}, {})
        val look = OverlayStyle.FROST
        val state = OverlayHudState(settings = SlengineSettings(overlayStyle = look))
        view.prefs.edit().remove(look.scaleKey).commit()
        view.updateState(state)
        assertEquals(.9f, view.scale, .001f)
        assertEquals(90, look.percentOf(view.scale))
        view.setScale(1f)
        view.updateState(state.copy(settings = state.settings.copy(overlayStyle = OverlayStyle.KLASSISCH)))
        view.updateState(state)
        assertEquals(1f, view.scale, .001f)
        assertEquals(100, look.percentOf(view.scale))
        // The explicit Reset menu uses initialScale, not the 100% slider reference.
        view.setScale(look.initialScale)
        assertEquals(.9f, view.prefs.getFloat(look.scaleKey, 0f), .001f)
    }

    @Test fun sameEvaluatedRosterUpdatesAndHidesPersonalBuildAsAssignmentChanges() {
        val view = FloatingHudView(Robolectric.setupActivity(ComponentActivity::class.java),
            { _, _ -> }, { _, _ -> }, {}, {}, {}, {})
        val blue = listOf("SURGE", "LOU", "MAX")
        val board = DraftSnapshot("HIDEOUT", "Hideout", "BOUNTY", DraftPhase.FINISHED, TeamColor.BLUE,
            blue, listOf("EMZ", "MOE", "SPIKE"), emptyList(), myBlueSlot = 0, finalBlueSlots = blue)
        val state = OverlayHudState(isLiveActive = true, snapshot = board,
            settings = SlengineSettings(overlayStyle = OverlayStyle.FROST, showBuild = true))
        // No server grading is needed to choose a local build for the confirmed own brawler.
        view.updateState(state)
        assertEquals("SURGE", view.ownBuild()?.first)
        view.updateState(state.copy(snapshot = board.copy(myBlueSlot = 1, finalBlueSlots = listOf(null, null, null))))
        assertNull(view.ownBuild())
        view.updateState(state.copy(snapshot = board.copy(myBlueSlot = 1, finalBlueSlots = listOf("MAX", "LOU", "SURGE"))))
        assertEquals("LOU", view.ownBuild()?.first)
        view.updateState(state.copy(snapshot = board.copy(myBlueSlot = null, finalBlueSlots = listOf("MAX", "LOU", "SURGE"))))
        assertNull(view.ownBuild())
    }
}
