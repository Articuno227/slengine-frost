package com.slesdrafts.slengine.model

import org.junit.Assert.*
import org.junit.Test

class TapThroughPolicyTest {
    @Test fun alphaIsAppliedExactlyOnceAndNeverExceedsAndroidTouchLimit() {
        assertEquals(.6f, TapThroughPolicy.opacity(40, .8f), .0001f)
        assertEquals(.8f, TapThroughPolicy.opacity(20, .8f), .0001f)
        assertEquals(.3f, TapThroughPolicy.opacity(70, .8f), .0001f)
        assertEquals(.2f, TapThroughPolicy.opacity(40, .2f), .0001f)
        assertEquals(0f, TapThroughPolicy.opacity(40, 0f), .0001f)
        assertEquals(0, TapThroughPolicy.backgroundGlass(40, true))
        assertEquals(40, TapThroughPolicy.backgroundGlass(40, false))
    }
    @Test fun freshDraftRearmerHonorsManualUnlockForAllLaterFrames() {
        val previous = SlengineSettings(tapThrough = false, autoTapThrough = true, tapFade = 40, glass = 40)
        assertEquals(previous.copy(tapThrough = true), TapThroughPolicy.onAcceptedDraft(previous, DraftPhase.BAN, true))
        assertSame(previous, TapThroughPolicy.onAcceptedDraft(previous, DraftPhase.BAN, false))
        assertSame(previous, TapThroughPolicy.onAcceptedDraft(previous, DraftPhase.PICK, false))
        assertSame(previous, TapThroughPolicy.onAcceptedDraft(previous, DraftPhase.FINISHED, true))
        assertEquals(previous.copy(tapThrough = true), TapThroughPolicy.onAcceptedDraft(previous, DraftPhase.PICK, true))
    }
    @Test fun disabledAutomationRespectsManualSetting() {
        val off = SlengineSettings(tapThrough = false, autoTapThrough = false)
        assertSame(off, TapThroughPolicy.onAcceptedDraft(off, DraftPhase.BAN, true))
        assertTrue(off.withDefaultOverlay().autoTapThrough)
    }
}
