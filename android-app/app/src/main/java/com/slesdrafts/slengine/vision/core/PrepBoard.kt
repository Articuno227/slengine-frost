package com.slesdrafts.slengine.vision.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * "Final preparation": which pick is the player's own after the draft. No brawler has to be recognized for it, so skins
 * do not matter:
 * - The game lists the own team the other way round there, the third pick on top.
 * - Next to every teammate is a button to swap brawlers, never next to the player.
 * - A swap changes two rows at once, a new skin only one.
 * Same code as PrepBoard.swift.
 */
class PrepBoard {
    /** The blue half of the board, in pixels. */
    class Board(val x: Int, val y: Int, val height: Int, val width: Int)

    /** What one picture shows: the row without a button (null = not clear) and how every row looks. */
    class Look(val ownRow: Int?, val rows: List<FloatArray>)

    /** The board was seen, so what was known from the draft no longer counts. */
    var seen = false
        private set
    /** The own pick 0-2, null = not known. */
    var slot: Int? = null
        private set

    /** The pick each row shows, -1 = not known after a swap that could not be followed. */
    private val order = intArrayOf(2, 1, 0)
    private var ownRow: Int? = null
    private var candidate: Look? = null
    private var steady: List<FloatArray>? = null

    fun reset() {
        seen = false; slot = null; ownRow = null; candidate = null; steady = null
        order[0] = 2; order[1] = 1; order[2] = 0
    }

    /** For every picture with the board; true when [seen] or [slot] changed. Counts only when two pictures in a row agree. */
    fun see(look: Look): Boolean {
        val before = candidate
        candidate = look
        if (before == null || before.ownRow != look.ownRow || look.rows.indices.any { likeness(before.rows[it], look.rows[it]) < SAME }) return false
        val old = steady
        if (old != null) follow(old, look.rows)
        steady = look.rows
        if (look.ownRow != null) ownRow = look.ownRow
        val now = ownRow?.let { order[it] }?.takeIf { it >= 0 }
        val changed = !seen && now != null || seen && now != slot
        if (now != null || seen) { seen = true; slot = now }
        return changed
    }

    private fun follow(old: List<FloatArray>, new: List<FloatArray>) {
        val changed = new.indices.filter { likeness(old[it], new[it]) < SAME }
        if (changed.size < 2) return
        if (changed.size == 2) {
            val (a, b) = changed
            // The other player may own another skin: one of the two seen again in the other row is enough.
            if (max(likeness(old[a], new[b]), likeness(old[b], new[a])) >= AGAIN) {
                val o = order[a]; order[a] = order[b]; order[b] = o
                return
            }
        }
        for (i in changed) order[i] = -1
    }

    companion object {
        private const val SAME = 0.87f
        private const val AGAIN = 0.90f
        private const val COLS = 8
        private const val ROWS = 6

        private fun blue(c: Int): Boolean {
            val r = c shr 16 and 255; val g = c shr 8 and 255; val b = c and 255
            return b > 185 && r < 75 && g in 56..199 && b > g + 35
        }

        /** The three blue rows left of the middle, null = another screen. [pixel] = RGB at x, y. */
        fun find(width: Int, height: Int, pixel: (Int, Int) -> Int): Board? {
            val y0 = (height * 0.15).toInt(); val y1 = (height * 0.92).toInt()
            val half = (width * 0.56).toInt()
            val first = IntArray(height) { -1 }; val last = IntArray(height)
            for (y in y0 until y1) {
                var n = 0; var f = -1; var l = -1
                for (x in 0 until half) if (blue(pixel(x, y))) { n++; if (f < 0) f = x; l = x }
                if (n >= 12 && f >= width * 0.04 && l - f >= width * 0.24) { first[y] = f; last[y] = l }
            }
            var top = 0; var bottom = -1; var start = -1; var end = -1; var gap = 0
            for (y in y0..y1) {
                if (y < y1 && first[y] >= 0) { if (start < 0) start = y; end = y; gap = 0 }
                else if (start >= 0 && (++gap > 2 || y == y1)) { if (end - start > bottom - top) { top = start; bottom = end }; start = -1; gap = 0 }
            }
            val h = bottom - top + 1
            if (h < height * 0.35) return null
            val count = IntArray(width + 1)
            for (y in top..bottom) if (first[y] >= 0) count[first[y]]++
            val x = (0 until width).maxByOrNull { count[it] + count[it + 1] } ?: return null
            if (count[x] + count[x + 1] < h * 0.3) return null
            val right = (top..(top + h * 12 / 100)).filter { first[it] >= 0 }.map { last[it] }.sorted()
            val w = right[right.size / 2] - x
            return if (w > h * 1.12 && w < h * 1.36) Board(x, top, h, w) else null
        }

        fun look(b: Board, pixel: (Int, Int) -> Int): Look {
            val row = b.height / 3.0
            // The round button stands over the left edge, in the lower part of its row.
            val xa = max(0, Math.round(b.x - 0.022 * b.height).toInt()); val xb = max(xa + 1, Math.round(b.x - 0.004 * b.height).toInt())
            fun light(from: Double, to: Double): Double {
                val ya = Math.round(from).toInt(); val yb = max(ya + 1, Math.round(to).toInt())
                var s = 0.0
                for (y in ya until yb) for (x in xa until xb) { val c = pixel(x, y); s += (c shr 8 and 255) + (c and 255) }
                return s / ((yb - ya) * (xb - xa))
            }
            val button = List(3) { i -> val t = b.y + i * row; light(t + row * .71, t + row * .87) - light(t + row * .25, t + row * .5) }
            val low = button.sorted()
            val own = if (low[0] < 40 && low[1] > 45 && low[1] - low[0] > 40) button.indexOf(low[0]) else null
            return Look(own, List(3) { i -> portrait(b, i, row, pixel) })
        }

        /** The left part of a row in a few colors, without the edge and the button. */
        private fun portrait(b: Board, i: Int, row: Double, pixel: (Int, Int) -> Int): FloatArray {
            val x0 = b.x + 0.09 * b.height; val w = 0.33 * b.height
            val y0 = b.y + i * row + row * .12; val h = row * .76
            val v = FloatArray(COLS * ROWS * 3)
            for (r in 0 until ROWS) for (c in 0 until COLS) {
                val xa = (x0 + w * c / COLS).toInt(); val xb = max(xa + 1, (x0 + w * (c + 1) / COLS).toInt())
                val ya = (y0 + h * r / ROWS).toInt(); val yb = max(ya + 1, (y0 + h * (r + 1) / ROWS).toInt())
                var n = 0
                val at = (r * COLS + c) * 3
                for (y in ya until yb) for (x in xa until xb) {
                    val p = pixel(x, y); n++
                    v[at] += (p shr 16 and 255).toFloat(); v[at + 1] += (p shr 8 and 255).toFloat(); v[at + 2] += (p and 255).toFloat()
                }
                // Measured from the blue behind it, so an empty place counts nothing.
                v[at] = v[at] / n - 28; v[at + 1] = v[at + 1] / n - 98; v[at + 2] = v[at + 2] / n - 240
            }
            return v
        }

        fun likeness(a: FloatArray, b: FloatArray): Float {
            var s = 0f; var p = 0f; var q = 0f
            for (i in a.indices) { s += a[i] * b[i]; p += a[i] * a[i]; q += b[i] * b[i] }
            val n = sqrt(p) * sqrt(q)
            return if (n < 1f) 1f else s / n * min(1f, sqrt(min(p, q) / max(p, q)) * 1.25f)
        }
    }
}
