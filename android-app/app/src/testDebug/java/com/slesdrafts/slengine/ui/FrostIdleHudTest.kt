package com.slesdrafts.slengine.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.Rect
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import coil.map.Mapper
import com.slesdrafts.slengine.engine.QuickTeam
import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.OverlayHudState
import com.slesdrafts.slengine.model.OverlayStyle
import com.slesdrafts.slengine.model.PickRecommendation
import com.slesdrafts.slengine.engine.adviceRequestKey
import com.slesdrafts.slengine.model.SlengineEvaluation
import com.slesdrafts.slengine.model.SlengineSettings
import com.slesdrafts.slengine.model.TeamColor
import com.slesdrafts.slengine.service.CaptureWatch
import com.slesdrafts.slengine.service.FloatingHudView
import com.slesdrafts.slengine.service.HudNotice
import com.slesdrafts.slengine.service.OverlayPlacement
import com.slesdrafts.slengine.service.frostCanIdle
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w865dp-h399dp-land-xhdpi")
class FrostIdleHudTest {
    private val idle = OverlayHudState(isLiveActive = true,
        settings = SlengineSettings(overlayStyle = OverlayStyle.FROST, english = true, reduceMotion = true, tapThrough = false))
    private val board = DraftSnapshot("BELLESROCK", "Belle's Rock", "KNOCKOUT", DraftPhase.BAN,
        TeamColor.BLUE, emptyList(), emptyList(), emptyList())
    private val requests = mutableListOf<Pair<Int, Int>>()

    @Before fun noNetwork() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("slengine_hud", 0).edit().clear().commit()
        Coil.setImageLoader(ImageLoader.Builder(app).allowHardware(false)
            .dispatcher(Dispatchers.Unconfined).interceptorDispatcher(Dispatchers.Unconfined).components {
                add(Mapper<String, File> { url, _ -> if (url.startsWith("http")) File("/not-a-test-image") else null })
            }.build())
    }

    private fun hud(s: OverlayHudState = idle, onTapThrough: () -> Unit = {}): FloatingHudView =
        FloatingHudView(Robolectric.setupActivity(ComponentActivity::class.java),
            { _, _ -> }, { w, h -> requests.add(w to h) }, {}, {}, {}, {}, onToggleTapThrough = onTapThrough).also {
            it.previewScreen = Point(1730, 798)
            it.updateState(s)
        }

    private fun draw(v: FloatingHudView): Bitmap {
        val (w, h) = v.desiredSizePx()
        assertEquals(Rect(0, 0, w, h), v.parts().single())
        v.layout(0, 0, w, h)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    }

    @Test fun onlyRealLiveWaitingIsCompact() {
        assertTrue(frostCanIdle(idle))
        assertTrue(frostCanIdle(idle.copy(isEvaluating = true, evaluationError = "previous request")))
        assertFalse(frostCanIdle(idle.copy(isLiveActive = false)))
        assertFalse(frostCanIdle(idle.copy(settings = idle.settings.copy(overlayStyle = OverlayStyle.PIP))))
        assertFalse(frostCanIdle(idle.copy(readingMap = true)))
        assertFalse(frostCanIdle(idle.copy(mapUnreadable = true)))
        assertFalse(frostCanIdle(idle.copy(snapshot = board)))
        assertFalse(frostCanIdle(idle.copy(snapshot = board.copy(phase = DraftPhase.PICK))))
        assertFalse(frostCanIdle(idle.copy(snapshot = board.copy(phase = DraftPhase.FINISHED))))
        val next = board.copy(phase = DraftPhase.PICK)
        assertFalse(frostCanIdle(idle.copy(quickTeam = QuickTeam(next.changeSignature, next, listOf("MAX")))))
        assertFalse(frostCanIdle(idle.copy(notice = HudNotice(HudNotice.Kind.MAP))))
        assertFalse(frostCanIdle(idle.copy(captureProblem = CaptureWatch.Problem.BLACK)))
    }

    @Test fun realWindowExpandsBeforeEvaluationAndNeverOscillatesForServerUpdates() {
        val v = hud()
        val compact = draw(v)
        assertEquals(192f to 48f, v.styles.size())
        assertTrue(compact.getPixel(compact.width / 2, compact.height / 2) != 0)
        val compactSize = v.desiredSizePx()
        assertEquals(compactSize, requests.last())
        val beforeWaitingUpdates = requests.size
        val stale = SlengineEvaluation(board.mapKey, .5, .7, TeamColor.BLUE, emptyList(), emptyList())
        v.updateState(idle.copy(isEvaluating = true))
        v.updateState(idle.copy(evaluation = stale, evaluationError = "previous request"))
        assertEquals(compactSize, v.desiredSizePx())
        assertEquals(beforeWaitingUpdates, requests.size)

        v.updateState(idle.copy(readingMap = true))
        val expanded = draw(v)
        assertEquals(326f to 168f, v.styles.size())
        val oldAreaAtSameScale = expanded.width * expanded.width / 326.0 * 200.0
        assertTrue(expanded.width.toLong() * expanded.height <= oldAreaAtSameScale * .85)
        assertTrue(expanded.width > compact.width && expanded.height > 3 * compact.height)
        assertTrue("Real WindowManager area, not just the drawing, must shrink while idle",
            compact.width.toLong() * compact.height * 4 < expanded.width.toLong() * expanded.height)
        val fullSize = v.desiredSizePx()
        assertEquals(fullSize, requests.last())
        val beforeActiveUpdates = requests.size
        val picking = idle.copy(snapshot = board.copy(phase = DraftPhase.PICK), isEvaluating = true)
        v.updateState(picking)
        v.updateState(picking.copy(evaluationError = "late server"))
        v.updateState(picking.copy(evaluation = stale, isEvaluating = false))
        v.updateState(picking.copy(snapshot = board.copy(phase = DraftPhase.FINISHED)))
        assertEquals(fullSize, v.desiredSizePx())
        assertEquals(beforeActiveUpdates, requests.size)
        draw(v) // held result remains available during play; no hide-in-match option
        v.updateState(idle)
        assertEquals(compactSize, v.desiredSizePx())
        assertEquals(compactSize, requests.last())
        draw(v)
    }

    @Test fun frostRanksKeepTheirOwnReasonsAndNeverBorrowOne() {
        val picking = board.copy(phase = DraftPhase.PICK,
            bluePicks = listOf("MANDY", "MAX"), redPicks = listOf("BERRY", "RICO"), myBlueSlot = 2)
        val state = idle.copy(snapshot = picking, strictLiveAdvice = true)
        val response = SlengineEvaluation(picking.mapKey, .50, .8, picking.currentTurnTeam,
            listOf(
                PickRecommendation("CHUCK", "Chuck", .56, reasons = listOf("Strong on this map")),
                PickRecommendation("LOU", "Lou", .54, reasons = listOf("Fits the team")),
                PickRecommendation("COLT", "Colt", .52, reasons = emptyList())
            ), emptyList(), requestKey = adviceRequestKey(state, picking))
        val view = hud(state.copy(evaluation = response))
        assertEquals(listOf("CHUCK", "LOU", "COLT"), view.styles.model().moves.map { it.key })
        assertEquals(listOf("Strong on this map", "Fits the team", ""), view.styles.model().moves.map { it.reason })
        draw(view) // real renderer, using local fixtures and no live API
    }

    @Test fun compactIndicatorOpensMenuAndRespectsManualEdgeStash() {
        val v = hud()
        val compactSize = v.desiredSizePx()
        val b = draw(v)
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, a, b.width / 2f, b.height / 2f, 0)
            try { assertTrue(v.dispatchTouchEvent(event)) } finally { event.recycle() }
        }
        assertTrue(v.styles.menuOpen)
        assertTrue(v.desiredSizePx().second > compactSize.second)
        val fullSize = v.desiredSizePx()
        draw(v)
        v.updateState(idle.copy(readingMap = true))
        assertEquals(fullSize, v.desiredSizePx())
        v.styles.setMenu(false)
        assertEquals(fullSize, v.desiredSizePx())
        v.updateState(idle)
        assertEquals(compactSize, v.desiredSizePx())
        v.setMinimized(true)
        val manualSize = v.desiredSizePx()
        v.updateState(idle.copy(snapshot = board))
        assertTrue(v.isMinimized)
        assertEquals(manualSize, v.desiredSizePx())
        v.setMinimized(false)
        assertEquals(fullSize, v.desiredSizePx())
        draw(v)
    }

    @Test fun tapThroughLockRemainsInCompactWindow() {
        val fresh = SlengineSettings(overlayStyle = OverlayStyle.FROST, english = true, reduceMotion = true)
        assertTrue(fresh.tapThrough)
        val v = hud(idle.copy(settings = fresh))
        assertTrue(v.locked)
        draw(v)
        assertTrue(v.parts().single().contains(v.lockSpot))
        v.updateState(idle.copy(readingMap = true, settings = idle.settings.copy(tapThrough = true)))
        draw(v)
        assertTrue(v.parts().single().contains(v.lockSpot))
        v.updateState(idle.copy(settings = idle.settings.copy(tapThrough = true)))
        draw(v)
        assertTrue(v.parts().single().contains(v.lockSpot))
        for (scale in listOf(.6f, .9f, 1.2f)) {
            v.setScale(scale)
            v.updateState(idle.copy(readingMap = true, settings = idle.settings.copy(tapThrough = true)))
            draw(v)
            assertTrue("Lock inside active HUD at $scale", v.parts().single().contains(v.lockSpot))
            assertEquals("Retain target width at $scale", 52, v.lockSpot.width())
            v.updateState(idle.copy(settings = idle.settings.copy(tapThrough = true)))
            draw(v)
            assertTrue("Lock inside idle HUD at $scale", v.parts().single().contains(v.lockSpot))
            assertEquals("Retain target width at $scale", 52, v.lockSpot.width())
        }
    }

    @Test fun restoredMenuLockRemainsActionableInCompactFrost() {
        var toggles = 0
        val active = idle.copy(snapshot = board)
        val v = hud(active) { toggles++ }
        v.styles.setMenu(true)
        val menu = draw(v)
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, menu.width * 1.5f / 4f, menu.height / 2f, 0)
            try { assertTrue(v.dispatchTouchEvent(event)) } finally { event.recycle() }
        }
        assertEquals(1, toggles)
        assertFalse(v.styles.menuOpen)
        v.updateState(active.copy(settings = active.settings.copy(tapThrough = true)))
        draw(v)
        assertTrue(v.parts().single().contains(v.lockSpot))
    }

    @Test fun compactIdleUsesTheSameTransparencyWithoutFadingText() {
        val v = hud(idle.copy(settings = idle.settings.copy(glass = 0)))
        val opaque = draw(v)
        v.updateState(idle.copy(settings = idle.settings.copy(glass = SlengineSettings.MAX_GLASS)))
        val transparent = draw(v)
        assertEquals(opaque.width to opaque.height, transparent.width to transparent.height)
        val ink = 0xff07111d.toInt()
        val captionColor = 0xfffafafa.toInt()
        var background = 0
        var caption = 0
        for (y in 4 until opaque.height - 4) for (x in 4 until opaque.width - 4) {
            val original = opaque.getPixel(x, y)
            if (original == ink) {
                assertTrue(kotlin.math.abs((transparent.getPixel(x, y) ushr 24) - 153) <= 1)
                background++
            } else if (original == captionColor) {
                assertEquals(captionColor, transparent.getPixel(x, y))
                caption++
            }
        }
        assertTrue(background > 100)
        assertTrue(caption > 5)
    }

    @Test fun tapThroughUsesOneLayerOfTransparency() {
        val v = hud(idle.copy(settings = idle.settings.copy(glass = 40, tapThrough = true, tapFade = 40)))
        assertTrue(v.locked)
        assertEquals(0, v.effectiveGlass)
        val locked = draw(v)
        v.updateState(idle.copy(settings = idle.settings.copy(glass = 0, tapThrough = false)))
        val opaque = draw(v)
        val ink = 0xff07111d.toInt()
        var areas = 0
        for (y in 4 until opaque.height - 4) for (x in 4 until opaque.width * 2 / 3) {
            if (opaque.getPixel(x, y) == ink) {
                assertEquals(ink, locked.getPixel(x, y))
                areas++
            }
        }
        assertTrue(areas > 100)
    }

    @Test fun normalizedResizeDoesNotChooseOppositeEdge() {
        val screen = 1000
        val small = 192
        val large = 326
        fun expand(x: Int) = OverlayPlacement.resizedPosition(x, small, large, screen)
        fun shrink(x: Int) = OverlayPlacement.resizedPosition(x, large, small, screen)
        assertEquals(0, expand(0))
        assertEquals(screen - large, expand(screen - small))
        for (x in 0..screen-small) {
            val y = expand(x)
            assertTrue(y in 0..screen-large)
            assertTrue(abs(shrink(y) - x) <= 1)
            assertEquals(y, expand(shrink(y)))
        }
    }
}
