package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*
import org.junit.Assert.*
import org.junit.Test

class TeamPlanTest {
    private val settings = SlengineSettings()
    private val single = DraftSnapshot("BELLESROCK", "", "KNOCKOUT", DraftPhase.PICK,
        TeamColor.BLUE, listOf("MANDY", "MAX"), listOf("NAJIA", "BERRY"), emptyList(), myBlueSlot = 2)
    private val duo = single.copy(bluePicks = listOf("MANDY"), myBlueSlot = 1)
    private fun request(d: DraftSnapshot) = EvaluationKey.of(d, settings, null, emptySet())
    private fun choice(key: String, partner: String? = null, reasons: List<String> = emptyList(),
                       chance: Double = .55) =
        PickRecommendation(key, BrawlerCatalog.displayName(key), chance, rawScore = chance,
            partnerKey = partner, reasons = reasons, nextPicks = listOf("COLT" to true, "RICO" to false))
    private fun evaluation(d: DraftSnapshot, vararg choices: PickRecommendation) =
        SlengineEvaluation(d.mapKey, .52, .8, d.currentTurnTeam, choices.toList(), emptyList(), requestKey = request(d))
    private fun state(d: DraftSnapshot, e: SlengineEvaluation? = null) =
        OverlayHudState(isLiveActive = true, snapshot = d, evaluation = e, settings = settings)

    @Test fun ownPickClassifiesRoleAndPreservesAttachedReasonWithoutInventedNext() {
        val rec = choice("BERRY", reasons = listOf("Not allowed test candidate"))
        val real = choice("DYNAMIKE", reasons = listOf("Reason from server", "  exact spacing "))
        val s = state(single, evaluation(single, rec, real))
        val advice = classifyDraftAdvice(s)
        val plan = advice.teamPlan(single)!!
        assertEquals(single.bluePicks, plan.locked.map { it.key })
        assertEquals(0, plan.unknownLockedRoles)
        val current = plan.current!!
        assertEquals(real.reasons, current.reasons)
        assertSame(real.reasons, current.reasons)
        assertEquals(AdviceRole.OWN, current.slots.single().role)
        assertEquals(BrawlerRole.THROWER, current.slots.single().brawlerRole)
        assertEquals(RoleCoverage.NOT_IN_KNOWN_LINEUP, current.slots.single().roleCoverage)
        assertFalse(current.provisional)
        assertTrue(current.hasCompositionEvidence)
        assertNull(plan.next) // Never reuse the response's hypothetical reply/nextPicks.
        assertSame(real, advice.currentRanked!!.picks.single())
    }

    @Test fun unknownRosterClassIsNeverInventedAndKnownPresentRoleIsRetained() {
        val d = single.copy(bluePicks = listOf("MANDY", "UNKNOWN_NEW_CHARACTER"))
        val plan = classifyDraftAdvice(state(d, evaluation(d, choice("PIPER")))).teamPlan(d)!!
        assertEquals(1, plan.unknownLockedRoles)
        assertNull(plan.locked.last().brawlerRole)
        assertEquals(BrawlerRole.SNIPER, plan.current!!.slots.single().brawlerRole)
        assertEquals(RoleCoverage.PRESENT, plan.current.slots.single().roleCoverage)
        val noEvidence = classifyDraftAdvice(state(d, evaluation(d, choice("UNKNOWN_OTHER")))).teamPlan(d)!!
        assertNull(noEvidence.current!!.slots.single().brawlerRole)
        assertEquals(RoleCoverage.UNKNOWN, noEvidence.current.slots.single().roleCoverage)
        assertFalse(noEvidence.current.hasCompositionEvidence)
    }

    @Test fun personalChoiceHasItsOwnReasonAndNeverRelabelsServerRank() {
        val top = choice("CHUCK", reasons = listOf("Server top reason"))
        val alternate = choice("LOU", reasons = listOf("Alternate reason"), chance = .54)
        val advice = classifyDraftAdvice(state(single, evaluation(single, top, alternate))).copy(
            personalOwn = PersonalPick(RankedAdvice(2, alternate), PersonalPickReason.LESS_COMFORTABLE))
        val plan = advice.teamPlan(single)!!
        val current = plan.current!!
        assertEquals("LOU", current.slots.single().key)
        assertEquals(alternate.reasons, current.reasons)
        assertEquals(PersonalPickReason.LESS_COMFORTABLE, current.personalReason)
        assertSame(top, advice.currentRanked!!.picks.first())
        assertSame(alternate, advice.rankedEntries[1].recommendation)
    }

    @Test fun pairAndUnknownOwnershipStayGroupFactsWithNoExtraAssignments() {
        val rec = choice("CHUCK", "LOU", listOf("Attached pair row reason"))
        val plan = classifyDraftAdvice(state(duo, evaluation(duo, rec))).teamPlan(duo)!!
        assertEquals(listOf(AdviceRole.OWN, AdviceRole.TEAMMATE), plan.current!!.slots.map { it.role })
        assertEquals(rec.reasons, plan.current.reasons)
        assertFalse(plan.current.incompletePair)
        assertFalse(plan.current.ownershipUnknown)
        val partial = classifyDraftAdvice(state(duo, evaluation(duo, choice("CHUCK")))).teamPlan(duo)!!
        assertTrue(partial.current!!.incompletePair)
        assertEquals(1, partial.current.slots.size)

        val unknown = duo.copy(myBlueSlot = null)
        val unclear = classifyDraftAdvice(state(unknown, evaluation(unknown, rec))).teamPlan(unknown)!!
        assertTrue(unclear.current!!.ownershipUnknown)
        assertTrue(unclear.current.slots.all { it.role == AdviceRole.UNKNOWN && it.blueSlot == null })
    }

    @Test fun observedForecastIsSeparateAndCoverageUsesOnlyConfirmedRoster() {
        val now = duo.copy(hoveringBlue = "CHUCK")
        val after = now.copy(hoveringBlue = null, bluePicks = listOf("MANDY", "CHUCK"))
        val current = choice("CHUCK", "LOU")
        val following = choice("LOU", reasons = listOf("Following board reason"))
        val s = state(now, evaluation(now, current)).copy(
            teamForecast = TeamForecast(now.changeSignature, after, evaluation(after, following)))
        val plan = classifyDraftAdvice(s).teamPlan(now)!!
        assertEquals(listOf("MANDY"), plan.locked.map { it.key })
        assertEquals(AdviceTiming.CURRENT, plan.current!!.timing)
        assertEquals(AdviceTiming.NEXT, plan.next!!.timing)
        assertTrue(plan.next.provisional)
        assertEquals(AdviceRole.TEAMMATE, plan.next.slots.single().role)
        assertEquals(following.reasons, plan.next.reasons)
        assertEquals(after.changeSignature, plan.next.boardSignature)
        val changed = now.copy(hoveringBlue = "COLT")
        assertNull(classifyDraftAdvice(s.copy(snapshot = changed)).teamPlan(changed)!!.next)
    }

    @Test fun opponentOrStaleAnswerCannotBecomeTeamPlanButLocalConditionalAdviceCan() {
        val now = duo.copy(redPicks = listOf("NAJIA"), myBlueSlot = 0, hoveringRed = "BERRY")
        val red = evaluation(now, choice("CHUCK"))
        assertNull(classifyDraftAdvice(state(now, red)).teamPlan(now))
        val after = now.copy(redPicks = listOf("NAJIA", "BERRY"), hoveringRed = null)
        val quick = QuickTeam(now.changeSignature, after, listOf("CHUCK", "LOU"), AdviceSource.LOCAL, request(after))
        val plan = classifyDraftAdvice(state(now, red).copy(quickTeam = quick)).teamPlan(now)!!
        assertNull(plan.current)
        assertEquals(AdviceSource.LOCAL, plan.next!!.source)
        assertTrue(plan.next.provisional)
        assertTrue(plan.next.reasons.isEmpty())
        assertTrue(plan.next.slots.all { it.role == AdviceRole.TEAMMATE })
        val stale = evaluation(single, choice("CHUCK")).copy(requestKey = request(duo))
        assertNull(classifyDraftAdvice(state(single, stale)).teamPlan(single))
        assertNull(classifyDraftAdvice(state(single, evaluation(single, choice("CHUCK"))))
            .teamPlan(single.copy(phase = DraftPhase.FINISHED)))
    }
}
