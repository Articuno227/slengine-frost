package com.slesdrafts.slengine.service

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.Rect
import androidx.activity.ComponentActivity
import com.slesdrafts.slengine.model.OverlayHudState
import com.slesdrafts.slengine.model.OverlayStyle
import com.slesdrafts.slengine.model.SlengineSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w865dp-h399dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HudGeometryTest {
    @Test fun styledPartsKeepTheFormerPixelRoundingAcrossScreenAndScaleChanges() {
        val activity = Robolectric.setupActivity(ComponentActivity::class.java)
        val view = FloatingHudView(activity, { _, _ -> }, { _, _ -> }, {}, {}, {}, {})
        val density = view.resources.displayMetrics.density
        for (style in OverlayStyle.entries.filter { it != OverlayStyle.KLASSISCH }) {
            view.updateState(OverlayHudState(isLiveActive = true,
                settings = SlengineSettings(overlayStyle = style, reduceMotion = true)))
            for (screen in listOf(Point(1730, 798), Point(960, 540))) {
                view.previewScreen = screen
                for (scale in listOf(.9f, 1.2f)) {
                    view.previewScale(scale)
                    val (dw, dh) = view.styles.size()
                    val k = if (view.wholeScreen) density * view.scale else
                        min(density * view.scale, min(screen.x * .94f / dw, screen.y * .86f / dh))
                    val (w, h) = if (view.wholeScreen) screen.x to screen.y else
                        (dw * k).toInt() to (dh * k).toInt()
                    val expected = view.styles.parts(w / k, h / k).map {
                        Rect((it.left * k).toInt(), (it.top * k).toInt(),
                            min(w, Math.ceil((it.right * k).toDouble()).toInt()),
                            min(h, Math.ceil((it.bottom * k).toDouble()).toInt()))
                    }
                    assertEquals("$style size", w to h, view.desiredSizePx())
                    val parts = view.parts()
                    assertEquals("$style rectangles", expected, parts)
                    assertTrue(parts.isNotEmpty())
                    // Real entry point for each clipped part, not a separate mock layout.
                    for ((i, r) in parts.withIndex()) {
                        assertTrue("$style $r", r.width() > 0 && r.height() > 0)
                        val window = if (i == 0) view else HudPart(view, i)
                        window.layout(0, 0, r.width(), r.height())
                        val bitmap = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
                        try { window.draw(Canvas(bitmap)) } finally { bitmap.recycle() }
                    }
                }
            }
        }
    }
}
