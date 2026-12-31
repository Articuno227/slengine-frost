package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.engine.*
import com.slesdrafts.slengine.model.*
import org.junit.Assert.*
import org.junit.Test

class AllyTurnTest {
    private val map = MapRecognitionResult(DraftMapInfo("CENTERSTAGE", "Center Stage", "BRAWLBALL"), .98, "")
    private val empty = SlotReading(true, false, 1.0, .0, null, 0f)
    private fun show(key: String, locked: Boolean = false) = SlotReading(false, locked, .1, if (locked) .2 else .0, key, .93f)
    private fun frame(vararg rows: Pair<Int, SlotReading>) = FrameAnalysisResult.EMPTY.copy(
        isDraftScreen = true, isPickPhase = true, picks = List(6) { i -> rows.firstOrNull { it.first == i }?.second ?: empty })

    @Test fun bothSnakeOrdersUseTheMovedRowForHoverPredictionAndAdviceBeforeEitherPlayerLocks() {
        for (first in TeamColor.entries) {
            val t = DraftStateTracker()
            val left = if (first == TeamColor.BLUE) 1 else 0
            val right = left + 1
            val board = if (left == 1) frame(0 to show("RICO", true), 3 to show("COLT", true), 4 to show("EMZ", true),
                1 to show("PIPER"), 2 to show("MAX"))
            else frame(3 to show("COLT", true), 0 to show("PIPER"), 1 to show("MAX"), 2 to show("GUS"))
            repeat(2) { t.update(board, map) }
            val before = t.forPlayer(t.update(board, map)!!, left)
            val after = t.forPlayer(t.update(board, map)!!, right)
            assertEquals("PIPER", before.hoveringBlue)
            assertEquals("MAX", after.hoveringBlue)
            assertEquals(before.bluePicks, after.bluePicks)
            assertEquals(before.redPicks, after.redPicks)
            assertNotEquals(before.changeSignature, after.changeSignature)
            assertEquals(first, after.firstPick)
            assertEquals(TeamColor.BLUE, after.currentTurnTeam)
            assertEquals(if (left == 1) 5 else 3, after.myPickNumber)
            val predicted = t.coming!!.draft
            assertEquals(right, predicted.myBlueSlot)
            assertEquals("MAX", predicted.ownLockedBrawler)
            assertEquals(left, predicted.remainingBlueSlot)
            assertTrue(after.leadsToTeam(predicted))

            val state = OverlayHudState(isLiveActive = true, snapshot = after)
            val answer = SlengineEvaluation(after.mapKey, .50, .8, TeamColor.BLUE,
                listOf(PickRecommendation("LOU", "Lou", .55, partnerKey = "BO")), emptyList(),
                requestKey = adviceRequestKey(state, after))
            val advice = classifyDraftAdvice(state.copy(evaluation = answer))
            assertEquals(AdviceTurn.BOTH, advice.turn)
            assertEquals(right, advice.current?.own?.blueSlot)
            assertEquals(left, advice.current?.teammates?.single()?.blueSlot)
            assertNull(classifyDraftAdvice(state.copy(snapshot = before, evaluation = answer)).currentRanked)

            val lock = board.copy(picks = board.picks.toMutableList().apply { this[right] = show("MAX", true) })
            t.update(lock, map)
            assertTrue(t.coming!!.sure)
            val live = t.forPlayer(t.update(lock, map)!!, right)
            assertEquals(predicted.changeSignature, live.changeSignature)
            assertEquals(AdviceTurn.TEAMMATE, classifyDraftAdvice(state.copy(snapshot = live)).turn)
            assertFalse(live.isMyOwnPickTurn)
            assertEquals("MAX", live.ownLockedBrawler)
            assertEquals("PIPER", live.hoveringBlue)
            assertTrue(t.forPlayer(live, left).isMyOwnPickTurn)
        }
    }

    @Test fun sameBrawlerInBothRowsDoesNotMoveThePredictedLockToTheFirstRow() {
        val t = DraftStateTracker()
        val a = frame(3 to show("COLT", true), 0 to show("MAX"), 1 to show("MAX"))
        t.update(a, map)
        t.forPlayer(t.update(a, map)!!, 1)
        assertEquals(0, t.coming!!.draft.remainingBlueSlot)
        assertEquals("MAX", t.coming!!.draft.ownLockedBrawler)
        t.reset()
        assertNull(t.mySlot)
    }

    @Test fun laterPreselectionCannotOverrideTheOnlyActingAlly() {
        val t = DraftStateTracker()
        val a = frame(0 to show("PIPER"), 2 to show("BO"))
        val moved = t.forPlayer(t.update(a, map)!!, 2)
        assertEquals("PIPER", moved.hoveringBlue)
        assertEquals(listOf("PIPER"), t.coming!!.draft.bluePicks)
        assertFalse(moved.isMyOwnPickTurn)
        assertEquals(5, moved.myPickNumber)
        t.forPlayer(t.update(frame(2 to show("BO")), map)!!, 2)
        assertNull(t.coming)
    }
}
