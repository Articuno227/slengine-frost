package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*
import org.junit.Assert.*
import org.junit.Test

class PendingOwnerMoveTest {
    private val original = DraftSnapshot("GEMFORT", "Gem Fort", "GEMGRAB", DraftPhase.PICK,
        TeamColor.RED, emptyList(), listOf("COLT"), emptyList(), myBlueSlot = 0)
    private val uncertain = original.copy(myBlueSlot = null)
    private val live = OverlayHudState(isLiveActive = true, strictLiveAdvice = true, snapshot = original)
    private val rank = SlengineEvaluation(original.mapKey, .5, .9, TeamColor.BLUE,
        listOf(PickRecommendation("LOU", "Lou", .55, partnerKey = "BO")), emptyList(),
        requestKey = adviceRequestKey(live, original))
    private val ready = live.copy(evaluation = rank)
    private val move = PendingOwnerMove()

    @Test fun aCancelledSwapRestoresAnExactAnswerOnlyOnce() {
        assertTrue(move.hold(true, uncertain, ready))
        assertEquals(uncertain, move.pending)
        assertTrue(move.hold(true, uncertain, live.copy(snapshot = uncertain)))
        assertSame(rank, move.resume(original, live))
        assertNull(move.pending)
        assertNull(move.resume(original, live))
    }

    @Test fun changedOwnerBoardFiltersAndUntaggedRankCannotReusePreviousRank() {
        for (board in listOf(original.copy(myBlueSlot = 1), original.copy(bluePicks = listOf("EMZ")),
            original.copy(bans = listOf("LOU")), original.copy(firstPick = TeamColor.BLUE))) {
            assertTrue(move.hold(true, uncertain, ready))
            assertNull(move.resume(board, live))
        }
        assertTrue(move.hold(true, uncertain, ready))
        assertNull(move.resume(original, live.copy(settings = live.settings.copy(rankRed = 300))))
        assertTrue(move.hold(true, uncertain, live.copy(evaluation = rank.copy(requestKey = null))))
        assertNull(move.resume(original, live))
        assertTrue(move.hold(true, uncertain, ready))
        move.reset()
        assertNull(move.resume(original, live))
    }

    @Test fun manualChoiceGenericDraftAndFinalPreparationAreNotSuspended() {
        assertFalse(move.hold(true, original.copy(myBlueSlot = 2), ready))
        assertFalse(move.hold(false, uncertain, ready))
        assertFalse(move.hold(true, uncertain, live.copy(snapshot = uncertain)))
        assertFalse(move.hold(true, uncertain.copy(phase = DraftPhase.FINISHED), ready))
        assertFalse(move.hold(true, uncertain.copy(mapKey = "HIDEOUT"), ready))
        assertNull(move.pending)
    }
}
