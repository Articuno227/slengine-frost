package com.slesdrafts.slengine.service

/**
 * The English versus/loading countdown is a positive screen cue, not just absence of the draft.
 * It sits at the bottom right with two white text lines and a large white numeral.
 * This cheap prefilter only decides whether local OCR is worthwhile; it cannot itself trigger a collapse.
 */
internal object MatchStartCue {
    const val LEFT = .78f
    const val TOP = .80f
    const val RIGHT = 1f
    const val BOTTOM = 1f

    private val countdown = Regex("""\bmatch\s+starts\s+in\b""", RegexOption.IGNORE_CASE)

    fun matches(lines: List<String>): Boolean = countdown.containsMatchIn(lines.joinToString(" ")
        .replace(Regex("[^a-zA-Z0-9]+"), " "))

    fun looksPossible(pixels: IntArray, width: Int, height: Int): Boolean {
        if (width < 320 || height < 160 || pixels.size < width.toLong() * height) return false

        fun hasWhiteOnDark(left: Float, top: Float, right: Float, bottom: Float, minWhite: Double): Boolean {
            val x0 = (left * width).toInt()
            val x1 = (right * width).toInt().coerceAtMost(width)
            val y0 = (top * height).toInt()
            val y1 = (bottom * height).toInt().coerceAtMost(height)
            var white = 0
            var dark = 0
            var total = 0
            val step = maxOf(1, width / 700)
            for (y in y0 until y1 step step) for (x in x0 until x1 step step) {
                val c = pixels[y * width + x]
                val r = c shr 16 and 255
                val g = c shr 8 and 255
                val b = c and 255
                val hi = maxOf(r, g, b)
                val lo = minOf(r, g, b)
                if (lo >= 200 && hi - lo <= 32) white++
                if (hi <= 75) dark++
                total++
            }
            return total > 0 && white >= total * minWhite && dark >= total * .12
        }
        return hasWhiteOnDark(LEFT, .84f, .945f, .995f, .02) &&
            hasWhiteOnDark(.945f, .82f, RIGHT, .995f, .07)
    }
}

/** Capture-worker budget, independent of the HUD's main-thread collapse state.
 * No OCR while drafting; after a verified roster only a bounded window and rate are allowed. */
internal class MatchStartProbe {
    private var seenDraft = false
    private var done = false
    private var started: Long? = null
    private var lastAttempt: Long? = null
    private var attempts = 0

    fun observeDraft(complete: Boolean) {
        seenDraft = true
        if (!complete) {
            done = false
            attempts = 0
            lastAttempt = null
        }
        started = null
    }

    fun shouldProbe(complete: Boolean, enabled: Boolean, nowMs: Long): Boolean {
        if (!complete || !seenDraft || done) return false
        val since = started ?: nowMs.also { started = it }
        if (!enabled || attempts >= MAX_ATTEMPTS || nowMs < since || nowMs - since > WINDOW_MS) return false
        val last = lastAttempt
        return last == null || nowMs - last >= INTERVAL_MS
    }

    /** Count only an actual OCR operation; cheap negative screen samples use no OCR budget. */
    fun attempted(nowMs: Long, matched: Boolean) {
        attempts++
        lastAttempt = nowMs
        if (matched) done = true
    }

    fun reset() {
        seenDraft = false
        done = false
        started = null
        lastAttempt = null
        attempts = 0
    }

    companion object {
        const val INTERVAL_MS = 550L
        const val MAX_ATTEMPTS = 8
        // Final preparation itself may be classified as non-draft. Allow time for that countdown.
        const val WINDOW_MS = 24_000L
    }
}
