package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.engine.PersonalMatchNotebook.Outcome

/** Only exact end-screen labels. Round-won banners alone never establish a completed match. */
internal object MatchOutcomeCue {
    private fun normalized(text: String) = text.uppercase(java.util.Locale.ROOT).filter { it in 'A'..'Z' }
    fun headline(lines: List<String>): Outcome? {
        val matches = lines.mapNotNull { line ->
            when (normalized(line)) {
                "VICTORY", "MATCHWON" -> Outcome.WIN
                "DEFEAT", "MATCHLOST" -> Outcome.LOSS
                "DRAW", "MATCHDRAW" -> Outcome.DRAW
                else -> null
            }
        }.distinct()
        return matches.singleOrNull()
    }

    fun isFinalFooter(lines: List<String>): Boolean {
        val words = (lines.map(::normalized) + lines.zipWithNext { a, b -> normalized("$a $b") }).toSet()
        return "PLAYAGAIN" in words || "EXIT" in words || "RETURNTOLOBBY" in words ||
            ("CONTINUE" in words && words.any { it == "RANKED" || it.startsWith("RANKPOINTS") })
    }

    /** Cheap, bounded sampled white-ink gate for a large result title, not a classifier.
     * Never OCR every battle frame. Normalized coordinates cover the top banner area. */
    fun hasHeadlineInk(pixels: IntArray, width: Int, height: Int): Boolean {
        if (width < 64 || height < 64 || pixels.size < width.toLong() * height) return false
        val x0 = (width * .02).toInt()
        val x1 = (width * .98).toInt()
        val y1 = (height * .32).toInt()
        val step = maxOf(1, width / 480)
        var streak = 0
        for (y in 0 until y1 step step) {
            var count = 0; var left = width; var right = 0
            for (x in x0 until x1 step step) {
                val p = pixels[y * width + x]
                val r = p ushr 16 and 255; val g = p ushr 8 and 255; val b = p and 255
                if (minOf(r,g,b) >= 210 && maxOf(r,g,b) - minOf(r,g,b) <= 30) {
                    count++; left = minOf(left,x); right = maxOf(right,x)
                }
            }
            streak = if (count * step >= width * .018 && right - left >= width * .075) streak + step else 0
            if (streak >= maxOf(5, (height * .026).toInt())) return true
        }
        return false
    }
}

/** Immutable provenance for one live draft. Does not contain a player name or tag. */
internal data class MatchOutcomeAnchor(val runId: Int, val signature: String, val savedAt: Long?, val ownKey: String?)

/** In-memory, worker-only state. Only a recognized match start arms it; two consistent
 * final-screen readings are necessary. It never stores an outcome or contacts a server. */
internal class MatchOutcomeReader {
    internal data class Hint(val timeMs: Long, val signature: String, val ownKey: String?, val outcome: Outcome)
    private var anchor: MatchOutcomeAnchor? = null
    private var started = 0L
    private var lastProbe: Long? = null
    private var reading: Outcome? = null
    private var readingAt = 0L
    private var consumed = false

    fun observe(enabled: Boolean, draft: Boolean, complete: Boolean, board: MatchOutcomeAnchor?, countdown: Boolean, now: Long) {
        if (!enabled || !complete || board == null || (anchor != null &&
                (anchor?.runId != board.runId || anchor?.signature != board.signature))) {
            reset()
        }
        if (!enabled || !complete || board == null) return
        if (countdown && !draft && anchor == null) {
            anchor = board; started = now
        }
        val existing = anchor ?: return
        if (existing.savedAt == null && board.savedAt != null) anchor = existing.copy(savedAt = board.savedAt)
        if (draft) { reading = null; readingAt = 0L }
        if (now < started || now - started > MAX_MATCH_MS) { consumed = true; reading = null }
    }

    /** One bounded probe window, only after a recognized start and a valid saved row. */
    fun shouldProbe(now: Long, draft: Boolean, complete: Boolean, enabled: Boolean): Boolean {
        if (!enabled || draft || !complete || consumed || anchor?.savedAt == null ||
            now < started + MIN_MATCH_MS || now - started > MAX_MATCH_MS) return false
        val last = lastProbe
        if (last != null && now - last < PROBE_MS) return false
        lastProbe = now
        return true
    }

    fun accept(now: Long, outcome: Outcome?, finalFooter: Boolean): Hint? {
        val a = anchor ?: return null
        val row = a.savedAt ?: return null
        if (consumed || now < started + MIN_MATCH_MS || now - started > MAX_MATCH_MS) return null
        if (outcome == null || !finalFooter) { reading = null; readingAt = 0L; return null }
        if (reading != outcome || now < readingAt || now - readingAt > MAX_REPEAT_MS) {
            reading = outcome; readingAt = now; return null
        }
        if (now - readingAt < MIN_REPEAT_MS) return null
        consumed = true
        return Hint(row, a.signature, a.ownKey, outcome)
    }

    fun reset() {
        anchor = null; started = 0L; lastProbe = null; reading = null; readingAt = 0L; consumed = false
    }

    companion object {
        const val MIN_MATCH_MS = 10_000L
        const val MAX_MATCH_MS = 12 * 60_000L
        const val PROBE_MS = 2_000L
        const val MIN_REPEAT_MS = 700L
        const val MAX_REPEAT_MS = 7_000L
    }
}
