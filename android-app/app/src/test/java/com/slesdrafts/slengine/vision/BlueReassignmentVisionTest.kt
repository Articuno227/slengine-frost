package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.vision.core.DraftFrameAnalyzer as CoreAnalyzer
import com.slesdrafts.slengine.vision.core.NormRect
import com.slesdrafts.slengine.vision.core.RgbaFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.floor
import kotlin.math.ceil
import kotlin.math.roundToInt

class BlueReassignmentVisionTest {
    /** Existing repository demo pixels only, recomposed to swap two portraits. No private screenshots. */
    @Test fun finishedModeAllowsKnownAlliedPortraitInAnotherPhysicalRow() {
        TestAssets.loadReferences()
        val original = TestAssets.liveFrame("ipad-pick-knockout-flaringphoenix.jpg")
        val analyzer = CoreAnalyzer()
        fun recorded(pixels: IntArray) = RgbaFrame().also { it.copyFromArgb(pixels, original.width, original.height) }
        val before = analyzer.analyze(recorded(original.pixels))
        assertTrue(before.isDraftScreen)
        val expected = listOf("MANDY", "MAX", "BARLEY")
        assertEquals(expected, before.picks.take(3).map { it.matchedKey })
        val areas = before.areas!!
        val locked = before.picks.mapIndexedNotNull { i, reading ->
            reading.matchedKey?.takeIf { reading.isLocked }?.let { i to it }
        }.toMap()
        val pixels = original.pixels.copyOf()
        val w = original.width
        val h = original.height
        fun put(from: NormRect, to: NormRect) {
            // Also copy a little around the portrait for the matcher's offset probes.
            val x0 = floor((to.x - .01) * w).toInt().coerceAtLeast(0)
            val x1 = ceil((to.x + to.width + .01) * w).toInt().coerceAtMost(w)
            val y0 = floor((to.y - .01) * h).toInt().coerceAtLeast(0)
            val y1 = ceil((to.y + to.height + .01) * h).toInt().coerceAtMost(h)
            for (y in y0 until y1) for (x in x0 until x1) {
                val sx = (x + (from.x - to.x) * w).roundToInt().coerceIn(0, w - 1)
                val sy = (y + (from.y - to.y) * h).roundToInt().coerceIn(0, h - 1)
                pixels[y * w + x] = original.pixels[sy * w + sx]
            }
        }
        put(areas.picks[0][0], areas.picks[1][0])
        put(areas.picks[1][0], areas.picks[0][0])
        val moved = recorded(pixels)
        val ordinary = analyzer.analyze(moved, lockedPicksBySlot = locked)
        val swapAware = analyzer.analyze(moved, lockedPicksBySlot = locked, allowBlueReassignment = true)
        val permutation = listOf("MAX", "MANDY", "BARLEY")
        assertNotEquals(permutation, ordinary.picks.take(3).map { it.matchedKey })
        assertEquals(permutation, swapAware.picks.take(3).map { it.matchedKey })
        assertTrue("Strong final assignment scores: ${swapAware.picks.take(3).map { it.matchScore }}",
            swapAware.picks.take(3).all { it.matchScore >= .80f && !it.isHidden })
        assertEquals(before.picks.drop(3).map { it.matchedKey }, swapAware.picks.drop(3).map { it.matchedKey })
    }
}
