package com.slesdrafts.slengine.service

import com.slesdrafts.slengine.model.OverlayStyle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Placement uses one coherent display snapshot, independent of the recording surface. */
internal object HudPosition {
    data class Screen(val width: Int, val height: Int) {
        val wide get() = width > height
    }

    fun key(style: OverlayStyle, wide: Boolean, axis: String): String {
        val look = if (style == OverlayStyle.KLASSISCH) "" else style.id + "_"
        return if (wide) "pos_wide_$look$axis" else "pos_tall_$look$axis"
    }

    fun keys(style: OverlayStyle) = listOf(
        key(style, true, "x"), key(style, true, "y"),
        key(style, false, "x"), key(style, false, "y")
    )

    fun start(screen: Screen, w: Int, h: Int, margin: Int, style: OverlayStyle,
              savedX: Float?, savedY: Float?): Pair<Int, Int> {
        val freeX = max(0, screen.width - w)
        val freeY = max(0, screen.height - h)
        if (savedX != null && savedY != null && savedX.isFinite() && savedY.isFinite()) {
            return (savedX.coerceIn(0f, 1f) * freeX).roundToInt() to
                (savedY.coerceIn(0f, 1f) * freeY).roundToInt()
        }
        return when (style) {
            OverlayStyle.KLASSISCH, OverlayStyle.INSEL, OverlayStyle.STRATEGE, OverlayStyle.FROST ->
                max(0, freeX - margin) to min(freeY, margin)
            OverlayStyle.UEBERTRAGUNG -> freeX to freeY
            OverlayStyle.FUGE -> min(freeX, (screen.height * .762f).roundToInt()) to (freeY * .9f).roundToInt()
            OverlayStyle.SOCKEL -> max(0, freeX - margin) to freeY
            OverlayStyle.KARTEN -> max(0, freeX - margin) to max(0, freeY - margin)
            OverlayStyle.SPIEL -> 0 to 0
            OverlayStyle.PIP -> (minOf(screen.height * .65f, screen.width * .285f) - w)
                .roundToInt().coerceIn(0, freeX) to freeY / 2
        }
    }

    /** Recording and overlay can observe the new screen on different callbacks. */
    fun needsReanchor(previous: Screen?, current: Screen): Boolean =
        current.width > 0 && current.height > 0 && previous != current
}
