package com.slesdrafts.slengine.service

import android.app.Application
import android.graphics.Paint
import android.graphics.Typeface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HudTextFitTest {
    private fun original(p: Paint, s: String, size: Float, face: Typeface, room: Float, low: Float): HudTextFit.Fit {
        p.typeface = face
        p.textSize = size
        p.letterSpacing = if (size >= 20f) -.045f else -.015f
        var t = s
        while (p.measureText(t) > room && p.textSize > size * low) p.textSize -= .25f
        if (p.measureText(t) > room) {
            while (t.length > 1 && p.measureText("$t…") > room) t = t.dropLast(1)
            t = t.trimEnd() + "…"
        }
        return HudTextFit.Fit(t, p.textSize, p.measureText(t))
    }

    @Test fun cachedAndUncachedTextAreExactlyThePriorFit() {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { fontFeatureSettings = "tnum" }
        val reference = Paint(paint)
        val fits = HudTextFit(paint)
        val faces = listOf(Typeface.DEFAULT, Typeface.DEFAULT_BOLD)
        for (face in faces) for (text in listOf("25%", "Team plan · NOW: Support", "Команда: підтримка", "日本語のチーム", "Loooong text ")) {
            for (size in listOf(12f, 20f, 28f)) for (room in listOf(17f, 80f, 300f)) {
                val low = .72f
                val expected = original(reference, text, size, face, room, low)
                val actual = fits.fit(text, size, face, room, low)
                assertEquals(expected, actual)
                // Intervening width()/text operations replace size, font and spacing.
                paint.textSize = 1f
                paint.typeface = Typeface.MONOSPACE
                paint.letterSpacing = .3f
                assertSame(actual, fits.fit(text, size, face, room, low))
                assertEquals(expected.size, paint.textSize, 0f)
                assertEquals(expected.width, paint.measureText(expected.text), 0f)
            }
        }
    }

    @Test fun narrowerSlotsAndNewMinimumCannotReuseOldFit() {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val fits = HudTextFit(paint)
        val label = "Several very long words"
        val face = Typeface.DEFAULT_BOLD
        val old = fits.fit(label, 24f, face, 350f, .72f)
        val changed = fits.fit(label, 24f, face, 60f, .95f)
        assertEquals(label, old.text)
        assertEquals(original(Paint(Paint.ANTI_ALIAS_FLAG), label, 24f, face, 60f, .95f).text, changed.text)
        assertSame(old, fits.fit(label, 24f, face, 350f, .72f))
    }
}
