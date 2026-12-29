package com.slesdrafts.slengine.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DraftPlanTest {
    private val blue = listOf("STU", "TICK", "COLT")
    private val red = listOf("RICO", "SURGE", "EDGAR")
    private fun cells(vararg p: Double) = p.toList().chunked(3).flatMapIndexed { i, r -> r.mapIndexed { j, v -> MatchupCell(blue[i], red[j], v) } }
    private fun DraftPlan.text() = pairs.joinToString(" ") { "${it.blue}>${it.red}" }

    /** Not everybody the best duel, but the best for the team: two cannot go on the same one. */
    @Test fun everybodyGetsSomebodyElse() {
        val plan = DraftPlan.of(cells(2.0, -1.4, .3, .2, .1, -3.0, 4.0, .0, -5.0), "STU")!!
        assertEquals("STU>EDGAR TICK>SURGE COLT>RICO", plan.text())
        assertEquals(listOf(true, false, false), plan.pairs.map { it.own })
        assertEquals("SURGE", plan.avoid)
    }

    @Test fun theOwnDuelComesFirst() {
        val plan = DraftPlan.of(cells(2.0, -1.4, .3, .2, .1, -3.0, 4.0, .0, -5.0), "COLT")!!
        assertEquals("COLT>RICO STU>EDGAR TICK>SURGE", plan.text())
        assertEquals("EDGAR", plan.avoid)
        assertEquals(true, plan.pairs[0].good)
    }

    @Test fun nobodyIsMarkedWithoutTheOwnPlace() {
        for (own in listOf(null, "MORTIS")) DraftPlan.of(cells(2.0, -1.4, .3, .2, .1, -3.0, 4.0, .0, -5.0), own)!!.let {
            assertEquals("STU>EDGAR TICK>SURGE COLT>RICO", it.text())
            assertNull(it.avoid)
            assertEquals(0, it.pairs.count { p -> p.own })
        }
    }

    @Test fun nothingIsMadeUp() {
        assertNull(DraftPlan.of(emptyList(), "STU"))
        assertNull(DraftPlan.of(cells(2.0, -1.4, .3, .2, .1, -3.0, 4.0, .0, -5.0).dropLast(1), "STU"))
        // Whoever goes on whom, it makes no difference: one is strong against all of them.
        assertNull(DraftPlan.of(cells(4.0, 4.1, 4.2, .1, .2, .0, -3.0, -3.0, -3.1), "STU"))
        // Only the mates have something to avoid.
        assertNull(DraftPlan.of(cells(.1, .1, .3, 3.0, .1, -2.0, .4, .0, -.5), "STU")!!.avoid)
    }
}
