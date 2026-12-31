package com.slesdrafts.slengine.vision.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Follows the own name when two players of the team swap places. Reading text is slow and warms the phone, so the name
 * is read once; from then on only its shape is compared: when the shape stands in another row, the places were swapped.
 */
class NamePlace {
    class Shape(val width: Float, val cells: FloatArray)

    private var own: Shape? = null
    private var slot = -1
    private var next = -1

    fun reset() { own = null; slot = -1; next = -1 }

    val knows get() = own != null
    val moving get() = next >= 0

    /** A gap, flash or missing frame cannot be one half of a two-picture confirmation. */
    fun interrupt() { next = -1 }

    /** The name was just read in row [slot] of this picture. */
    fun learn(rows: List<Shape?>, slot: Int) {
        reset()
        if (rows.size != 3) return
        val name = rows.getOrNull(slot) ?: return
        // OCR can pick one of two indistinguishable labels. Never learn that ambiguity.
        if (rows.indices.any { it != slot && likeness(name, rows[it]) > 1f - AHEAD }) return
        own = name
        this.slot = slot
    }

    /** The currently verified row, including an unchanged row. A plausible move or a
     * covered/ambiguous name is temporarily unknown, never the previous row by default. */
    fun confirmed(rows: List<Shape?>): Int? {
        val name = own ?: return null
        if (rows.size != 3) { next = -1; return null }
        val like = rows.map { likeness(name, it) }
        val best = like.indices.maxByOrNull { like[it] } ?: return null
        val second = like.indices.filter { it != best }.maxOf { like[it] }
        if (like[best] < SAME || like[best] - second < AHEAD) {
            next = -1
            return null
        }
        if (best == slot) { next = -1; return slot }
        // A covered source may be hiding a duplicate. Wait for both sides of a move.
        if (rows[slot] == null) { next = -1; return null }
        if (next != best) { next = best; return null }
        slot = best; next = -1
        return slot
    }

    /** The new row after a swap, null = still the same or unknown. */
    fun moved(rows: List<Shape?>): Int? {
        val before = slot
        return confirmed(rows)?.takeIf { it != before }
    }

    companion object {
        private const val SAME = 0.74f
        private const val AHEAD = 0.18f
        private const val COLS = 48
        private const val ROWS = 8

        /** [bright] = darkest color channel (0-255) at x, y. The strip is one of blueNameNormalizedRects. */
        fun shape(width: Int, height: Int, strip: NormRect, bright: (Int, Int) -> Int): Shape? {
            val x0 = max(0, (strip.x * width).toInt()); val x1 = min(width, ((strip.x + strip.width) * width).toInt())
            val y0 = max(0, ((strip.y + strip.height * 0.19) * height).toInt()); val y1 = min(height, ((strip.y + strip.height * 0.89) * height).toInt())
            val w = x1 - x0; val h = y1 - y0
            if (w < 40 || h < 8) return null
            val m = FloatArray(w * h) { ((bright(x0 + it % w, y0 + it / w) - 120) / 80f).coerceIn(0f, 1f) }
            // The widest piece without a wide gap is the name; parts of a portrait or of "VS" stand apart.
            var from = -1; var to = -1; var start = -1; var end = -1; var gap = 0
            for (x in 0 until w) {
                var ink = false
                for (y in 0 until h) if (m[y * w + x] > 0.5f) { ink = true; break }
                if (ink) { if (start < 0) start = x; end = x; gap = 0 } else if (start >= 0 && ++gap > h * 0.6) { if (end - start > to - from) { from = start; to = end }; start = -1 }
            }
            if (start >= 0 && end - start > to - from) { from = start; to = end }
            if (from < 0 || to - from < h * 0.5) return null
            val line = FloatArray(h) { y -> var s = 0f; for (x in from..to) s += m[y * w + x]; s }
            val most = line.max() * 0.15f
            val top = line.indexOfFirst { it > most }; val bottom = line.indexOfLast { it > most }
            val nw = to - from + 1; val nh = bottom - top + 1
            if (nh < 4) return null
            val cells = FloatArray(COLS * ROWS)
            for (r in 0 until ROWS) for (c in 0 until COLS) {
                val ax = from + c * nw.toFloat() / COLS; val bx = from + (c + 1) * nw.toFloat() / COLS
                val ay = top + r * nh.toFloat() / ROWS; val by = top + (r + 1) * nh.toFloat() / ROWS
                var s = 0f; var n = 0f
                for (y in ay.toInt()..min(bottom, by.toInt())) { val fy = min(by, y + 1f) - max(ay, y.toFloat()); if (fy <= 0) continue
                    for (x in ax.toInt()..min(to, bx.toInt())) { val fx = min(bx, x + 1f) - max(ax, x.toFloat()); if (fx <= 0) continue; s += m[y * w + x] * fx * fy; n += fx * fy } }
                cells[r * COLS + c] = if (n > 0) s / n else 0f
            }
            val mean = cells.average().toFloat(); var q = 0f
            for (i in cells.indices) { cells[i] -= mean; q += cells[i] * cells[i] }
            q = sqrt(q); if (q < 0.01f) return null
            for (i in cells.indices) cells[i] /= q
            return Shape(nw / (strip.width * width).toFloat(), cells)
        }

        fun likeness(a: Shape, b: Shape?): Float {
            if (b == null) return 0f
            val q = min(a.width, b.width) / max(a.width, b.width)
            var s = 0f; for (i in a.cells.indices) s += a.cells[i] * b.cells[i]
            return s * if (q < 0.9f) q else 1f
        }
    }
}
