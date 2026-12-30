package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.time.LocalDate

class ConditionalNextAdviceTest {
    private val today = LocalDate.parse("2026-12-30")
    private val settings = SlengineSettings()
    // Red first: R, B, B, R, R, B. The player already locked blue slot 1
    // (second blue slot); the very last pick belongs to a teammate.
    private val board = DraftSnapshot("PINBALLDREAMS", "Pinball Dreams", "BRAWLBALL", DraftPhase.PICK,
        TeamColor.RED, listOf("MAX", "PIPER"), listOf("COLT"), listOf("SHELLY"), myBlueSlot = 1)

    private fun table(): RankedTable {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { f ->
            f.writeInt(0x44435131)
            listOf("2026-12-17", "2027-01-09", "RICO,COLT,MAX,SHELLY,BELLE,PIPER,CHUCK,LOU", "PINBALLDREAMS")
                .forEach(f::writeUTF)
            listOf(500, 450, 400, 350, -32768, 300, 250, 200).forEach(f::writeShort)
            repeat(2 * 8 * 8) { f.writeShort(0) }
        }
        return RankedTable.read(bytes.toByteArray().inputStream())
    }

    private fun answer(d: DraftSnapshot, key: String, partner: String? = null) = SlengineEvaluation(
        d.mapKey, .52, .8, d.currentTurnTeam, listOf(PickRecommendation(key, key, .57, partnerKey = partner, rawScore = .58)),
        emptyList(), requestKey = EvaluationKey.of(d, settings, null, emptySet()))

    private fun state(d: DraftSnapshot = board, eval: SlengineEvaluation? = null) =
        OverlayHudState(isLiveActive = true, strictLiveAdvice = true, settings = settings, snapshot = d, evaluation = eval)

    @Test fun opponentDoublePickWithoutHoverShowsConditionalLastTeammateWithoutChangingEnemyRanks() {
        assertEquals(TeamColor.RED, board.currentTurnTeam)
        assertTrue(board.isDoublePickTurn)
        val t = table()
        val enemy = answer(board, "RICO", "CHUCK")
        val advice = classifyDraftAdvice(state(eval = enemy)) { d, _ -> t.suggestNextTeammate(d, today) }
        assertEquals(AdviceTurn.OPPONENT, advice.turn)
        assertSame(enemy, advice.currentRanked)
        assertSame(enemy.picks.first(), advice.rankedEntries.single().recommendation)
        assertNull(advice.current)
        assertNull(advice.next) // observed-next and current ranking are independent from this guess
        val conditional = requireNotNull(advice.conditionalNext)
        assertEquals(board.changeSignature, conditional.boardSignature)
        assertEquals(2, conditional.pendingEnemyPicks)
        assertEquals(listOf(AdviceSlot("RICO", AdviceRole.TEAMMATE, 2)), conditional.slots)
        assertNull(conditional.unavailable)
        val plan = requireNotNull(advice.teamPlan(board))
        assertEquals(listOf("MAX", "PIPER"), plan.locked.map { it.key })
        assertNull(plan.current)
        assertTrue(plan.next!!.knownBoardOnly)
        assertTrue(plan.next.reasons.isEmpty())
        assertEquals("RICO", plan.next.slots.single().key)
    }

    @Test fun currentEnemyHoverAndNewLocksCannotRemainConditionalCandidates() {
        val t = table()
        val hovering = board.copy(hoveringRed = "RICO")
        assertEquals(listOf("CHUCK"), t.suggestNextTeammate(hovering, today)!!.slots.map { it.key })
        val oneEnemyLeft = board.copy(redPicks = listOf("COLT", "RICO"))
        val updated = t.suggestNextTeammate(oneEnemyLeft, today)!!
        assertEquals(1, updated.pendingEnemyPicks)
        assertEquals(listOf("CHUCK"), updated.slots.map { it.key })
        val allBanned = board.copy(blueBans = listOf("RICO"), redBans = listOf("CHUCK", "LOU"))
        assertEquals(NextLocalUnavailable.INSUFFICIENT, t.suggestNextTeammate(allBanned, today)?.unavailable)
    }

    @Test fun observedNextRankingTakesPriorityAndConditionalNeverPromotesToConfirmed() {
        val now = board.copy(redPicks = listOf("COLT", "RICO"), hoveringRed = "CHUCK")
        val after = now.copy(redPicks = listOf("COLT", "RICO", "CHUCK"), hoveringRed = null)
        val server = answer(after, "LOU")
        val prepared = state(now, answer(now, "CHUCK")).copy(teamForecast = TeamForecast(now.changeSignature, after, server))
        val advice = classifyDraftAdvice(prepared) { _, _ -> error("observed forecast must beat local conditional") }
        assertNull(advice.conditionalNext)
        assertEquals(AdviceSource.SERVER, advice.next?.source)
        assertEquals("LOU", advice.next?.teammates?.single()?.key)

        val confirmed = classifyDraftAdvice(state(after, server)) { _, _ -> error("not an opponent turn") }
        assertNull(confirmed.conditionalNext)
        assertEquals(AdviceTiming.CURRENT, confirmed.current?.timing)
        assertEquals("LOU", confirmed.current?.teammates?.single()?.key)
    }

    @Test fun missingExpiredOrInsufficientDataReturnsReasonWithoutInventingRankOrOwnership() {
        val t = table()
        val expired = LocalDate.parse("2027-01-09")
        assertEquals(NextLocalUnavailable.EXPIRED, t.suggestNextTeammate(board, expired)?.unavailable)
        assertTrue(t.suggestNextTeammate(board, expired)!!.slots.isEmpty())
        assertEquals(NextLocalUnavailable.NO_MAP, t.suggestNextTeammate(board.copy(mapKey = "OTHER"), today)?.unavailable)
        assertEquals(NextLocalUnavailable.INSUFFICIENT,
            t.suggestNextTeammate(board.copy(redPicks = listOf("BERRY")), today)?.unavailable)
        assertEquals(NextLocalUnavailable.INSUFFICIENT,
            t.suggestNextTeammate(board.copy(redPicks = listOf("BELLE")), today)?.unavailable) // known but sparse on this map
        assertNull(t.suggestNextTeammate(board.copy(myBlueSlot = 2), today)) // own final pick, not teammate
        assertNull(t.suggestNextTeammate(board.copy(myBlueSlot = null), today))
        assertNull(t.suggestNextTeammate(board.copy(bluePicks = emptyList()), today)) // invalid order/cannot know future owner
        val outdated = classifyDraftAdvice(state()) { d, _ -> t.suggestNextTeammate(d, expired) }
        assertEquals(NextLocalUnavailable.EXPIRED, outdated.conditionalNext?.unavailable)
        assertNull(outdated.teamPlan(board))
    }

    @Test fun localMemoReusesKnownBoardAcrossFramesButNotChangedHoverDateOrTable() {
        val t = table()
        fun ask(d: DraftSnapshot = board, day: LocalDate = today, data: RankedTable? = t) =
            RankedTable.nextTeammateUsing(d, settings, data, day)
        val first = ask()
        assertSame(first, ask(board.copy(mapRecognized = false, hoveringBlue = "LOU")))
        assertNotSame(first, ask(board.copy(hoveringRed = "RICO")))
        assertEquals(NextLocalUnavailable.EXPIRED, ask(day = LocalDate.parse("2027-01-09"))?.unavailable)
        assertEquals(NextLocalUnavailable.NO_DATA, ask(data = null)?.unavailable)
        assertNull(classifyDraftAdvice(state(board.copy(hoveringRed = "RICO"))) { _, _ -> first }.conditionalNext)
    }

    @Test fun noHoverDoesNotScheduleServerWorkOrChangeAnyRealBoard() = runBlocking {
        val state = MutableStateFlow(state())
        val flow = LiveTeamFlow(state, this, { false }, evaluate = { _, _, _, _ -> error("unexpected network") },
            prepareRaw = { _, _, _, _ -> error("unexpected network") })
        flow.prepare(null, false)
        assertEquals(board, state.value.snapshot)
        assertNull(state.value.quickTeam)
        assertNull(state.value.teamForecast)
        assertNotNull(classifyDraftAdvice(state.value) { d, _ -> table().suggestNextTeammate(d, today) }.conditionalNext)
    }
}
