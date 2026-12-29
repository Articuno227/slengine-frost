package com.slesdrafts.slengine.service

import kotlin.math.roundToInt

/** How good a suggestion is right now, as the material of its trading card: smoked glass, foil, gemstone, gold. The limits are in points of win chance, the number that also stands on the card. */
enum class CardLevel {
    WEAK, SOLID, STRONG, TOP;

    companion object {
        /** [points] rounded as it is written, so level and number never contradict each other. */
        fun of(points: Double): CardLevel {
            val tenths = (points * 10).roundToInt()
            return when { tenths >= 100 -> TOP; tenths >= 50 -> STRONG; tenths >= 20 -> SOLID; else -> WEAK }
        }
    }
}
