package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.engine.PersonalMatchNotebook.Outcome
import org.junit.Assert.*
import org.junit.Test

class MatchOutcomeReaderTest {
    private val board = MatchOutcomeAnchor(1, "map|A,B,C|D,E,F", 100L, "A")
    @Test fun exactFinalLabelsNotRoundBannersOrUnrelatedText() {
        assertEquals(Outcome.WIN, MatchOutcomeCue.headline(listOf("Victory!")))
        assertEquals(Outcome.LOSS, MatchOutcomeCue.headline(listOf("DEFEAT")))
        assertEquals(Outcome.DRAW, MatchOutcomeCue.headline(listOf("Draw!")))
        assertNull(MatchOutcomeCue.headline(listOf("Round won", "Victory in round 1")))
        assertNull(MatchOutcomeCue.headline(listOf("Victory!", "Defeat")))
        assertNull(MatchOutcomeCue.headline(listOf("Player name VictoryKing")))
        assertFalse(MatchOutcomeCue.isFinalFooter(listOf("Continue", "Round 2")))
        assertFalse(MatchOutcomeCue.isFinalFooter(listOf("Exit to lobby soon")))
        assertTrue(MatchOutcomeCue.isFinalFooter(listOf("Exit")))
        assertTrue(MatchOutcomeCue.isFinalFooter(listOf("Play again")))
        assertTrue(MatchOutcomeCue.isFinalFooter(listOf("Ranked", "Continue")))
    }

    @Test fun requiresConsentCountdownCompleteSavedBoardAndTwoConsistentFinalScreens() {
        val r = MatchOutcomeReader()
        r.observe(false, false, true, board, true, 0)
        assertFalse(r.shouldProbe(20_000, false, true, false))
        r.observe(true, false, true, board, false, 1_000)
        assertFalse(r.shouldProbe(20_000, false, true, true))
        r.observe(true, true, true, board, true, 2_000) // still a draft
        assertFalse(r.shouldProbe(20_000, false, true, true))
        r.observe(true, false, true, board, true, 3_000)
        assertFalse(r.shouldProbe(12_000, false, true, true))
        assertTrue(r.shouldProbe(13_000, false, true, true))
        assertNull(r.accept(13_000, Outcome.WIN, false))
        assertFalse(r.shouldProbe(13_100, false, true, true))
        assertTrue(r.shouldProbe(15_000, false, true, true))
        assertNull(r.accept(15_000, Outcome.WIN, true))
        assertTrue(r.shouldProbe(17_000, false, true, true))
        val hint = r.accept(17_000, Outcome.WIN, true)!!
        assertEquals(MatchOutcomeReader.Hint(100L, board.signature, "A", Outcome.WIN), hint)
        assertFalse(r.shouldProbe(20_000, false, true, true))
        assertNull(r.accept(20_000, Outcome.WIN, true))
    }

    @Test fun conflictingOrMissingReadAndNewDraftNeverLeakOldHints() {
        val r = MatchOutcomeReader()
        r.observe(true, false, true, board, true, 0)
        assertNull(r.accept(10_000, Outcome.WIN, true))
        assertNull(r.accept(12_000, Outcome.LOSS, true))
        assertNull(r.accept(14_000, null, false))
        assertNull(r.accept(16_000, Outcome.LOSS, true))
        r.observe(true, true, false, board.copy(runId = 2), false, 17_000)
        assertNull(r.accept(18_000, Outcome.LOSS, true))
        r.observe(true, false, true, board.copy(runId = 2), false, 19_000)
        assertFalse(r.shouldProbe(30_000, false, true, true))
    }

    @Test fun missingSavedDraftAndUnknownOwnerAreNeverInvented() {
        val r = MatchOutcomeReader()
        r.observe(true, false, true, board.copy(savedAt = null, ownKey = null), true, 0)
        assertFalse(r.shouldProbe(10_000, false, true, true))
        r.observe(true, false, true, board.copy(ownKey = "B"), false, 12_000)
        assertTrue(r.shouldProbe(12_000, false, true, true))
        assertNull(r.accept(12_000, Outcome.DRAW, true))
        val hint = r.accept(14_000, Outcome.DRAW, true)!!
        assertNull(hint.ownKey)
        assertEquals(100L, hint.timeMs)
    }

    @Test fun titlePrefilterRequiresTallWhiteInkAndIsBounded() {
        val w = 960; val h = 432
        val pixels = IntArray(w * h) { 0xff0a1822.toInt() }
        assertFalse(MatchOutcomeCue.hasHeadlineInk(pixels, w, h))
        for (y in 20..45) for (x in 320..540) if ((x / 6) % 2 == 0) pixels[y*w+x] = -1
        assertTrue(MatchOutcomeCue.hasHeadlineInk(pixels,w,h))
        assertFalse(MatchOutcomeCue.hasHeadlineInk(IntArray(5),w,h))
    }
}
