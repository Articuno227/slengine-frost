package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*
import org.junit.Assert.*
import org.junit.Test

class FinalGamePlanTest {
    private val blue = listOf("SURGE", "LOU", "MAX")
    private val red = listOf("EMZ", "MOE", "SPIKE")
    private val board = DraftSnapshot("HIDEOUT", "Hideout", "BOUNTY", DraftPhase.FINISHED, TeamColor.BLUE,
        blue, red, emptyList(), myBlueSlot = 0, finalBlueSlots = blue)
    private val cells = blue.flatMapIndexed { b, key ->
        red.mapIndexed { r, enemy -> MatchupCell(key, enemy, if (r == b) 2.0 else if (r == (b + 1) % 3) -2.0 else 0.0) }
    }
    private fun state(snap: DraftSnapshot = board): OverlayHudState {
        val bare = OverlayHudState(isLiveActive = true, snapshot = snap, strictLiveAdvice = true)
        return bare.copy(evaluation = SlengineEvaluation(snap.mapKey, .61, 1.0, null, emptyList(), emptyList(),
            matchups = MatchupSummary(0, 0, 0, cells = cells), requestKey = adviceRequestKey(bare, snap)))
    }

    @Test fun rowsHaveOwnFirstAndEvidenceBasedTargetsAvoidAndCover() {
        val plan = finalGamePlan(state())!!
        assertEquals(61, plan.winPercent)
        assertEquals(FinalGameRow("SURGE", BrawlerCatalog.info("SURGE")?.role, true, "EMZ", "MOE", "LOU", FinalMatchupOutlook.NEUTRAL), plan.rows.first())
        assertEquals(3, plan.rows.size)
        assertTrue(plan.rows.drop(1).none { it.own })
    }
    @Test fun permutationUsesSameBoardEvaluationButMovesPersonalRow() {
        val s = state()
        val changed = s.copy(snapshot = board.copy(finalBlueSlots = listOf("MAX", "LOU", "SURGE")))
        val plan = finalGamePlan(changed)!!
        assertEquals("MAX", plan.rows.first().key)
        assertTrue(plan.rows.first().own)
        assertEquals(61, plan.winPercent)
        assertEquals("SPIKE", plan.rows.first().target)
    }
    @Test fun ambiguousOwnershipNeverUsesChronologicalSlot() {
        val s = state()
        for (slots in listOf(null, listOf(null, null, null), listOf("SURGE", "SURGE", "MAX"))) {
            val plan = finalGamePlan(s.copy(snapshot = board.copy(finalBlueSlots = slots)))!!
            assertTrue(plan.rows.none { it.own })
            assertEquals(61, plan.winPercent)
            assertEquals("EMZ", plan.rows.first().target)
        }
    }
    @Test fun staleEvaluationShowsRolesButNoChanceOrDuelAdvice() {
        val s = state()
        val plan = finalGamePlan(s.copy(snapshot = board.copy(redPicks = listOf("EMZ", "MOE", "COLT"))))!!
        assertNull(plan.winPercent)
        assertTrue(plan.rows.all { it.target == null && it.avoid == null && it.cover == null })
    }
    @Test fun invalidOrSparseMatchupsDoNotInventAdvice() {
        val s = state()
        for (bad in listOf(cells.take(1), cells + cells.first(), cells + MatchupCell("COLT", "EMZ", 5.0),
            cells.map { it.copy(points = Double.NaN) }, cells.map { it.copy(points = .5) })) {
            val plan = finalGamePlan(s.copy(evaluation = s.evaluation!!.copy(matchups = MatchupSummary(0, 0, 0, cells = bad))))!!
            assertTrue(plan.rows.all { it.target == null && it.avoid == null && it.cover == null })
        }
    }
    @Test fun supportPriorityRequiresClearMatchupEvidence() {
        val s = state()
        val changed = cells.map {
            when (it.blueKey) {
                "SURGE" -> it.copy(points = -2.0)
                "LOU" -> it.copy(points = 2.0)
                else -> it
            }
        }
        val plan = finalGamePlan(s.copy(evaluation = s.evaluation!!.copy(matchups = MatchupSummary(0, 0, 0, cells = changed))))!!
        assertEquals(FinalMatchupOutlook.NEEDS_HELP, plan.rows[0].outlook)
        assertEquals(FinalMatchupOutlook.FAVORED, plan.rows[1].outlook)
        assertEquals(FinalMatchupOutlook.NEUTRAL, plan.rows[2].outlook)
    }
    @Test fun noPlanDuringPickOrUnreadableMap() {
        assertNull(finalGamePlan(state(board.copy(phase = DraftPhase.PICK))))
        assertNull(finalGamePlan(state().copy(mapUnreadable = true)))
    }
}
