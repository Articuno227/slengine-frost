package com.slesdrafts.slengine.service

/**
 * One automatic collapse per finished draft. All state lives on the main thread.
 * The service drives the same edge-tab action as a manual minimize, not visibility.
 * Only a verified completed board followed by the end of the loading countdown or sustained absence can fire;
 * an incomplete draft, a transient missing frame or an open preparation board cannot.
 */
class MatchHiding {
    enum class Action { NONE, MINIMIZE, RESTORE }
    enum class CountdownVisual { VISIBLE, ABSENT, UNKNOWN }

    /** Capture reader can stop sampling the countdown once this cycle has been consumed. */
    val waitingForMatch: Boolean get() = !consumed
    /** A recognized countdown must be consumed even if Hide is disabled mid-countdown. */
    val waitingForCountdownEnd: Boolean get() = countdownSeen && !consumed

    @Volatile var autoMinimized = false
        private set
    @Volatile private var consumed = false
    private var armed = false
    private var seenDraft = false
    private var lastObservation: Long? = null
    private var goneSince: Long? = null
    @Volatile private var countdownSeen = false
    private var clearSince: Long? = null
    private var clearFrames = 0
    private var back = 0
    private var backSince = 0L

    /**
     * [draft] is any screen the analyzer still sees as a draft (even with an unread map);
     * [complete] and [named] come from the tracker after processing that picture.
     * [minimized] is the actual HUD state, including manual actions.
     */
    fun picture(
        draft: Boolean, complete: Boolean, nowMs: Long, on: Boolean,
        named: Boolean = true, minimized: Boolean = autoMinimized, matchStartCue: Boolean = false,
        countdownVisual: CountdownVisual = CountdownVisual.ABSENT,
    ): Action {
        if (autoMinimized && !minimized) autoMinimized = false
        // A single non-draft frame followed by capture silence is not continuous evidence.
        val previous = lastObservation
        if (previous != null && (nowMs < previous || nowMs - previous > MAX_GAP_MS)) interrupt()
        else if (previous != null && nowMs - previous > MAX_BOUNDARY_GAP_MS) clearBoundary()
        lastObservation = nowMs
        if (draft) {
            seenDraft = true
            goneSince = null
            clearBoundary()
            if (!complete) {
                if (++back == 1) backSince = nowMs
                // A new draft must be recognized, not a stray draft-like battle frame.
                if (back >= 2 && (named || nowMs - backSince >= UNNAMED_MS)) {
                    consumed = false
                    armed = false
                    countdownSeen = false
                    return restore(minimized)
                }
            } else {
                back = 0
                armed = true
            }
            return Action.NONE
        }
        back = 0
        // The last verified pick can complete on the first non-draft picture.
        if (complete && seenDraft) armed = true
        if (!complete || !armed || consumed) {
            goneSince = null
            clearBoundary()
            return Action.NONE
        }
        // The positive OCR cue proves the countdown has started, NOT that the fight has begun.
        if (matchStartCue) countdownSeen = true
        if (matchStartCue || countdownVisual == CountdownVisual.VISIBLE) {
            clearBoundary()
            goneSince = null // The old fallback must never fire over a visible countdown.
            return Action.NONE
        }
        if (countdownSeen) {
            if (countdownVisual != CountdownVisual.ABSENT) {
                clearBoundary()
                goneSince = null
                return Action.NONE
            }
            val first = clearSince ?: nowMs.also { clearSince = it }
            clearFrames++
            if (clearFrames < 2 || nowMs - first < BOUNDARY_CLEAR_MS) return Action.NONE
        } else {
            // No positive countdown text: retain the original conservative fallback.
            val since = goneSince ?: nowMs.also { goneSince = it }
            if (nowMs - since < PREPARE_MS) return Action.NONE
        }
        // Even an already manually minimized HUD consumes this match. It remains
        // manually controlled rather than being automatically expanded or collapsed again.
        consumed = true
        if (!on || minimized) return Action.NONE
        autoMinimized = true
        return Action.MINIMIZE
    }

    /** A manual button or notification action takes over the window for this match. */
    fun manualChanged() { autoMinimized = false }

    fun disabled(minimized: Boolean): Action = restore(minimized)

    private fun restore(minimized: Boolean): Action {
        val shouldRestore = autoMinimized && minimized
        autoMinimized = false
        return if (shouldRestore) Action.RESTORE else Action.NONE
    }

    private fun clearBoundary() {
        clearSince = null
        clearFrames = 0
    }

    /** Unknown frames, app foreground or a suspended capture cannot count towards the delay. */
    fun interrupt() {
        clearBoundary()
        goneSince = null
        lastObservation = null
        back = 0
        backSince = 0L
    }

    fun reset() {
        seenDraft = false
        lastObservation = null
        autoMinimized = false
        consumed = false
        armed = false
        countdownSeen = false
        clearBoundary()
        goneSince = null
        back = 0
        backSince = 0L
    }

    companion object {
        /** Keep the final preparation/loadout advice available (approximately 17 s). */
        const val PREPARE_MS = 18_000L
        const val UNNAMED_MS = 12_000L
        const val MAX_GAP_MS = 5_000L
        const val BOUNDARY_CLEAR_MS = 500L
        const val MAX_BOUNDARY_GAP_MS = 2_000L
    }
}
