package com.slesdrafts.slengine.service

import kotlin.math.roundToInt

/** How good a suggestion is right now, as the metal of its trading card. The limits are in points of win chance, the number that also stands on the card. */
enum class CardLevel(val metal: Int, val shade: Float) {
    WEAK(0xFF7C7C86.toInt(), .62f),
    SOLID(0xFFD08C58.toInt(), .28f),
    STRONG(0xFFE3E8F0.toInt(), 0f),
    TOP(0xFFF7C843.toInt(), 0f);

    companion object {
        /** [points] rounded as it is written, so level and number never contradict each other. */
        fun of(points: Double): CardLevel {
            val tenths = (points * 10).roundToInt()
            return when { tenths >= 100 -> TOP; tenths >= 50 -> STRONG; tenths >= 20 -> SOLID; else -> WEAK }
        }
    }
}
