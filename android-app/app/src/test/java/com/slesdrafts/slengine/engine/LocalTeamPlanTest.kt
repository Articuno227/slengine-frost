package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*
import com.slesdrafts.slengine.service.CaptureWatch
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LocalTeamPlanTest {
    private val table = planTable()
    private val ban = DraftSnapshot("GEMFORT", "", "GEMGRAB", DraftPhase.BAN, TeamColor.BLUE,
        emptyList(), emptyList(), emptyList(), myBlueSlot = 2)
    private val pick = ban.copy(phase = DraftPhase.PICK)
    private val live = OverlayHudState(isLiveActive = true, strictLiveAdvice = true, snapshot = ban)

    private fun advice(state: OverlayHudState, day: LocalDate = planDay, data: RankedTable? = table) =
        classifyDraftAdviceUsing(state, data, day)
    private fun plan(d: DraftSnapshot, settings: SlengineSettings = live.settings) =
        advice(live.copy(snapshot = d, settings = settings)).localPlan

    private fun answer(s: OverlayHudState, vararg rows: PickRecommendation): SlengineEvaluation {
        val board = s.snapshot!!
        return SlengineEvaluation(board.mapKey, .52, .8, board.currentTurnTeam, rows.toList(),
            emptyList(), requestKey = adviceRequestKey(s, board))
    }

    private fun keys(plan: LocalTeamPlan) = plan.slots.flatMap { s ->
        listOf(s.primary.key) + s.alternatives.map { it.key }
    }

    @Test fun banTrioHasNineUniquePortraitKeysAndOnlyKnownAssignments() {
        val d = ban.copy(bans = listOf("8-bit", "SHELLY"), blueBans = listOf("Dyna", "SHELLY"),
            redBans = listOf("RICO", "bit"))
        val advice = advice(live.copy(snapshot = d))
        assertEquals(AdviceTurn.NOT_PICK, advice.turn)
        assertNull(advice.current)
        assertNull(advice.next)
        assertNull(advice.currentRanked)
        val team = advice.localPlan!!
        assertEquals(LocalPlanStage.BAN, team.stage)
        assertEquals(3, team.slots.size)
        assertTrue(team.slots.all { it.alternatives.size == 2 })
        assertEquals(9, keys(team).distinct().size)
        assertTrue(keys(team).none { it in setOf("8BIT", "SHELLY", "DYNAMIKE", "RICO") })
        assertEquals(2, team.slots.single { it.role == AdviceRole.OWN }.blueSlot)
        assertEquals(2, team.slots.count { it.role == AdviceRole.TEAMMATE && it.blueSlot == null })
        assertEquals(BrawlerRole.ANTI_TANK, team.slots.first().primary.role)
        val unknown = plan(d.copy(myBlueSlot = null))!!
        assertTrue(unknown.slots.all { it.role == AdviceRole.UNKNOWN && it.blueSlot == null })
        assertNull(plan(pick.copy(myBlueSlot = null)))
        assertNull(plan(pick.copy(myBlueSlot = 3)))
    }

    @Test fun invalidOrUnavailableBoardNeverUsesPreviousPlan() {
        assertNotNull(advice(live, LocalDate.parse("2026-12-17")).localPlan)
        assertNull(advice(live, LocalDate.parse("2026-12-16")).localPlan)
        assertNotNull(advice(live, LocalDate.parse("2027-01-08")).localPlan)
        assertNull(advice(live, LocalDate.parse("2027-01-09")).localPlan)
        assertNull(advice(live, data = null).localPlan)
        for (bad in listOf(live.copy(isLiveActive = false), live.copy(readingMap = true),
            live.copy(mapUnreadable = true), live.copy(captureProblem = CaptureWatch.Problem.BLACK),
            live.copy(settings = SlengineSettings(model = "pro")), live.copy(snapshot = null))) {
            assertNull(advice(bad).localPlan)
        }
        for (bad in listOf(ban.copy(mapKey = "OTHER"), ban.copy(bluePicks = listOf("PIPER")),
            pick.copy(phase = DraftPhase.FINISHED), pick.copy(redPicks = listOf("COLT")),
            pick.copy(remainingBlueSlot = 2), pick.copy(bluePicks = listOf("DYNA"),
                redPicks = listOf("DYNAMIKE", "GUS")), pick.copy(bluePicks = listOf("COLT"),
                redPicks = listOf("BO", "GUS"), redBans = listOf("COLT")))) assertNull(plan(bad))
    }

    @Test fun ownerFiltersApplyToEveryOwnSubstituteAndNeverConstrainTeammates() {
        val account = ConnectedAccount("", "", 0, null, null, mapOf("RICO" to 10, "COLT" to 11,
            "FRANK" to 11, "BO" to 11, "MAX" to 11, "PIPER" to 11), setOf("COLT", "FRANK", "BO", "MAX"))
        val filters = SlengineSettings(onlyFavorites = true, onlyPower11 = true, needHypercharge = true,
            favoriteBrawlerKeys = listOf("RICO", "COLT", "FRANK", "BO", "PIPER"))
        val state = live.copy(settings = filters, account = account)
        val team = advice(state).localPlan!!
        val own = team.slots.single { it.role == AdviceRole.OWN }
        assertEquals("COLT", own.primary.key)
        assertEquals(listOf("FRANK", "BO"), own.alternatives.map { it.key })
        assertTrue(team.slots.any { it.role == AdviceRole.TEAMMATE && it.primary.key == "RICO" })
        assertNull(plan(ban, filters))
        assertNull(plan(pick.copy(myBlueSlot = 0), filters))
        assertEquals(AdviceRole.TEAMMATE, plan(pick, filters)!!.slots.single().role)
        val onlyOne = filters.copy(favoriteBrawlerKeys = listOf("BO"))
        val constrained = advice(state.copy(settings = onlyOne)).localPlan!!
        assertTrue(constrained.slots.single { it.role == AdviceRole.OWN }.alternatives.isEmpty())
        val mixed = pick.copy(firstPick = TeamColor.RED, redPicks = listOf("GUS"), myBlueSlot = 1)
        val duo = advice(state.copy(snapshot = mixed)).localPlan!!
        assertEquals(listOf(1, 0), duo.slots.map { it.blueSlot })
        assertEquals(listOf("COLT", "RICO"), duo.slots.map { it.primary.key })
        assertTrue(duo.slots.all { it.alternatives.size == 2 })
        val reversed = mixed.copy(bluePicks = listOf("COLT"), remainingBlueSlot = 0)
        val remaining = plan(reversed, filters)!!.slots.single()
        assertEquals(AdviceRole.TEAMMATE, remaining.role)
        assertEquals(0, remaining.blueSlot)
        assertNull(plan(reversed.copy(myBlueSlot = 0), filters))
    }

    @Test fun displayedPairAndPersonalChoiceRemainAnchorsWithoutChangingServerRanks() {
        val duo = pick.copy(bluePicks = listOf("SHELLY"), redPicks = listOf("MAX", "PIPER"))
        val s = live.copy(snapshot = duo)
        val top = PickRecommendation("BO", "Bo", .60, partnerKey = "DYNA")
        val second = PickRecommendation("CHUCK", "Chuck", .57, partnerKey = "LOU")
        val e = answer(s, top, second)
        val view = advice(s.copy(evaluation = e))
        assertSame(e, view.currentRanked)
        assertSame(top, view.rankedEntries.first().recommendation)
        assertSame(second, view.rankedEntries.last().recommendation)
        val team = view.localPlan!!
        assertEquals(AdviceSource.SERVER, team.primarySource)
        assertEquals(LocalPlanStage.CURRENT, team.stage)
        assertEquals(listOf("BO", "DYNAMIKE"), team.slots.map { it.primary.key })
        assertEquals(listOf(2, 1), team.slots.map { it.blueSlot })
        assertTrue(team.slots.first().alternatives.none { it.role == BrawlerRole.THROWER })
        assertTrue(team.slots.all { it.alternatives.size == 2 })
        assertEquals(6, keys(team).distinct().size)
        assertTrue(keys(team).none { it in duo.bluePicks + duo.redPicks })
        val partial = answer(s, top.copy(partnerKey = null))
        assertEquals("BO", advice(s.copy(evaluation = partial)).localPlan!!.slots.single().primary.key)
        val personal = live.copy(snapshot = pick.copy(myBlueSlot = 0),
            settings = SlengineSettings(lessComfortableKeys = listOf("BO")))
        val real = answer(personal, top.copy(partnerKey = null), second.copy(partnerKey = null, winChance = .59))
        val mine = advice(personal.copy(evaluation = real))
        assertEquals("CHUCK", mine.localPlan!!.slots.single().primary.key)
        assertSame(real, mine.currentRanked)
        assertEquals("BO", mine.current!!.own!!.key)
        val stale = advice(personal.copy(evaluation = e))
        assertNull(stale.currentRanked)
        assertEquals(AdviceSource.LOCAL, stale.localPlan!!.primarySource)
    }

    @Test fun redTurnAndObservedNextAreAlwaysConditionalAndNeverCreateAnEnemyLock() {
        val red = pick.copy(bluePicks = listOf("MAX"), hoveringRed = "RICO")
        val s = live.copy(snapshot = red)
        val e = answer(s, PickRecommendation("LOU", "Lou", .6))
        val a = advice(s.copy(evaluation = e))
        assertSame(e, a.currentRanked)
        assertNull(a.current)
        assertNull(a.next)
        val team = a.localPlan!!
        assertEquals(LocalPlanStage.CONDITIONAL, team.stage)
        assertEquals(2, team.pendingEnemyPicks)
        assertEquals(a.conditionalNext!!.slots.map { it.key }, team.slots.map { it.primary.key })
        assertFalse("RICO" in keys(team))
        assertTrue(red.redPicks.isEmpty())
        val before = red.copy(redPicks = listOf("GUS"), hoveringRed = null)
        val after = before.copy(redPicks = listOf("GUS", "RICO"))
        val server = answer(s.copy(snapshot = after), PickRecommendation("BO", "Bo", .6, partnerKey = "LOU"))
        val observed = advice(s.copy(snapshot = before, teamForecast = TeamForecast(before.changeSignature, after, server)))
        val preview = observed.localPlan!!
        assertEquals(1, preview.pendingEnemyPicks)
        assertEquals(LocalPlanStage.CONDITIONAL, preview.stage)
        assertEquals(AdviceSource.SERVER, preview.primarySource)
        assertFalse("RICO" in keys(preview))
        assertEquals(listOf("BO", "LOU"), preview.slots.map { it.primary.key })
        val locked = advice(s.copy(snapshot = after))
        assertNull(locked.currentRanked)
        assertEquals(LocalPlanStage.CURRENT, locked.localPlan!!.stage)
        assertEquals(AdviceSource.LOCAL, locked.localPlan.primarySource)
        assertNull(plan(red.copy(myBlueSlot = null)))
    }

    @Test fun tradeoffNeedsTwoComparableSingleRowsWithRealOpenCounters() {
        val s = live.copy(snapshot = pick)
        val a = PickRecommendation("RICO", "Rico", .61, chanceAfter = .58,
            lastPickDanger = DangerWarning("DYNA", "Dynamike", 1.2))
        val b = PickRecommendation("COLT", "Colt", .60, chanceAfter = .63,
            lastPickDanger = DangerWarning("PIPER", "Piper", 2.5))
        val raw = answer(s, a, b)
        val view = advice(s.copy(evaluation = raw))
        assertSame(raw, view.currentRanked)
        assertEquals(PickTradeoff("RICO", "COLT", "PIPER"), view.localPlan!!.tradeoff)
        for (bad in listOf(b.copy(lastPickDanger = null), b.copy(chanceAfter = null),
            b.copy(chanceAfter = .58), b.copy(chanceAfter = 1.1),
            b.copy(lastPickDanger = DangerWarning("PIPER", "", 0.0)),
            b.copy(lastPickDanger = DangerWarning("PIPER", "", Double.NaN)),
            b.copy(lastPickDanger = DangerWarning("PIPER", "", 2.5, "LOU")),
            b.copy(lastPickDanger = DangerWarning("PIPER", "", 1.2)))) {
            val e = answer(s, a, bad).copy(dangerWarning = b.lastPickDanger)
            val local = advice(s.copy(evaluation = e)).localPlan!!
            assertNull(local.tradeoff)
            assertSame(view.localPlan.slots, local.slots) // Evidence changes don't rerun lineup search.
        }
        val reversed = advice(s.copy(evaluation = answer(s, b, a)))
        assertEquals(view.localPlan.tradeoff, reversed.localPlan!!.tradeoff)
        assertNotSame(view.localPlan.slots, reversed.localPlan.slots)
        val duplicate = answer(s, a, b, b)
        assertNull(advice(s.copy(evaluation = duplicate)).localPlan!!.tradeoff)
        val banned = s.copy(snapshot = pick.copy(redBans = listOf("PIPER")))
        assertNull(advice(banned.copy(evaluation = answer(banned, a, b))).localPlan!!.tradeoff)
        val last = s.copy(snapshot = pick.copy(firstPick = TeamColor.RED, bluePicks = listOf("MAX", "GUS"),
            redPicks = listOf("BO", "SHELLY", "FRANK")))
        assertNull(advice(last.copy(evaluation = answer(last, a, b))).localPlan!!.tradeoff)
        val duo = s.copy(snapshot = pick.copy(firstPick = TeamColor.RED, redPicks = listOf("GUS")))
        assertNull(advice(duo.copy(evaluation = answer(duo, a.copy(partnerKey = "MAX"), b))).localPlan!!.tradeoff)
        assertNull(plan(ban)!!.tradeoff)
        assertNull(plan(pick.copy(bluePicks = listOf("SHELLY")))!!.tradeoff)
    }

    @Test fun cacheUsesOnlyRelevantFactsAndDoesNotHoldAnOldTable() {
        val d = ban.copy(bans = listOf("DYNA", "GUS"))
        val first = plan(d)!!.slots
        val same = live.copy(snapshot = d.copy(bans = listOf("GUS"), redBans = listOf("DYNAMIKE", "GUS"),
            mapRecognized = false, hoveringBlue = "PIPER", hoveringRed = "MAX"), diagnosticText = "another frame",
            settings = SlengineSettings(overlayNames = false))
        assertSame(first, advice(same, planDay.plusDays(1)).localPlan!!.slots)
        assertNotSame(first, advice(same, data = planTable()).localPlan!!.slots)
        val changed = plan(d.copy(blueBans = listOf("RICO")))!!
        assertNotSame(first, changed.slots)
        assertFalse("RICO" in keys(changed))
        val mate = plan(pick)!!.slots
        assertSame(mate, plan(pick, SlengineSettings(onlyPower11 = true))!!.slots)
        val red = pick.copy(bluePicks = listOf("MAX"))
        val future = plan(red)!!
        val hover = plan(red.copy(hoveringRed = future.slots.first().primary.key))!!
        assertNotSame(future.slots, hover.slots)
        assertFalse(future.slots.first().primary.key in keys(hover))
    }
}
