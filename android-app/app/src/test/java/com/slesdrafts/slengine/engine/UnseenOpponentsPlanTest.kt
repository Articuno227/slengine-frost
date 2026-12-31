package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*
import com.slesdrafts.slengine.service.frostTeamRows
import org.junit.Assert.*
import org.junit.Test

class UnseenOpponentsPlanTest {
    private val start = DraftSnapshot("GEMFORT","Gem Fort","GEMGRAB",DraftPhase.PICK,
        TeamColor.BLUE,emptyList(),emptyList(),emptyList())
    private fun state(d: DraftSnapshot) = OverlayHudState(isLiveActive = true, strictLiveAdvice = true, snapshot = d, isEvaluating = true)

    @Test fun mapSuggestionsAppearWhileWaitingBeforeAnyAlliedPick() {
        val a = classifyDraftAdviceUsing(state(start), planTable(), planDay)
        assertTrue(a.knownAlliesOnly)
        assertEquals(3, a.unseenOpponentsPlan!!.slots.size)
        assertTrue(a.unseenOpponentsPlan.slots.all { it.role == AdviceRole.UNKNOWN && it.blueSlot == null && it.alternatives.size == 2 })
        assertNull(a.localPlan)
        assertNull(a.currentRanked)
        assertNull(a.current)
        assertTrue(a.rankedEntries.isEmpty())
        assertEquals(3, frostTeamRows(start, a).size)
    }

    @Test fun simultaneousAlliedLocksNeverInventEnemyPicksOrSendRankedAdvice() {
        val board = start.copy(bluePicks = listOf("RICO","COLT"))
        assertFalse(board.fitsOrder)
        val a = classifyDraftAdviceUsing(state(board), planTable(), planDay)
        assertTrue(a.knownAlliesOnly)
        assertEquals(1, a.unseenOpponentsPlan!!.slots.size)
        val slot = a.unseenOpponentsPlan.slots.single()
        assertTrue(slot.primary.key !in board.bluePicks)
        assertEquals(2, slot.alternatives.size)
        assertTrue(slot.alternatives.none { it.key in board.bluePicks })
        assertNull(a.localPlan)
        assertNull(a.currentRanked)
        assertNull(a.next)
        val full = board.copy(bluePicks = board.bluePicks + "MAX")
        val done = classifyDraftAdviceUsing(state(full), planTable(), planDay)
        assertTrue(done.knownAlliesOnly)
        assertNull(done.unseenOpponentsPlan)
        assertEquals(full.bluePicks.toSet(), frostTeamRows(full, done).map { it.key }.toSet())
    }

    @Test fun unresolvedVisibleLockOrKnownEnemyKeepsStrictGuard() {
        val bad = start.copy(bluePicks = listOf("RICO","COLT"), unresolvedLockedPick = true)
        assertFalse(classifyDraftAdviceUsing(state(bad), planTable(), planDay).knownAlliesOnly)
        val knownEnemy = bad.copy(unresolvedLockedPick = false, redPicks = listOf("BO","MAX"))
        assertFalse(classifyDraftAdviceUsing(state(knownEnemy), planTable(), planDay).knownAlliesOnly)
        assertFalse(classifyDraftAdviceUsing(state(start).copy(mapUnreadable = true),planTable(),planDay).knownAlliesOnly)
        assertFalse(classifyDraftAdviceUsing(state(start).copy(isLiveActive = false),planTable(),planDay).knownAlliesOnly)
    }

    @Test fun expiredOrMissingMapDataNeverFabricatesRecommendations() {
        val expired = classifyDraftAdviceUsing(state(start), planTable(), planDay.plusDays(60))
        assertTrue(expired.knownAlliesOnly)
        assertNull(expired.unseenOpponentsPlan)
        val missing = start.copy(mapKey = "MISSING")
        assertNull(classifyDraftAdviceUsing(state(missing), planTable(), planDay).unseenOpponentsPlan)
    }
}
