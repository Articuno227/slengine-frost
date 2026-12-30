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
        val advice = classifyDraftAdvice(state(eval = enemy)) { d, _, pool -> t.suggestNextAllied(d, today, pool) }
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
        assertEquals(listOf("CHUCK"), t.suggestNextAllied(hovering, today)!!.slots.map { it.key })
        val oneEnemyLeft = board.copy(redPicks = listOf("COLT", "RICO"))
        val updated = t.suggestNextAllied(oneEnemyLeft, today)!!
        assertEquals(1, updated.pendingEnemyPicks)
        assertEquals(listOf("CHUCK"), updated.slots.map { it.key })
        val allBanned = board.copy(blueBans = listOf("RICO"), redBans = listOf("CHUCK", "LOU"))
        assertEquals(NextLocalUnavailable.INSUFFICIENT, t.suggestNextAllied(allBanned, today)?.unavailable)
    }

    @Test fun observedNextRankingTakesPriorityAndConditionalNeverPromotesToConfirmed() {
        val now = board.copy(redPicks = listOf("COLT", "RICO"), hoveringRed = "CHUCK")
        val after = now.copy(redPicks = listOf("COLT", "RICO", "CHUCK"), hoveringRed = null)
        val server = answer(after, "LOU")
        val prepared = state(now, answer(now, "CHUCK")).copy(teamForecast = TeamForecast(now.changeSignature, after, server))
        val advice = classifyDraftAdvice(prepared) { _, _, _ -> error("observed forecast must beat local conditional") }
        assertNull(advice.conditionalNext)
        assertEquals(AdviceSource.SERVER, advice.next?.source)
        assertEquals("LOU", advice.next?.teammates?.single()?.key)

        val confirmed = classifyDraftAdvice(state(after, server)) { _, _, _ -> error("not an opponent turn") }
        assertNull(confirmed.conditionalNext)
        assertEquals(AdviceTiming.CURRENT, confirmed.current?.timing)
        assertEquals("LOU", confirmed.current?.teammates?.single()?.key)
    }

    @Test fun missingExpiredOrInsufficientDataReturnsReasonWithoutInventingRankOrOwnership() {
        val t = table()
        val expired = LocalDate.parse("2027-01-09")
        assertEquals(NextLocalUnavailable.EXPIRED, t.suggestNextAllied(board, expired)?.unavailable)
        assertTrue(t.suggestNextAllied(board, expired)!!.slots.isEmpty())
        assertEquals(NextLocalUnavailable.NO_MAP, t.suggestNextAllied(board.copy(mapKey = "OTHER"), today)?.unavailable)
        assertEquals(NextLocalUnavailable.INSUFFICIENT,
            t.suggestNextAllied(board.copy(redPicks = listOf("BERRY")), today)?.unavailable)
        assertEquals(NextLocalUnavailable.INSUFFICIENT,
            t.suggestNextAllied(board.copy(redPicks = listOf("BELLE")), today)?.unavailable) // known but sparse on this map
        assertEquals(listOf(AdviceSlot("RICO", AdviceRole.OWN, 2)),
            t.suggestNextAllied(board.copy(myBlueSlot = 2), today)?.slots)
        assertNull(t.suggestNextAllied(board.copy(myBlueSlot = 3), today))
        assertNull(t.suggestNextAllied(board.copy(myBlueSlot = null), today))
        assertNull(t.suggestNextAllied(board.copy(bluePicks = emptyList()), today)) // invalid order/cannot know future owner
        val outdated = classifyDraftAdvice(state()) { d, _, pool -> t.suggestNextAllied(d, expired, pool) }
        assertEquals(NextLocalUnavailable.EXPIRED, outdated.conditionalNext?.unavailable)
        assertNull(outdated.teamPlan(board))
    }

    @Test fun localMemoReusesKnownBoardAcrossFramesButNotChangedHoverDateOrTable() {
        val t = table()
        fun ask(d: DraftSnapshot = board, day: LocalDate = today, data: RankedTable? = t) =
            RankedTable.nextAlliedUsing(d, settings, data, day)
        val first = ask()
        assertSame(first, ask(board.copy(mapRecognized = false, hoveringBlue = "LOU")))
        assertNotSame(first, ask(board.copy(hoveringRed = "RICO")))
        assertEquals(NextLocalUnavailable.EXPIRED, ask(day = LocalDate.parse("2027-01-09"))?.unavailable)
        assertEquals(NextLocalUnavailable.NO_DATA, ask(data = null)?.unavailable)
        assertNull(classifyDraftAdvice(state(board.copy(hoveringRed = "RICO"))) { _, _, _ -> first }.conditionalNext)
    }

    @Test fun ownNextIsConditionalAndRespectsKnownPoolWithoutReplacingEnemyRank() {
        val d = board.copy(myBlueSlot = 2)
        val t = table()
        val enemy = answer(d, "RICO", "CHUCK")
        val restricted = state(d, enemy).copy(settings = settings.copy(onlyFavorites = true, favoriteBrawlerKeys = listOf("LOU")))
        val advice = classifyDraftAdvice(restricted) { now, _, pool -> t.suggestNextAllied(now, today, pool) }
        assertNull(advice.current)
        assertNull(advice.next)
        assertEquals("RICO", advice.currentRanked?.picks?.first()?.key)
        val candidate = requireNotNull(advice.conditionalNext)
        assertEquals(listOf(AdviceSlot("LOU", AdviceRole.OWN, 2)), candidate.slots)
        assertEquals(d.changeSignature, candidate.boardSignature)
        val wrong = t.suggestNextAllied(d, today)
        assertNull(classifyDraftAdvice(restricted) { _, _, _ -> wrong }.conditionalNext)
        assertEquals(NextLocalUnavailable.OWN_POOL_UNKNOWN,
            classifyDraftAdvice(restricted.copy(settings = settings.copy(onlyPower11 = true))) { now, _, pool ->
                t.suggestNextAllied(now, today, pool)
            }.conditionalNext?.unavailable)
    }

    @Test fun mixedNextUsesOneProvenOwnAndASeparateLegalTeammateWithoutInventingEnemyPicks() {
        val t = table()
        // Blue first: B, R, R, B, B, R. The upcoming team duo includes the owner.
        val d = board.copy(firstPick = TeamColor.BLUE, bluePicks = listOf("MAX"),
            redPicks = emptyList(), myBlueSlot = 2)
        assertTrue(d.fitsOrder)
        val pool = ConditionalOwnPool.Eligible(setOf("CHUCK"))
        val pair = t.suggestNextAllied(d, today, pool)!!
        assertEquals(2, pair.pendingEnemyPicks)
        assertEquals(listOf(AdviceSlot("CHUCK", AdviceRole.OWN, 2),
            AdviceSlot("RICO", AdviceRole.TEAMMATE, 1)), pair.slots)
        val reverse = t.suggestNextAllied(d.copy(myBlueSlot = 1), today, pool)!!
        assertEquals(listOf(AdviceSlot("CHUCK", AdviceRole.OWN, 1),
            AdviceSlot("RICO", AdviceRole.TEAMMATE, 2)), reverse.slots)
        assertTrue(t.suggestNextAllied(d, today, ConditionalOwnPool.Unavailable)!!.slots.isEmpty())
        assertTrue(t.suggestNextAllied(d, today, ConditionalOwnPool.Eligible(emptySet()))!!.slots.isEmpty())
        // No feasible partner remains if all other candidates are banned.
        val blocked = d.copy(bans = listOf("RICO", "COLT", "SHELLY", "PIPER", "LOU"))
        assertTrue(t.suggestNextAllied(blocked, today, pool)!!.slots.isEmpty())
        val mateOnly = t.suggestNextAllied(d.copy(myBlueSlot = 0), today, ConditionalOwnPool.Unavailable)!!
        assertEquals(2, mateOnly.slots.size)
        assertTrue(mateOnly.slots.all { it.role == AdviceRole.TEAMMATE })
        assertNull(t.suggestNextAllied(d.copy(myBlueSlot = null), today, pool))
    }

    @Test fun enabledOwnFiltersNeverTreatMissingProfileOrEquipmentAsEligible() {
        val account = ConnectedAccount("SYNTHETIC", "Example", 0, null, null,
            mapOf("RICO" to 10, "CHUCK" to 11, "LOU" to 11, "PIPER" to 11), setOf("CHUCK"),
            brawlerBuffies = mapOf("CHUCK" to 2), brawlerMissing = mapOf("CHUCK" to "G", "RICO" to "g", "PIPER" to "g"))
        assertEquals(ConditionalOwnPool.Unrestricted, ConditionalOwnPool.from(settings, null))
        assertEquals(ConditionalOwnPool.Unavailable, ConditionalOwnPool.from(settings.copy(onlyPower11 = true), null))
        assertEquals(ConditionalOwnPool.Unavailable, ConditionalOwnPool.from(settings.copy(onlyFavorites = true), account))
        val both = settings.copy(onlyPower11 = true, onlyFavorites = true, favoriteBrawlerKeys = listOf("RICO", "LOU"))
        val own = ConditionalOwnPool.from(both, account)
        assertTrue(own.permits("LOU"))
        assertFalse(own.permits("RICO"))
        assertFalse(own.permits("CHUCK"))
        val equipped = ConditionalOwnPool.from(settings.copy(onlyPower11 = true, needGadget = true,
            needHypercharge = true, minBuffies = 2), account)
        assertTrue(equipped.permits("CHUCK"))
        assertFalse(equipped.permits("LOU")) // no explicit loadout or hypercharge evidence
        assertFalse(equipped.permits("PIPER")) // explicit gadget missing and no hypercharge/buffie proof
        assertFalse(equipped.permits("RICO"))
        val noGadgetEvidence = ConditionalOwnPool.from(settings.copy(needGadget = true), account.copy(brawlerMissing = emptyMap()))
        assertFalse(noGadgetEvidence.permits("LOU"))
        assertFalse(noGadgetEvidence.permits("CHUCK"))
    }

    @Test fun ownMemoInvalidatesWhenEligibilityChanges() {
        val d = board.copy(myBlueSlot = 2)
        val t = table()
        fun ask(pool: ConditionalOwnPool) = RankedTable.nextAlliedUsing(d, settings, t, today, pool)
        val first = ask(ConditionalOwnPool.Eligible(setOf("RICO")))
        assertSame(first, ask(ConditionalOwnPool.Eligible(setOf("RICO"))))
        val changed = ask(ConditionalOwnPool.Eligible(setOf("LOU")))
        assertNotSame(first, changed)
        assertEquals("LOU", changed?.slots?.single()?.key)
    }

    @Test fun noHoverDoesNotScheduleServerWorkOrChangeAnyRealBoard() = runBlocking {
        val state = MutableStateFlow(state())
        val flow = LiveTeamFlow(state, this, { false }, evaluate = { _, _, _, _ -> error("unexpected network") },
            prepareRaw = { _, _, _, _ -> error("unexpected network") })
        flow.prepare(null, false)
        assertEquals(board, state.value.snapshot)
        assertNull(state.value.quickTeam)
        assertNull(state.value.teamForecast)
        assertNotNull(classifyDraftAdvice(state.value) { d, _, pool -> table().suggestNextAllied(d, today, pool) }.conditionalNext)
    }
}
