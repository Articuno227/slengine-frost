package com.slesdrafts.slengine.vision

/**
 * Physical player rows can change after the sixth pick. Only their assignments change; the
 * draft chronology/grades and evaluated team roster must not be rewritten or reordered.
 */
internal class FinalBlueAssignments {
    var slots: List<String?> = UNKNOWN
        private set
    private var pending: List<String>? = null
    /** One strong, changed permutation needs a second look, not continuous fast capture. */
    val awaitingConfirmation: Boolean get() = pending != null
    private var prepVerified = false
    private var inPrep = false

    fun reset() {
        slots = UNKNOWN
        pending = null
        prepVerified = false
        inPrep = false
    }

    fun start(lockedBlue: List<String>) {
        reset()
        if (lockedBlue.size == 3 && lockedBlue.distinct().size == 3) slots = lockedBlue.toList()
    }

    /** A preparation frame is allowed to suggest only a permutation of the locked blue team,
     * never a new brawler. An ambiguous/swapped frame hides old personal instructions immediately. */
    fun read(readings: List<SlotReading>, lockedBlue: List<String>) {
        if (lockedBlue.size != 3 || lockedBlue.distinct().size != 3) {
            unreadable()
            return
        }
        val blue = readings.takeIf { it.size == 6 }?.take(3)
        // Existing verified roster narrows the candidates. Two strong, distinct
        // portraits uniquely constrain the third; accept its readable >= .66
        // match only as part of the complete permutation. Never guess a hidden
        // or absent portrait, and still require two frames for a change.
        val candidate = blue?.takeIf { rows -> rows.count { it.matchScore >= 0.80f } >= 2 }
            ?.mapNotNull { r ->
                r.matchedKey?.takeIf { !r.isEmpty && !r.isHidden && r.matchScore >= 0.66f }
            }?.takeIf { it.size == 3 && it.toSet() == lockedBlue.toSet() }
        val preparing = blue == null || readings.any { !it.isLocked && !it.isHidden }
        if (preparing) inPrep = true
        if (candidate == null) {
            unreadable()
            return
        }
        if (slots == candidate) {
            // A strong preparation read agrees with the already-confirmed lock positions.
            // No swap is pending, so do not blink the build out for an unchanged board.
            pending = null
            if (inPrep) prepVerified = true
            return
        }
        // A position swap needs two matching strong frames; a skin, an occlusion or a
        // duplicate match is not evidence. Do not show the previous owner's build in between.
        slots = UNKNOWN
        prepVerified = false
        if (pending == candidate) {
            slots = candidate
            prepVerified = inPrep
            pending = null
        } else pending = candidate
    }

    fun unreadable() {
        slots = UNKNOWN
        pending = null
        prepVerified = false
        inPrep = true
    }

    /** Once actually verified in preparation, leave the build visible through the match.
     * If the draft vanished before preparation was verified, no personal assignment is known. */
    fun leftDraft(): Boolean {
        pending = null
        if (prepVerified || slots == UNKNOWN) return false
        slots = UNKNOWN
        return true
    }

    private companion object {
        val UNKNOWN: List<String?> = listOf(null, null, null)
    }
}
