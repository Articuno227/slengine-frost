package com.slesdrafts.slengine.service

import com.slesdrafts.slengine.service.MatchHiding.Action
import com.slesdrafts.slengine.service.MatchHiding.CountdownVisual
import org.junit.Assert.*
import org.junit.Test

class MatchHidingTest {
    private val m = MatchHiding()
    private var minimized = false
    private var collapses = 0
    private var restores = 0

    /** Apply the same commands to the manual HUD state as the service does. */
    private fun picture(draft: Boolean, complete: Boolean, t: Long, on: Boolean = true, named: Boolean = true, cue: Boolean = false, visual: CountdownVisual = CountdownVisual.ABSENT): Action {
        val action = m.picture(draft, complete, t, on, named, minimized, cue, visual)
        when (action) {
            Action.MINIMIZE -> { assertFalse(minimized); minimized = true; collapses++ }
            Action.RESTORE -> { assertTrue(minimized); minimized = false; restores++ }
            Action.NONE -> Unit
        }
        return action
    }
    private fun run(draft: Boolean, complete: Boolean, from: Int, until: Int, on: Boolean = true, named: Boolean = true) {
        for (t in from * 1000L until until * 1000L step 200L) picture(draft, complete, t, on, named)
    }

    @Test fun countdownKeepsAdviceVisibleAndCollapsesOnlyAfterFightBegins() {
        run(true, false, 0, 5)
        run(true, true, 5, 23)
        assertEquals(Action.NONE, picture(false, true, 23_000, cue = true))
        assertEquals(Action.NONE, picture(false, true, 23_500, visual = CountdownVisual.VISIBLE))
        assertEquals(Action.NONE, picture(false, true, 24_000, visual = CountdownVisual.VISIBLE))
        assertEquals(Action.NONE, picture(false, true, 24_500))
        assertEquals(Action.NONE, picture(false, true, 24_700))
        assertEquals(Action.MINIMIZE, picture(false, true, 25_000))
        assertEquals(1, collapses)
        m.manualChanged()
        minimized = false
        assertEquals(Action.NONE, picture(false, true, 25_500, cue = true))
        run(false, true, 26, 60)
        assertFalse(minimized)
        assertEquals(1, collapses)
        run(true, false, 60, 61)
        run(true, true, 61, 75)
        assertEquals(Action.NONE, picture(false, true, 75_000, cue = true))
        assertEquals(Action.NONE, picture(false, true, 75_500))
        assertEquals(Action.MINIMIZE, picture(false, true, 76_000))
    }

    @Test fun countdownNeverCollapsesDuringDraftOrOnIncompleteOrDisabledBoard() {
        assertEquals(Action.NONE, picture(false, true, 0, cue = true))
        run(true, false, 1, 3)
        assertEquals(Action.NONE, picture(false, false, 3000, cue = true))
        assertEquals(Action.NONE, picture(true, true, 3500, cue = true))
        assertEquals(Action.NONE, picture(false, true, 4000, on = false, cue = true))
        assertTrue(m.waitingForCountdownEnd)
        assertEquals(Action.NONE, picture(false, true, 4500, on = false))
        assertEquals(Action.NONE, picture(false, true, 5000, on = false)) // consumed
        assertFalse(m.waitingForCountdownEnd)
        assertEquals(Action.NONE, picture(false, true, 5500, cue = true))
        assertFalse(minimized)
    }

    @Test fun unknownOcclusionGapAndFlashCannotConfirmCountdownEnded() {
        run(true, true, 0, 5)
        picture(false, true, 5_000, cue = true)
        picture(false, true, 5_500)
        assertEquals(Action.NONE, picture(false, true, 6_000, visual = CountdownVisual.UNKNOWN))
        assertEquals(Action.NONE, picture(false, true, 6_500))
        // A gap is not evidence of two sequential frames.
        assertEquals(Action.NONE, picture(false, true, 9_000))
        m.interrupt()
        assertEquals(Action.NONE, picture(false, true, 9_500))
        // A later visible countdown resets even multiple absent samples.
        assertEquals(Action.NONE, picture(false, true, 10_000, visual = CountdownVisual.VISIBLE))
        assertEquals(Action.NONE, picture(false, true, 10_500))
        assertEquals(Action.MINIMIZE, picture(false, true, 11_000))
    }

    @Test fun visualCountdownDelaysLegacyFallbackEvenWhenTextUnread() {
        run(true, true, 0, 5)
        run(false, true, 5, 23)
        assertEquals(Action.NONE, picture(false, true, 23_000, visual = CountdownVisual.VISIBLE))
        for (t in 23_500L until 30_000L step 500L)
            assertEquals(Action.NONE, picture(false, true, t, visual = CountdownVisual.VISIBLE))
        run(false, true, 30, 48)
        assertFalse(minimized)
        assertEquals(Action.MINIMIZE, picture(false, true, 48_000))
    }

    @Test fun hidesInTheMatchAndComesBackWithTheNextDraft() {
        run(false, false, 0, 60)
        assertFalse(minimized)
        run(true, false, 60, 70)
        run(true, true, 70, 90)
        assertFalse("still on the draft screen", minimized)
        run(false, true, 90, 108)
        assertFalse("final preparation stays open", minimized)
        run(false, true, 108, 110)
        assertTrue(minimized)
        assertEquals(1, collapses)
        assertEquals(Action.NONE, picture(true, false, 110_000))
        assertEquals(Action.RESTORE, picture(true, false, 110_200))
        assertFalse(minimized)
        assertEquals(1, restores)
        run(true, true, 111, 112)
        run(false, true, 112, 140)
        assertEquals(2, collapses)
    }

    @Test fun finalPreparationDoesNotBringItBack() {
        run(true, false, 0, 5)
        for (i in 0 until 150) picture(i % 7 > 3, true, 5_000L + i * 200L)
        assertFalse("draft-like preparation frames reset the timer", minimized)
        run(false, true, 35, 60)
        assertTrue(minimized)
        // Final preparation or false positive completed frames do not reopen it or re-arm it.
        for (i in 0 until 100) picture(i % 7 > 3, true, 60_000L + i * 200L)
        assertEquals(1, collapses)
        assertEquals(0, restores)
    }

    @Test fun oneOddPictureInAFight() {
        run(true, false, 0, 5)
        run(false, false, 5, 30)
        assertFalse("incomplete draft never minimizes", minimized)
        run(true, true, 30, 35)
        run(false, true, 35, 55)
        for (i in 0 until 20) picture(i % 2 == 0, false, 55_000L + i * 200L)
        assertTrue(minimized)
        assertEquals(1, collapses)
        assertEquals(0, restores)
    }

    @Test fun byHandAndSwitchedOff() {
        run(true, true, 0, 5)
        run(false, true, 5, 25)
        assertTrue(minimized)
        m.manualChanged()
        minimized = false
        run(false, true, 25, 90)
        assertFalse("manual reopening stays open even through more match frames", minimized)
        assertEquals(1, collapses)
        run(true, false, 90, 95)
        run(true, true, 95, 96)
        run(false, true, 96, 120)
        assertTrue(minimized)
        assertEquals(Action.RESTORE, m.disabled(minimized))
        minimized = false
        run(false, true, 120, 140, on = false)
        run(false, true, 140, 160)
        assertFalse("same match never collapses again", minimized)
        assertEquals(2, collapses)
    }

    @Test fun aFightThatLooksLikeADraftNamesNoMap() {
        run(true, true, 0, 5)
        run(false, true, 5, 30)
        for (i in 0 until 50) picture(true, false, 30_000L + i * 200L, named = false)
        assertTrue(minimized)
        repeat(2) { picture(true, false, 40_000L + it * 200L, named = true) }
        assertFalse(minimized)
    }

    @Test fun anUnreadableMapNameDoesNotHideTheWholeNextDraft() {
        run(true, true, 0, 5)
        run(false, true, 5, 30)
        for (i in 0..16) picture(true, false, 30_000L + i * 1_000L, named = false)
        assertFalse(minimized)
        assertEquals(1, restores)
    }

    @Test fun manuallyMinimizedBeforeTheMatchStaysManual() {
        run(true, true, 0, 5)
        minimized = true
        m.manualChanged()
        run(false, true, 5, 30)
        run(true, false, 30, 35)
        assertTrue(minimized)
        assertEquals(0, collapses)
        assertEquals(0, restores)
    }

    @Test fun captureSilenceAppForegroundAndNewBansDoNotCountTowardsCollapse() {
        run(true, true, 0, 5)
        picture(false, true, 5_000)
        // No intervening frames for 30 s: a fresh picture starts a fresh delay.
        picture(false, true, 35_000)
        assertFalse(minimized)
        run(false, true, 36, 45)
        m.interrupt() // own app in front or transient flash
        run(false, true, 70, 80)
        assertFalse(minimized)
        run(true, false, 80, 85, named = false)
        run(false, false, 85, 110)
        assertFalse(minimized)
        assertEquals(0, collapses)
    }

    @Test fun lastPickCanCompleteOnTheFirstNonDraftPicture() {
        run(true, false, 0, 5)
        run(false, true, 5, 26)
        assertTrue(minimized)
        assertEquals(1, collapses)
    }

    @Test fun disabledOptionDoesNotCollapseOrRetroactivelyCollapseWhenEnabledInMatch() {
        run(true, true, 0, 5, on = false)
        run(false, true, 5, 30, on = false)
        run(false, true, 30, 60)
        assertFalse(minimized)
        assertEquals(0, collapses)
    }
}
