package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*
import com.slesdrafts.slengine.service.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class StrictAdviceAdapterTest {
    private val settings = SlengineSettings(overlayStyle = OverlayStyle.PIP)
    private val own = DraftSnapshot("BELLESROCK", "", "KNOCKOUT", DraftPhase.PICK, TeamColor.BLUE,
        listOf("MANDY", "MAX"), listOf("NAJIA", "BERRY"), listOf("MORTIS"), myBlueSlot = 2)
    private fun state(d: DraftSnapshot = own) = OverlayHudState(isLiveActive = true, snapshot = d,
        settings = settings, strictLiveAdvice = true)
    private fun pick(k: String, p: String? = null) = PickRecommendation(k, k, .56, partnerKey = p)
    private fun server(s: OverlayHudState, d: DraftSnapshot = s.snapshot!!, vararg choices: PickRecommendation) =
        SlengineEvaluation(d.mapKey, .52, .8, d.currentTurnTeam, choices.toList(), emptyList(),
            requestKey = adviceRequestKey(s, d))

    @Test fun realLiveStateCannotRecoverAnUntaggedOrStalePickViaGridOrPip() {
        val s = state()
        val valid = server(s, choices = arrayOf(pick("CHUCK"), pick("LOU")))
        for (bad in listOf(valid.copy(requestKey = null), valid.copy(requestKey = adviceRequestKey(s,
            own.copy(bluePicks = listOf("MANDY", "RICO")))), valid.copy(activeTeam = TeamColor.RED))) {
            val broken = s.copy(evaluation = bad)
            assertNull(teamTip(broken))
            assertTrue(gridTips(broken).isEmpty())
            assertNull(pipChoice(broken))
        }
        val unverifiedLocal = s.copy(quickTeam = QuickTeam(own.changeSignature, own, listOf("CHUCK")))
        assertNull(teamTip(unverifiedLocal))
        assertTrue(gridTips(unverifiedLocal).isEmpty())
        assertNull(pipChoice(unverifiedLocal))
    }

    @Test fun normalOwnPickStillMarksAllRankedAlternativesAndPipUsesCurrentFirst() {
        val s = state()
        val ready = s.copy(evaluation = server(s, choices = arrayOf(pick("CHUCK"), pick("RICO"), pick("LOU"))))
        assertNull(teamTip(ready)) // existing personal ranking and build
        assertEquals(listOf("CHUCK", "RICO", "LOU"), gridTips(ready).keys.toList())
        assertEquals(GridMark.BEST, gridTips(ready).getValue("CHUCK").mark)
        assertEquals(GridMark.OTHER, gridTips(ready).getValue("RICO").mark)
        assertEquals("CHUCK", pipChoice(ready)?.key)
        assertNull(pipChoice(ready)?.team)
    }

    @Test fun confirmedTeamKeepsLargeBestAndNumberedVerifiedAlternatives() {
        val s = state(own.copy(myBlueSlot = 0))
        val ready = s.copy(evaluation = server(s, choices = arrayOf(
            pick("CHUCK"), pick("MANDY"), pick("RICO"), pick("LOU"))))
        val marks = gridTips(ready)
        assertEquals(GridMark.TEAM, marks.getValue("CHUCK").mark)
        assertEquals(GridMark.OTHER, marks.getValue("RICO").mark)
        assertEquals(3, marks.getValue("RICO").rank)
        assertEquals(4, marks.getValue("LOU").rank)
        assertFalse(marks.containsKey("MANDY"))
        assertSame(marks, gridTips(ready))
        val stale = ready.copy(evaluation = ready.evaluation!!.copy(requestKey = null))
        assertTrue(gridTips(stale).isEmpty())
    }

    @Test fun personalOwnTipDoesNotChangeServerRanksOrLeakToOtherRoles() {
        val base = state()
        val s = base.copy(settings = base.settings.copy(lessComfortableKeys = listOf("CHUCK")))
        val choices = arrayOf(pick("CHUCK").copy(winChance = .60), pick("LOU").copy(winChance = .59))
        val answer = server(s, choices = choices)
        assertEquals(adviceRequestKey(base, own), adviceRequestKey(s, own))
        val ready = s.copy(evaluation = answer)
        val advice = classifyDraftAdvice(ready)
        assertEquals("CHUCK", advice.current?.own?.key)
        assertEquals(listOf(1, 2), advice.rankedEntries.map { it.rank })
        assertEquals(answer.picks, advice.currentRanked?.picks)
        assertEquals("LOU", advice.personalOwn?.ranked?.recommendation?.key)
        assertEquals("YOU · PERSONAL", teamTip(ready)?.label)
        assertEquals("LOU", pipChoice(ready)?.key)
        assertEquals("PERSONAL", gridTips(ready).getValue("LOU").score)
        assertEquals(1, gridTips(ready).getValue("CHUCK").rank)

        val unknown = s.copy(snapshot = own.copy(myBlueSlot = null))
        val mate = s.copy(snapshot = own.copy(myBlueSlot = 0))
        for (other in listOf(unknown, mate)) {
            val otherAnswer = server(other, choices = choices)
            assertNull(classifyDraftAdvice(other.copy(evaluation = otherAnswer)).personalOwn)
        }
        assertNull(classifyDraftAdvice(ready.copy(evaluation = answer.copy(requestKey = null))).personalOwn)
    }

    @Test fun unknownOwnerIsNotTurnedIntoAnImperativePersonalPipSuggestion() {
        val s = state(own.copy(myBlueSlot = null))
        val ready = s.copy(evaluation = server(s, choices = arrayOf(pick("CHUCK"))))
        assertEquals("UNKNOWN", teamTip(ready)?.label)
        assertEquals(GridMark.TEAM, gridTips(ready).getValue("CHUCK").mark)
        assertEquals("Chuck", pipChoice(ready)?.label(true))
    }

    @Test fun currentActionTakesPrecedenceOverNextPreviewAndRetainedSourceIsDistinct() {
        val duo = own.copy(bluePicks = listOf("MANDY"), myBlueSlot = 1, hoveringBlue = "CHUCK")
        val s = state(duo)
        val next = duo.copy(bluePicks = listOf("MANDY", "CHUCK"), hoveringBlue = null)
        val ready = s.copy(evaluation = server(s, choices = arrayOf(pick("CHUCK", "LOU"))),
            teamForecast = TeamForecast(duo.changeSignature, next, server(s, next, pick("RICO"))))
        assertEquals("YOU + MATE", teamTip(ready)?.label)
        assertEquals(setOf("CHUCK", "LOU"), gridTips(ready).keys)
        assertEquals("CHUCK", pipChoice(ready)?.key)

        val confirmed = state(next)
        val retained = confirmed.copy(quickTeam = QuickTeam(next.changeSignature, next, listOf("LOU"),
            AdviceSource.RETAINED_SERVER_PAIR, adviceRequestKey(confirmed, next)))
        assertEquals("SUGGEST · RETAINED", teamTip(retained)?.label)
        assertEquals("RETAINED", gridTips(retained).getValue("LOU").score)
        assertEquals(GridMark.NEXT, gridTips(retained).getValue("LOU").mark)
    }

    @Test fun observedLocalNextNeverMarksOpponentRankingAsOwnPick() {
        val before = own.copy(bluePicks = listOf("MANDY"), redPicks = listOf("NAJIA"), myBlueSlot = 0,
            hoveringRed = "BERRY")
        val s = state(before)
        val after = before.copy(redPicks = listOf("NAJIA", "BERRY"), hoveringRed = null)
        val ready = s.copy(evaluation = server(s, choices = arrayOf(pick("BERRY"), pick("RICO"))),
            quickTeam = QuickTeam(before.changeSignature, after, listOf("CHUCK", "LOU"),
                AdviceSource.LOCAL, adviceRequestKey(s, after)))
        assertEquals("NEXT · TEAM · LOCAL", teamTip(ready)?.label)
        assertEquals(setOf("CHUCK", "LOU"), gridTips(ready).keys)
        assertEquals("LOCAL", gridTips(ready).getValue("CHUCK").score)
        assertEquals(GridMark.NEXT, gridTips(ready).getValue("CHUCK").mark)
    }

    @Test fun verifiedBanStillWorksButWrongRequestNeverMarksIt() {
        val board = own.copy(phase = DraftPhase.BAN, bluePicks = emptyList(), redPicks = emptyList())
        val s = state(board)
        val e = SlengineEvaluation(board.mapKey, .5, .8, board.currentTurnTeam, emptyList(),
            listOf(BanRecommendation("CHUCK", "Chuck", "Source reason", .4)), requestKey = adviceRequestKey(s, board))
        val good = s.copy(evaluation = e)
        assertEquals(GridMark.BAN, gridTips(good).getValue("CHUCK").mark)
        assertTrue(pipChoice(good)?.ban == true)
        val stale = good.copy(evaluation = e.copy(requestKey = adviceRequestKey(s, own)))
        assertTrue(gridTips(stale).isEmpty())
        assertNull(pipChoice(stale))
    }

    @Test fun explicitlyLegacySyntheticFixtureStillUsesOriginalAdapter() {
        val d = own.copy(myBlueSlot = 0)
        val fixture = state(d).copy(strictLiveAdvice = false, evaluation = SlengineEvaluation(
            d.mapKey, .52, .8, TeamColor.BLUE, listOf(pick("CHUCK")), emptyList()))
        assertEquals("SUGGEST", teamTip(fixture)?.label)
        assertEquals(setOf("CHUCK"), gridTips(fixture).keys)
    }
    @Test fun staleServerResultDoesNotSuppressVerifiedLocalFallbackInRealLiveFlow() = runBlocking {
        val duo = own.copy(bluePicks = listOf("MANDY"), myBlueSlot = 0)
        val before = duo.copy(redPicks = listOf("NAJIA"), hoveringRed = "BERRY")
        val s = state(before)
        val current = MutableStateFlow(s)
        val untagged = server(s, duo, pick("RICO", "COLT")).copy(requestKey = null)
        val flow = LiveTeamFlow(current, this, { false }, { _, _ -> listOf("CHUCK", "LOU") },
            { _, _, _, _ -> untagged })
        flow.prepare(duo, true)
        yield()
        assertNull(current.value.teamForecast)
        assertEquals(setOf("CHUCK", "LOU"), gridTips(current.value).keys)
        val promotion = flow.confirm(duo)
        assertNull(promotion.ready)
        current.value = current.value.copy(snapshot = duo, evaluation = untagged, quickTeam = promotion.quick, teamForecast = null)
        flow.prepare(null, false)
        assertEquals(setOf("CHUCK", "LOU"), gridTips(current.value).keys)
    }

}
