package com.slesdrafts.slengine.model

import org.junit.Assert.*
import org.junit.Test

class FrostOverlayDefaultsTest {
    @Test fun newAndResetOverlayUseFrostDefaults() {
        val fresh = SlengineSettings()
        assertTrue(fresh.markGrid)
        assertEquals(MarkStyle.BANNER, fresh.markStyle)
        assertEquals(40, fresh.glass)
        assertTrue(fresh.seeThrough)
        assertTrue(fresh.tapThrough)
        assertEquals(40, fresh.tapFade)
        assertFalse(fresh.hideInMatch)
        assertFalse(fresh.markDim)
        val previous = fresh.copy(markGrid = false, markStyle = MarkStyle.RANK, glass = 10,
            seeThrough = false, tapThrough = false, tapFade = 25, hideInMatch = true, markDim = true, overlayStyle = OverlayStyle.FROST,
            onlyFavorites = true)
        val reset = previous.withDefaultOverlay()
        assertEquals(fresh.copy(overlayStyle = OverlayStyle.FROST, onlyFavorites = true), reset)
    }

    @Test fun retiredOptionsAreDisabledWithoutOverwritingUserChoices() {
        val chosen = SlengineSettings(markGrid = false, glass = 10, seeThrough = false, tapThrough = false, tapFade = 65,
            markStyle = MarkStyle.RANK, hideInMatch = true, markDim = true)
        assertEquals(chosen.copy(hideInMatch = false, markDim = false), chosen.withoutRetiredOverlayOptions())
    }
}
