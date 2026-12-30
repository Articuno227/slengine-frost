package com.slesdrafts.slengine.service

import android.graphics.Paint
import android.graphics.Typeface
import android.util.LruCache

/**
 * The same text, typeface, size and slot dimensions recur on every motion frame.
 * Cache only measurements and fitted strings, never draw state or rendered pixels.
 * Owned by one HUD and its fixed Paint metrics; dynamic labels, fonts and sizes get distinct keys.
 */
internal class HudTextFit(private val paint: Paint) {
    private data class Key(val text: String, val size: Float, val face: Typeface, val room: Float, val low: Float)
    internal data class Fit(val text: String, val size: Float, val width: Float)
    private val fits = LruCache<Key, Fit>(192)

    fun fit(s: String, size: Float, face: Typeface, room: Float, low: Float): Fit {
        val key = Key(s, size, face, room, low)
        paint.typeface = face
        paint.textSize = size
        paint.letterSpacing = if (size >= 20f) -.045f else -.015f
        fits.get(key)?.let { fitted ->
            paint.textSize = fitted.size
            return fitted
        }
        var t = s
        var measured = paint.measureText(t)
        while (measured > room && paint.textSize > size * low) {
            paint.textSize -= .25f
            measured = paint.measureText(t)
        }
        if (measured > room) {
            while (t.length > 1 && paint.measureText("$t…") > room) t = t.dropLast(1)
            t = t.trimEnd() + "…"
            measured = paint.measureText(t)
        }
        return Fit(t, paint.textSize, measured).also { fits.put(key, it) }
    }
}
