package com.slesdrafts.slengine.service

import com.slesdrafts.slengine.model.OverlayStyle
import org.junit.Assert.*
import org.junit.Test

class HudPositionTest {
    private val wide = HudPosition.Screen(2048, 922)
    private val tall = HudPosition.Screen(922, 2048)
    private val style = OverlayStyle.FROST

    @Test fun freshIdleAndActiveFrostStayAtTopRightOnTheReportedDisplay() {
        assertEquals(1664 to 24, HudPosition.start(wide, 360, 90, 24, style, null, null))
        assertEquals(1413 to 24, HudPosition.start(wide, 611, 315, 24, style, Float.NaN, Float.NaN))
        assertEquals(0 to 0, HudPosition.start(HudPosition.Screen(200, 120), 360, 160, 24, style, null, null))
    }

    @Test fun captureCanAlreadyBeLandscapeWhileHudStillNeedsReanchor() {
        val old = HudPosition.start(tall, 360, 90, 24, style, null, null)
        assertEquals(538 to 24, old)
        assertTrue(HudPosition.needsReanchor(tall, wide))
        assertFalse(HudPosition.needsReanchor(wide, wide))
        assertFalse(HudPosition.needsReanchor(wide, HudPosition.Screen(0, 0)))
        assertEquals(1664 to 24, HudPosition.start(wide, 360, 90, 24, style, null, null))
    }

    @Test fun deliberateCustomPositionIsKeptAndOnlySelectedLookKeysReset() {
        assertEquals(844 to 416, HudPosition.start(wide, 360, 90, 24, style, .5f, .5f))
        assertEquals(281 to 979, HudPosition.start(tall, 360, 90, 24, style, .5f, .5f))
        assertEquals(setOf("pos_wide_frost_x", "pos_wide_frost_y", "pos_tall_frost_x", "pos_tall_frost_y"),
            HudPosition.keys(style).toSet())
        assertTrue(HudPosition.keys(style).intersect(HudPosition.keys(OverlayStyle.KLASSISCH).toSet()).isEmpty())
    }

    @Test fun incompleteAndNonFinitePrefsDoNotMisplaceDefaultOverlay() {
        assertEquals(1664 to 24, HudPosition.start(wide, 360, 90, 24, style, .5f, null))
        assertEquals(1664 to 24, HudPosition.start(wide, 360, 90, 24, style, Float.POSITIVE_INFINITY, .8f))
        assertEquals(0 to 832, HudPosition.start(wide, 360, 90, 24, style, -4f, 9f))
    }
}
