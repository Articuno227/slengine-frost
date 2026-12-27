package com.slesdrafts.slengine.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DraftPlanTest {
    private val blue = listOf("STU", "TICK", "COLT")
    private val red = listOf("RICO", "SURGE", "EDGAR")
    private fun cells(vararg p: Double) = p.toList().chunked(3).flatMapIndexed { i, r -> r.mapIndexed { j, v -> MatchupCell(blue[i], red[j], v) } }

    @Test fun theOwnDuelsAndTheMateInTrouble() {
        val plan = DraftPlan.of(cells(2.0, -1.4, .3, .2, .1, -3.0, 4.0, .0, -5.0), "STU")!!
        assertEquals(listOf(
            DraftPlan.Row(DraftPlan.Kind.TARGET, "RICO", null, 2.0),
            DraftPlan.Row(DraftPlan.Kind.AVOID, "SURGE", null, -1.4),
            DraftPlan.Row(DraftPlan.Kind.PROTECT, "COLT", "EDGAR", -5.0),
        ), plan.rows)
    }

    @Test fun nothingIsMadeUp() {
        assertNull(DraftPlan.of(cells(.9, -.9, .3, .2, .1, -.99, .4, .0, -.5), "STU"))
        assertNull(DraftPlan.of(emptyList(), "STU"))
        // Only the mate has a clear duel: no target is invented for the player.
        assertEquals(listOf(DraftPlan.Kind.PROTECT), DraftPlan.of(cells(.1, .1, .3, 3.0, .1, -2.0, .4, .0, -.5), "STU")!!.rows.map { it.kind })
    }

    @Test fun withoutTheOwnPlaceTheBestAndTheWorstDuelOfTheTeam() {
        for (own in listOf(null, "MORTIS")) {
            val plan = DraftPlan.of(cells(2.0, -1.4, .3, .2, .1, -3.0, 4.0, .0, -5.0), own)!!
            assertEquals(listOf(DraftPlan.Row(DraftPlan.Kind.TARGET, "RICO", "COLT", 4.0), DraftPlan.Row(DraftPlan.Kind.PROTECT, "COLT", "EDGAR", -5.0)), plan.rows)
        }
    }
}
