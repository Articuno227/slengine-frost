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
        assertTrue(fresh.hideInMatch)
        assertFalse(fresh.markDim)
        val previous = fresh.copy(markGrid = false, markStyle = MarkStyle.RANK, glass = 10,
            seeThrough = false, tapThrough = false, tapFade = 25, hideInMatch = false, markDim = true, overlayStyle = OverlayStyle.FROST,
            onlyFavorites = true)
        val reset = previous.withDefaultOverlay()
        assertEquals(fresh.copy(overlayStyle = OverlayStyle.FROST, onlyFavorites = true), reset)
    }

    @Test fun initialFrostScaleIsNinetyPercentWithoutChangingTheScaleReference() {
        assertEquals(.9f, OverlayStyle.FROST.initialScale, .001f)
        assertEquals(90, OverlayStyle.FROST.percentOf(OverlayStyle.FROST.initialScale))
        assertEquals(100, OverlayStyle.FROST.percentOf(1f))
        for (style in OverlayStyle.entries.filterNot { it == OverlayStyle.FROST })
            assertEquals(style.defaultScale, style.initialScale, .001f)
    }

    @Test fun settingsJsonRestoresDefaultAndExplicitManualDisable() {
        val default = com.slesdrafts.slengine.engine.SettingsJson.decode(org.json.JSONObject())
        assertTrue(default.hideInMatch)
        val off = default.copy(hideInMatch = false)
        assertFalse(com.slesdrafts.slengine.engine.SettingsJson.decode(
            com.slesdrafts.slengine.engine.SettingsJson.encode(off)).hideInMatch)
        assertTrue(off.withDefaultOverlay().hideInMatch)
    }

    @Test fun retiredOptionsAreDisabledWithoutOverwritingUserChoices() {
        val chosen = SlengineSettings(markGrid = false, glass = 10, seeThrough = false, tapThrough = false, tapFade = 65,
            markStyle = MarkStyle.RANK, hideInMatch = true, markDim = true)
        assertEquals(chosen.copy(markDim = false), chosen.withoutRetiredOverlayOptions())
    }
}
