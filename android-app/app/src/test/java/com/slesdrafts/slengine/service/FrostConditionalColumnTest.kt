package com.slesdrafts.slengine.service

import com.slesdrafts.slengine.engine.*
import org.junit.Assert.*
import org.junit.Test

class FrostConditionalColumnTest {
    private val turn = UpcomingAlliedTurn(listOf(2), 2)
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
        assertEquals(listOf("RICO"), teammate.keys)
        assertEquals(AdviceTiming.NEXT, teammate.timing)
        assertEquals(AdviceSource.LOCAL, teammate.source)
        assertTrue(teammate.conditional)
        assertTrue(teammate.provisional)
    }

    @Test fun ownAndMixedConditionalAdviceUseDistinctColumnsAndCorrectFutureLabels() {
        val own = ConditionalNextAdvice("known", UpcomingAlliedTurn(listOf(2), 2, ownSlot = 2),
            listOf(AdviceSlot("RICO", AdviceRole.OWN, 2)))
        val ownColumns = frostAdviceColumns(DraftAdvice(AdviceTurn.OPPONENT, conditionalNext = own))
        assertTrue(ownColumns.conditionalOwn)
        assertFalse(ownColumns.conditionalTeammate)
        assertEquals("Rico", ownColumns.own?.names)
        assertTrue(ownColumns.own!!.conditional)
        assertNull(ownColumns.teammates)
        val pair = own.copy(turn = UpcomingAlliedTurn(listOf(1, 2), 2, ownSlot = 2),
            slots = listOf(AdviceSlot("RICO", AdviceRole.OWN, 2), AdviceSlot("CHUCK", AdviceRole.TEAMMATE, 1)))
        val columns = frostAdviceColumns(DraftAdvice(AdviceTurn.OPPONENT, conditionalNext = pair))
        assertTrue(columns.conditionalOwn && columns.conditionalTeammate)
        assertEquals("Rico", columns.own?.names)
        assertEquals("Chuck", columns.teammates?.names)
        assertEquals(listOf("RICO"), columns.own?.keys)
        assertEquals(listOf("CHUCK"), columns.teammates?.keys)
        assertTrue(columns.own!!.conditional && columns.teammates!!.conditional)
        val unavailable = frostAdviceColumns(DraftAdvice(AdviceTurn.OPPONENT, conditionalNext =
            own.copy(slots = emptyList(), unavailable = NextLocalUnavailable.OWN_POOL_UNKNOWN)))
        assertTrue(unavailable.conditionalOwn)
        assertFalse(unavailable.conditionalTeammate)
        assertNull(unavailable.own)
        assertEquals(NextLocalUnavailable.OWN_POOL_UNKNOWN, unavailable.conditionalUnavailable)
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
