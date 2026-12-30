package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.vision.core.DraftFrameAnalyzer
import com.slesdrafts.slengine.vision.core.NormRect
import com.slesdrafts.slengine.vision.core.RgbaFrame
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GridSearchTest {
    @Test fun alternatingRequestsRespectMutableInputsAndReusedCapture() {
        TestAssets.loadReferences()
        val frame = TestAssets.liveFrame("ipad-ban-empty-gemgrab-hardrockmine.jpg")
        val areas = DraftFrameAnalyzer().analyze(RgbaFrame().also {
            it.copyFromArgb(frame.pixels, frame.width, frame.height)
        }).areas!!
        val finder = GridFinder(File("src/main/assets/grid-ref.json").readText())
        val keys = linkedSetOf<String>()
        val covered = mutableListOf<NormRect>()
        fun find(key: String): List<GridFinder.Found> {
            keys.clear()
            keys.add(key)
            return finder.find(frame, areas, keys, covered)
        }
        repeat(4) {
            assertEquals("GRIFF", find("GRIFF").single().key)
            assertEquals("GALE", find("GALE").single().key)
        }
        val gale = find("GALE").single().cell
        covered.add(gale)
        assertTrue(find("GALE").isEmpty())
        covered.clear()
        assertEquals("GALE", find("GALE").single().key)
        val saved = frame.pixels.clone()
        find("GRIFF")
        frame.pixels.fill(0)
        assertTrue(find("GALE").isEmpty())
        saved.copyInto(frame.pixels)
        // After a miss the finder may skip one stationary scan before retrying.
        find("GALE")
        assertEquals("GALE", find("GALE").single().key)
    }
}
