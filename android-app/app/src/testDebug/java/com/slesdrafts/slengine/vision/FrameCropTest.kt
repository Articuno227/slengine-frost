package com.slesdrafts.slengine.vision

import android.app.Application
import android.graphics.Bitmap
import android.graphics.RectF
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FrameCropTest {
    @Test fun cropWithSourceStrideMatchesPreviousPackedCopy() {
        val frame = ArgbFrameBuffer().apply {
            width = 84
            height = 60
            pixels = IntArray(width * height) { i -> 0xff000000.toInt() or ((i * 19373) and 0xffffff) }
        }
        // Off-origin crop, plus a crop clamped to the last valid row/column.
        val samples = listOf(
            RectF(.25f, .25f, .75f, .75f) to intArrayOf(21, 15, 42, 30),
            RectF(.75f, .75f, 1.2f, 1.2f) to intArrayOf(63, 45, 21, 15)
        )
        for ((r, bounds) in samples) {
            val (x, y, w, h) = bounds
            val expected = IntArray(w * h) { i -> frame.pixels[(y + i / w) * frame.width + x + i % w] }
            val actual = frame.cropBitmap(r)!!
            val old = Bitmap.createBitmap(expected, w, h, Bitmap.Config.ARGB_8888)
            val result = IntArray(w * h)
            val previous = IntArray(w * h)
            try {
                assertEquals(w, actual.width)
                assertEquals(h, actual.height)
                actual.getPixels(result, 0, w, 0, 0, w, h)
                old.getPixels(previous, 0, w, 0, 0, w, h)
                assertArrayEquals(previous, result)
            } finally {
                actual.recycle()
                old.recycle()
            }
        }
        assertNull(frame.cropBitmap(RectF(.99f, .99f, 1f, 1f)))
    }
}
