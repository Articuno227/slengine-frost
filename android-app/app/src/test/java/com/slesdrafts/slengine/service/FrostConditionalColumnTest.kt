package com.slesdrafts.slengine.service

import com.slesdrafts.slengine.engine.*
import org.junit.Assert.*
import org.junit.Test

class FrostConditionalColumnTest {
    private val turn = UpcomingTeammateTurn(listOf(2), 2)
    private val candidate = ConditionalNextAdvice("known", turn,
        listOf(AdviceSlot("RICO", AdviceRole.TEAMMATE, 2)))

    @Test fun conditionalShowsInTeammateColumnOnlyAndIsNeverCurrent() {
        val columns = frostAdviceColumns(DraftAdvice(AdviceTurn.OPPONENT, conditionalNext = candidate))
        assertNull(columns.own)
        assertNull(columns.unknown)
        assertTrue(columns.conditionalTeammate)
        assertNull(columns.conditionalUnavailable)
        val teammate = requireNotNull(columns.teammates)
        assertEquals("Rico", teammate.names)
        assertEquals(AdviceTiming.NEXT, teammate.timing)
        assertEquals(AdviceSource.LOCAL, teammate.source)
        assertTrue(teammate.conditional)
        assertTrue(teammate.provisional)
    }

    @Test fun observedNextColumnAlwaysWinsOverConditionalCandidate() {
        val observed = AdviceGroup(AdviceSource.SERVER, AdviceTiming.NEXT, "observed",
            listOf(AdviceSlot("CHUCK", AdviceRole.TEAMMATE, 2)))
        val columns = frostAdviceColumns(DraftAdvice(AdviceTurn.OPPONENT, next = observed, conditionalNext = candidate))
        assertFalse(columns.conditionalTeammate)
        assertEquals("Chuck", columns.teammates?.names)
        assertFalse(columns.teammates!!.conditional)
    }

    @Test fun unavailableReasonRemainsVisibleWithoutFabricatingARecommendation() {
        val columns = frostAdviceColumns(DraftAdvice(AdviceTurn.OPPONENT, conditionalNext =
            candidate.copy(slots = emptyList(), unavailable = NextLocalUnavailable.EXPIRED)))
        assertNull(columns.teammates)
        assertTrue(columns.conditionalTeammate)
        assertEquals(NextLocalUnavailable.EXPIRED, columns.conditionalUnavailable)
    }
}
