package com.slesdrafts.slengine.service

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sign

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
    private var speed = 0f to 0f
    private var usual = 0f to 0f

    fun rest() {
        x = 0f
        y = 0f
        turn = -1
    }

    /** Gravity in the axes of the phone (x right, y up, z out of the screen; upright = 0, -1, 0), [dt] seconds after the last one. True when it is worth a new picture. */
    fun update(gx: Float, gy: Float, gz: Float, dt: Float = 1 / 60f): Boolean {
        val d = dt.coerceIn(.002f, .1f)
        var t = turn
        if (abs(gx) > abs(gy) + .25f) t = if (gx < 0) 1 else 3 else if (abs(gy) > abs(gx) + .25f) t = if (gy < 0) 0 else 2 else if (t < 0) t = 0
        // The same in the axes of the picture, whichever way the phone is held.
        val (sx, sy) = when (t) { 0 -> gx to gy; 1 -> -gy to gx; 2 -> -gx to -gy; else -> gy to -gx }
        val raw = asin(sx.coerceIn(-1f, 1f)) to atan2(-sy, -gz)
        if (t != turn) { turn = t; now = raw; usual = raw; speed = 0f to 0f }
        fun part(time: Float) = 1f - exp(-d / time)
        // Calm while the hand only trembles, at once when it turns.
        val away = hypot(raw.first - now.first, raw.second - now.second)
        val a = part(.018f + .06f / (1f + away * 150f))
        val last = now
        now = now.first + (raw.first - now.first) * a to now.second + (raw.second - now.second) * a
        val s = part(.04f)
        speed = speed.first + ((now.first - last.first) / d - speed.first) * s to speed.second + ((now.second - last.second) / d - speed.second) * s
        val u = part(2.5f)
        usual = usual.first + (now.first - usual.first) * u to usual.second + (now.second - usual.second) * u
        // No jump at the middle, no hard stop at the end.
        fun lean(v: Float): Float { val q = ((abs(v) / RANGE - .04f) / .96f).coerceIn(0f, 1f); return sign(v) * q * (1.5f - .5f * q * q) }
        val nx = lean(now.first + speed.first * AHEAD - usual.first)
        val ny = lean(now.second + speed.second * AHEAD - usual.second)
        val step = if (hypot(speed.first, speed.second) > .05f) .004f else .012f
        if (abs(nx - x) + abs(ny - y) <= step && !(nx == 0f && ny == 0f && (x != 0f || y != 0f))) return false
        x = nx
        y = ny
        return true
    }

    private companion object {
        /** Radians for the full lean, and how far ahead of the hand the picture is drawn (it takes that long to the screen). */
        const val RANGE = .2f
        const val AHEAD = .035f
    }
}
