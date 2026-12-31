package com.slesdrafts.slengine.service

import org.junit.Assert.*
import org.junit.Test

class MatchStartCueTest {
    @Test fun phraseOnlyInCountdownIsSufficientEvenWhenLargeDigitIsUnreadable() {
        assertTrue(MatchStartCue.matches(listOf("Match", "starts in", "1")))
        assertTrue(MatchStartCue.matches(listOf("MATCH STARTS IN 3")))
        assertTrue(MatchStartCue.matches(listOf("Match", "starts in")))
        assertTrue(MatchStartCue.matches(listOf("Match:", "starts", "in!")))
        for (bad in listOf(listOf("Final preparation", "1"), listOf("Win chance", "41%"),
            listOf("Match result"), listOf("Starts in 1"), listOf("Match starts now"), listOf("Match starts inside"), emptyList()))
            assertFalse(bad.toString(), MatchStartCue.matches(bad))
    }

    @Test fun pixelCueOnlyPromptsOcrOnTextAndDigitRegions() {
        val w = 960
        val h = 432
        val pixels = IntArray(w * h) { 0xff191419.toInt() }
        fun white(x0: Int, y0: Int, x1: Int, y1: Int) {
            for (y in y0 until y1) for (x in x0 until x1) pixels[y*w+x] = -1
        }
        assertFalse(MatchStartCue.looksPossible(pixels,w,h))
        white(820,384,850,400)
        assertFalse("the caption alone is not a likely countdown", MatchStartCue.looksPossible(pixels,w,h))
        white(917,367,935,418)
        assertTrue(MatchStartCue.looksPossible(pixels,w,h))
        assertFalse(MatchStartCue.looksPossible(IntArray(w*h) { -1 },w,h))
        assertFalse(MatchStartCue.looksPossible(IntArray(4),w,h))
    }

    @Test fun noProbeWithoutVerifiedRosterAndBoundedAfterDraft() {
        val probe = MatchStartProbe()
        assertFalse(probe.shouldProbe(true,true,0))
        probe.observeDraft(false)
        assertFalse(probe.shouldProbe(false,true,100))
        assertFalse(probe.shouldProbe(true,false,200))
        assertTrue("the final lock can be recognized on the first non-draft frame", probe.shouldProbe(true,true,250))
        probe.attempted(250,false)
        assertFalse(probe.shouldProbe(true,true,800-1))
        assertTrue(probe.shouldProbe(true,true,800))
        probe.attempted(800,true)
        assertFalse(probe.shouldProbe(true,true,1500))
        probe.observeDraft(true)
        assertFalse("late draft-like complete frame cannot restart OCR", probe.shouldProbe(true,true,2000))
        probe.observeDraft(false)
        probe.observeDraft(true)
        assertTrue(probe.shouldProbe(true,true,4000))
        probe.reset()
        assertFalse(probe.shouldProbe(true,true,5000))
    }

    @Test fun expensiveOcrBudgetAndTimeWindowAreBounded() {
        val probe = MatchStartProbe()
        probe.observeDraft(true)
        for (i in 0 until MatchStartProbe.MAX_ATTEMPTS) {
            val t = i * MatchStartProbe.INTERVAL_MS
            assertTrue(probe.shouldProbe(true,true,t))
            probe.attempted(t,false)
        }
        assertFalse(probe.shouldProbe(true,true,10_000))
        probe.reset()
        probe.observeDraft(true)
        assertTrue(probe.shouldProbe(true,true,0))
        assertFalse(probe.shouldProbe(true,true,MatchStartProbe.WINDOW_MS + 1))
    }
}
