package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.engine.EvaluationKey
import com.slesdrafts.slengine.model.SlengineSettings
import com.slesdrafts.slengine.model.DraftMapInfo
import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.TeamColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinalBlueAssignmentsTest {
    private val blue = listOf("SURGE", "LOU", "MAX")
    private val red = listOf("EMZ", "MOE", "SPIKE")
    private val old = MapRecognitionResult(DraftMapInfo("HIDEOUT", "Hideout", "BOUNTY"), .9, "")
    private val tracker = DraftStateTracker()

    private fun frame(
        allied: List<String?>,
        locked: Boolean = false,
        score: Float = .95f,
        hidden: Int? = null,
        banLike: Boolean = false,
    ) = FrameAnalysisResult.EMPTY.copy(
        isDraftScreen = true, isPickPhase = !banLike, isBanPhase = banLike,
        picks = (allied + red).mapIndexed { i, k -> SlotReading(k == null, locked, .1, if (locked) .2 else .0,
            k, score, isHidden = hidden == i) },
        bans = emptyList(),
        detectedFirstPick = TeamColor.BLUE
    )

    private fun finished(): DraftSnapshot {
        repeat(5) { tracker.update(frame(blue, locked = true), old) }
        return tracker.update(frame(blue, locked = true), old)!!.also {
            assertEquals(DraftPhase.FINISHED, it.phase)
            assertEquals(blue, it.bluePicks)
        }
    }

    @Test fun finalPreparationPermutesPhysicalRowsWithoutRewritingChronology() {
        val before = finished().copy(myBlueSlot = 0)
        val swapped = listOf("MAX", "LOU", "SURGE")
        assertEquals("SURGE", before.ownLockedBrawler)
        val pending = tracker.update(frame(swapped), null)!!.copy(myBlueSlot = 1)
        assertNull("No stale Surge build while a physical move is being confirmed", pending.ownLockedBrawler)
        assertTrue(tracker.finalAssignmentPending)
        assertEquals(blue, pending.bluePicks)
        val after = tracker.update(frame(swapped), null)!!.copy(myBlueSlot = 1)
        assertEquals("LOU", after.ownLockedBrawler)
        assertFalse(tracker.finalAssignmentPending)
        assertEquals(swapped, after.finalBlueSlots)
        assertEquals(swapped, after.shownBluePicks)
        assertEquals(blue, after.bluePicks)
        assertEquals(red, after.redPicks)
        assertEquals(before.firstPick, after.firstPick)
        assertEquals(before.stateAround("SURGE", TeamColor.BLUE)?.second?.bluePicks,
            after.stateAround("SURGE", TeamColor.BLUE)?.second?.bluePicks)
        assertEquals("The same finished roster keeps the same evaluation request identity",
            before.changeSignature, after.changeSignature)
        val settings = SlengineSettings(onlyPower11 = true, onlyFavorites = true)
        assertEquals(EvaluationKey.of(before, settings, setOf("SURGE"), setOf("SURGE")),
            EvaluationKey.of(after, settings, setOf("LOU"), setOf("LOU")))
    }

    @Test fun preparationWithUnchangedVerifiedRowsKeepsBuildVisible() {
        finished()
        val stillSame = tracker.update(frame(blue), null)!!.copy(myBlueSlot = 0)
        assertEquals("SURGE", stillSame.ownLockedBrawler)
        assertNull(stillSame.copy(finalBlueSlots = listOf("SURGE", "SURGE", "MAX")).ownLockedBrawler)
        assertNull(stillSame.copy(finalBlueSlots = listOf("SURGE", null, "MAX")).ownLockedBrawler)
        assertNull(tracker.update(FrameAnalysisResult.EMPTY, null))
    }

    @Test fun swappingOnlyCharactersAtTheSamePlayerRowChangesBuild() {
        val before = finished().copy(myBlueSlot = 0)
        val swapped = listOf("LOU", "SURGE", "MAX")
        tracker.update(frame(swapped, banLike = true), null)
        val after = tracker.update(frame(swapped, banLike = true), null)!!.copy(myBlueSlot = 0)
        assertEquals("SURGE", before.ownLockedBrawler)
        assertEquals("LOU", after.ownLockedBrawler)
        assertEquals(before.changeSignature, after.changeSignature)
        assertTrue(tracker.isFinished)
    }

    @Test fun aPortraitPermutationWithFiveVisibleChecksDoesNotReopenTheDraft() {
        finished()
        val base = frame(listOf("LOU", "SURGE", "MAX"), locked = true)
        val partial = base.copy(picks = base.picks.mapIndexed { i, r ->
            if (i == 0) r.copy(isLocked = false) else r
        })
        repeat(4) {
            val snap = tracker.update(partial, null)!!
            assertEquals(DraftPhase.FINISHED, snap.phase)
            assertEquals(blue, snap.bluePicks)
        }
        assertEquals("LOU", tracker.update(partial, null)!!.copy(myBlueSlot = 0).ownLockedBrawler)
    }

    @Test fun ambiguousSkinDuplicateForeignAndHiddenRowsNeverInventAnAssignment() {
        finished()
        val swapped = listOf("LOU", "SURGE", "MAX")
        val ambiguous = listOf(
            frame(swapped, score = .65f),
            frame(listOf("LOU", "LOU", "MAX")),
            frame(listOf("LOU", "SURGE", "JANET")),
            frame(swapped, hidden = 0),
            frame(listOf(null, "SURGE", "MAX"))
        )
        for (reading in ambiguous) {
            repeat(2) { tracker.update(frame(swapped), null) }
            repeat(3) {
                val s = tracker.update(reading, null)!!.copy(myBlueSlot = 0)
                assertNull(s.ownLockedBrawler)
                assertEquals(blue, s.bluePicks)
                assertEquals(6, s.totalPicks)
            }
        }
    }

    @Test fun unknownPreparationAndDirectDepartureInvalidateTheOldBuild() {
        val before = finished()
        val s = tracker.update(FrameAnalysisResult.EMPTY, null)!!.copy(myBlueSlot = 0)
        assertNull(s.ownLockedBrawler)
        assertEquals(before.changeSignature, s.changeSignature)
        assertNull(tracker.update(FrameAnalysisResult.EMPTY, null))
        repeat(2) { tracker.update(frame(blue), null) }
        // A verified preparation assignment may remain through the match.
        assertNull(tracker.update(FrameAnalysisResult.EMPTY, null))
    }

    @Test fun uncertainOrRightFirstDuoNeverIndexesCompactedPicksAsPhysicalRows() {
        val board = DraftSnapshot("HIDEOUT", "Hideout", "BOUNTY", DraftPhase.PICK, TeamColor.BLUE,
            blue.take(2), red.take(2), emptyList(), myBlueSlot = 1, remainingBlueSlot = 1)
        assertTrue(board.fitsOrder)
        assertNull(board.ownLockedBrawler)
        assertTrue(board.isMyOwnPickTurn)
        val moved = board.copy(myBlueSlot = 2)
        assertEquals("LOU", moved.ownLockedBrawler)
        assertFalse(moved.isMyOwnPickTurn)
    }

    @Test fun aSingleManualScreenshotKeepsEditableRosterOrder() {
        val snapshot = tracker.update(frame(blue, locked = true), old, immediate = true)!!.copy(myBlueSlot = 0)
        assertNull(snapshot.finalBlueSlots)
        assertEquals("SURGE", snapshot.ownLockedBrawler)
    }
    @Test fun twoStrongPortraitsAndOneReadableWeakPortraitConfirmSameRosterOnly() {
        finished()
        val swapped = listOf("LOU", "SURGE", "MAX")
        val weak = frame(swapped).let { r ->
            r.copy(picks = r.picks.mapIndexed { i, p -> if (i == 0) p.copy(matchScore = .67f) else p })
        }
        assertNull(tracker.update(weak, null)!!.copy(myBlueSlot = 0).ownLockedBrawler)
        assertTrue(tracker.finalAssignmentPending)
        assertEquals("LOU", tracker.update(weak, null)!!.copy(myBlueSlot = 0).ownLockedBrawler)
        val tooManyWeak = frame(blue).let { r ->
            r.copy(picks = r.picks.mapIndexed { i, p -> if (i < 2) p.copy(matchScore = .67f) else p })
        }
        repeat(3) { assertNull(tracker.update(tooManyWeak, null)!!.copy(myBlueSlot = 0).ownLockedBrawler) }
        assertFalse(tracker.finalAssignmentPending)
    }
}
