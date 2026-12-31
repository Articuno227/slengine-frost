package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.model.DraftMapInfo
import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.TeamColor
import org.junit.Assert.*
import org.junit.Test

/** Reproduces the observed 6-check/5-identities bug without storing a user's screen or name. */
class UnreadLockedPickTest {
    private val map = MapRecognitionResult(DraftMapInfo("DUELINGBEETLES", "Dueling Beetles", "HOTZONE"), .95, "")
    private val blue = listOf("EMZ", "LOU", "SHELLY")
    private val red = listOf("TICK", "BO")
    private fun frame(last: String? = null, locked: Boolean = true, hidden: Boolean = false) =
        FrameAnalysisResult.EMPTY.copy(isDraftScreen = true, isPickPhase = true,
            detectedFirstPick = TeamColor.BLUE,
            picks = (blue + red + listOf(last)).mapIndexed { i, key ->
                SlotReading(i == 5 && !locked && key == null, i < 5 || locked, .1,
                    if (i < 5 || locked) .18 else 0.0, key, if (key != null) .95f else 0f, i == 5 && hidden)
            })

    @Test fun sixVisibleChecksWithUnreadablePortraitSuppressWrongEnemyRecommendation() {
        val t = DraftStateTracker()
        repeat(2) { t.update(frame(locked = false), map) }
        val before = t.update(frame(locked = false), map)!!
        assertEquals(TeamColor.RED, before.currentTurnTeam)
        val pending = t.update(frame(), map)!!
        assertTrue(pending.unresolvedLockedPick)
        assertFalse(pending.fitsOrder)
        assertNull(pending.currentTurnTeam)
        assertNull(t.coming)
        assertEquals(5, pending.totalPicks)
        assertNotEquals(before.changeSignature, pending.changeSignature)
        assertTrue(t.update(frame(hidden = true), map)!!.unresolvedLockedPick)
        assertTrue(t.update(frame(last = "SPIKE"), map)!!.unresolvedLockedPick)
        val done = t.update(frame(last = "SPIKE"), map)!!
        assertFalse(done.unresolvedLockedPick)
        assertEquals(DraftPhase.FINISHED, done.phase)
        assertEquals(red + "SPIKE", done.redPicks)
    }

    @Test fun visibleUnlockRestoresCurrentTurnWithoutInventingIdentity() {
        val t = DraftStateTracker()
        repeat(2) { t.update(frame(locked = false), map) }
        assertTrue(t.update(frame(), map)!!.unresolvedLockedPick)
        val resumed = t.update(frame(locked = false), map)!!
        assertFalse(resumed.unresolvedLockedPick)
        assertEquals(TeamColor.RED, resumed.currentTurnTeam)
        assertEquals(red, resumed.redPicks)
    }

    @Test fun knownIdentitySurvivesUnreadablePortraitWithoutBlocking() {
        val t = DraftStateTracker()
        repeat(3) { t.update(frame(last = "SPIKE"), map) }
        val next = t.update(frame(), map)!!
        assertEquals(DraftPhase.FINISHED, next.phase)
        assertFalse(next.unresolvedLockedPick)
        assertEquals(red + "SPIKE", next.redPicks)
    }
}
