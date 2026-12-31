package com.slesdrafts.slengine.service

import com.slesdrafts.slengine.engine.*
import com.slesdrafts.slengine.model.*
import org.junit.Assert.*
import org.junit.Test

class FrostTeamRowsTest {
    private val board = DraftSnapshot("HIDEOUT", "Hideout", "BOUNTY", DraftPhase.PICK, TeamColor.BLUE,
        listOf("SHELLY"), listOf("EMZ"), listOf("GUS"), myBlueSlot = 0)

    @Test fun enemyTurnKeepsTwoForecastMatesAndKnownAllyVisible() {
        val group = AdviceGroup(AdviceSource.LOCAL, AdviceTiming.NEXT, "next",
            listOf(AdviceSlot("RICO", AdviceRole.TEAMMATE), AdviceSlot("MAX", AdviceRole.TEAMMATE)))
        val rows = frostTeamRows(board, DraftAdvice(AdviceTurn.OPPONENT, next = group))
        assertEquals(listOf("RICO", "MAX", "SHELLY"), rows.map { it.key })
        assertEquals(listOf(FrostTeamStage.NEXT, FrostTeamStage.NEXT, FrostTeamStage.LOCKED), rows.map { it.stage })
        assertEquals(listOf(AdviceRole.TEAMMATE, AdviceRole.TEAMMATE, null), rows.map { it.role })
    }

    @Test fun fullTeamDuringEnemyTurnNeverInventsAFourthPick() {
        val full = board.copy(bluePicks = listOf("SHELLY", "MAX", "RICO"), redPicks = listOf("EMZ", "SPIKE"))
        val stale = AdviceGroup(AdviceSource.SERVER, AdviceTiming.NEXT, "old",
            listOf(AdviceSlot("CHUCK", AdviceRole.TEAMMATE, 2)))
        val rows = frostTeamRows(full, DraftAdvice(AdviceTurn.OPPONENT, next = stale))
        assertEquals(full.bluePicks, rows.map { it.key })
        assertTrue(rows.all { it.stage == FrostTeamStage.LOCKED && it.role == null && it.alternatives.isEmpty() })
    }

    @Test fun primaryAndTwoAlternativesStayInOneTeammateRow() {
        fun info(key: String) = requireNotNull(BrawlerCatalog.info(key))
        val plan = LocalTeamPlan(LocalPlanStage.CONDITIONAL, listOf(
            LocalPlanSlot(AdviceRole.OWN, 2, info("RICO"), listOf(info("CHUCK"))),
            LocalPlanSlot(AdviceRole.TEAMMATE, 1, info("MAX"), listOf(info("SANDY"), info("COLT")))
        ), pendingEnemyPicks = 1)
        val rows = frostTeamRows(board.copy(myBlueSlot = 2), DraftAdvice(AdviceTurn.OPPONENT, localPlan = plan))
        assertEquals(listOf("MAX", "RICO", "SHELLY"), rows.map { it.key })
        assertEquals(listOf("SANDY", "COLT"), rows.first().alternatives)
        assertEquals(AdviceRole.TEAMMATE, rows.first().role)
        assertEquals(FrostTeamStage.CONDITIONAL, rows.first().stage)
        assertEquals(listOf("CHUCK"), rows[1].alternatives)
        assertEquals(FrostTeamStage.LOCKED, rows[2].stage)
    }

    @Test fun unavailableAdviceShowsOnlyKnownRoster() {
        val rows = frostTeamRows(board, DraftAdvice(AdviceTurn.OPPONENT))
        assertEquals(listOf(FrostTeamRow("SHELLY", null, FrostTeamStage.LOCKED)), rows)
    }
    @Test fun finishedOwnMarkerFollowsVerifiedSwapAndDisappearsDuringUncertainty() {
        val finished = board.copy(phase = DraftPhase.FINISHED,
            bluePicks = listOf("SHELLY", "MAX", "RICO"), redPicks = listOf("EMZ", "SPIKE", "GUS"),
            finalBlueSlots = listOf("SHELLY", "MAX", "RICO"))
        fun own(b: DraftSnapshot) = frostTeamRows(b, DraftAdvice(AdviceTurn.NOT_PICK)).singleOrNull { it.role == AdviceRole.OWN }?.key
        assertEquals("SHELLY", own(finished))
        assertNull(own(finished.copy(finalBlueSlots = listOf(null, null, null))))
        assertNull(own(finished.copy(finalBlueSlots = null)))
        val swapped = finished.copy(finalBlueSlots = listOf("RICO", "MAX", "SHELLY"))
        assertEquals("RICO", own(swapped))
        assertEquals("MAX", own(swapped.copy(myBlueSlot = 1)))
        assertEquals(finished.changeSignature, swapped.changeSignature)
        assertTrue(frostTeamRows(swapped, DraftAdvice(AdviceTurn.NOT_PICK)).all { it.stage == FrostTeamStage.LOCKED })
    }
}
