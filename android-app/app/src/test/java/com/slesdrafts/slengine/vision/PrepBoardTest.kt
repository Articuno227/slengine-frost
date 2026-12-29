package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.vision.core.PrepBoard
import org.junit.Assert.*
import org.junit.Test

/** The same cases as the iPhone test PrepBoardTests: a drawn "Final preparation", every brawler a pattern of its own. */
class PrepBoardTest {
    /** [skins] = pattern per row from the top, [buttons] = rows with a swap button. */
    private fun look(skins: List<Int>, buttons: Set<Int>, wide: Boolean = true, dim: Boolean = false): PrepBoard.Look? {
        val w = if (wide) 727 else 480; val h = 335
        val x0 = if (wide) 121 else 40; val y0 = 82; val bh = 189; val bw = 232
        val px = IntArray(w * h) { 0x141650 }
        for (y in 0 until bh) for (x in 0 until bw) px[(y0 + y) * w + x0 + x] = if (x < 2 || y % 63 < 2) 0x1EA4FB else 0x1C62F0
        skins.forEachIndexed { r, s ->
            var seed = s * 7919 + 17
            fun dice(): Int { seed = seed * 1_103_515_245 + 12345; return seed ushr 16 and 255 }
            for (cy in 0 until 4) for (cx in 0 until 5) {
                val c = dice() shl 16 or (dice() shl 8) or dice()
                for (y in 0 until 12) for (x in 0 until 12) px[(y0 + r * 63 + 8 + cy * 12 + y) * w + x0 + 18 + cx * 12 + x] = c
            }
        }
        for (r in buttons) for (y in -10..10) for (x in -10..10) if (x * x + y * y <= 100)
            px[(y0 + r * 63 + 50 + y) * w + x0 + 6 + x] = if (dim) 0x2244AA else 0x3C8CDC
        val p = { x: Int, y: Int -> px[y * w + x] }
        return PrepBoard.find(w, h, p)?.let { PrepBoard.look(it, p) }
    }

    private fun PrepBoard.twice(l: PrepBoard.Look?): Boolean { see(l!!); return see(l) }

    @Test fun theOrderIsTurnedRound() {
        for (own in 0..2) for (wide in listOf(true, false)) {
            val b = PrepBoard()
            assertTrue(b.twice(look(listOf(1, 2, 3), setOf(0, 1, 2) - own, wide, dim = own == 1)))
            assertEquals(2 - own, b.slot)
        }
    }

    @Test fun aSwapMovesTheOwnPick() {
        val b = PrepBoard()
        b.twice(look(listOf(1, 2, 3), setOf(0, 1)))
        assertEquals(0, b.slot)
        assertTrue(b.twice(look(listOf(3, 2, 1), setOf(0, 1))))
        assertEquals(2, b.slot)
        // The other player has another skin for the brawler.
        assertTrue(b.twice(look(listOf(3, 1, 9), setOf(0, 1))))
        assertEquals(1, b.slot)
    }

    @Test fun matesSwappingAndNewSkinsChangeNothing() {
        val b = PrepBoard()
        b.twice(look(listOf(1, 2, 3), setOf(0, 1)))
        assertFalse(b.twice(look(listOf(2, 1, 3), setOf(0, 1))))
        assertFalse(b.twice(look(listOf(2, 1, 7), setOf(0, 1))))
        assertFalse(b.twice(look(listOf(2, 8, 7), setOf(0, 1))))
        assertEquals(0, b.slot)
    }

    @Test fun ratherNothingThanAGuess() {
        val b = PrepBoard()
        b.twice(look(listOf(1, 2, 3), setOf(0, 1)))
        assertTrue(b.twice(look(listOf(1, 8, 9), setOf(0, 1))))
        assertTrue(b.seen)
        assertNull(b.slot)
    }

    @Test fun withoutTwoButtonsNothingIsKnown() {
        val b = PrepBoard()
        assertFalse(b.twice(look(listOf(1, 2, 3), emptySet())))
        assertFalse(b.twice(look(listOf(1, 2, 3), setOf(1))))
        assertFalse(b.seen)
        // Known once, it stays when the buttons go away at the end.
        b.twice(look(listOf(1, 2, 3), setOf(0, 2)))
        assertFalse(b.twice(look(listOf(1, 2, 3), emptySet())))
        assertEquals(1, b.slot)
    }

    @Test fun otherScreens() {
        assertNull(PrepBoard.find(727, 335) { _, _ -> 0x1C62F0 })
        assertNull(PrepBoard.find(727, 335) { _, _ -> 0 })
        for (f in listOf("ipad-pick-knockout-flaringphoenix.jpg", "ipad-pick-brawlball-centerstage-shellyban.jpg", "ipad-ban-empty-gemgrab-hardrockmine.jpg")) {
            val (px, w, h) = TestAssets.decode(java.io.File("src/test/resources/screens/$f"))
            assertNull(f, PrepBoard.find(w, h) { x, y -> px[y * w + x] })
        }
    }
}
