package com.slesdrafts.slengine.service

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2

/**
 * How far the phone is tilted against the way it is usually held, for the trading cards: -1…1 to the side and forwards.
 * Held still, the cards come back to the middle and nothing has to be drawn. The same rules as in HudTilt.swift.
 */
internal class HudTilt {
    var x = 0f
        private set
    var y = 0f
        private set
    private var turn = -1
    private var now = 0f to 0f
    private var usual = 0f to 0f

    fun rest() {
        x = 0f
        y = 0f
        turn = -1
    }

    /** Gravity in the axes of the phone (x right, y up, z out of the screen; upright = 0, -1, 0), 20 times a second. True when it is worth a new picture. */
    fun update(gx: Float, gy: Float, gz: Float): Boolean {
        var t = turn
        if (abs(gx) > abs(gy) + .25f) t = if (gx < 0) 1 else 3 else if (abs(gy) > abs(gx) + .25f) t = if (gy < 0) 0 else 2 else if (t < 0) t = 0
        // The same in the axes of the picture, whichever way the phone is held.
        val (sx, sy) = when (t) { 0 -> gx to gy; 1 -> -gy to gx; 2 -> -gx to -gy; else -> gy to -gx }
        val raw = asin(sx.coerceIn(-1f, 1f)) to atan2(-sy, -gz)
        if (t != turn) { turn = t; now = raw; usual = raw }
        now = now.first + (raw.first - now.first) * .4f to now.second + (raw.second - now.second) * .4f
        usual = usual.first + (now.first - usual.first) * .02f to usual.second + (now.second - usual.second) * .02f
        fun part(a: Float, b: Float): Float { val d = (a - b) / .3f; return if (abs(d) < .05f) 0f else d.coerceIn(-1f, 1f) }
        val nx = part(now.first, usual.first)
        val ny = part(now.second, usual.second)
        if (abs(nx - x) + abs(ny - y) <= .03f && !(nx == 0f && ny == 0f && (x != 0f || y != 0f))) return false
        x = nx
        y = ny
        return true
    }
}
