package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.vision.core.NamePlace
import com.slesdrafts.slengine.vision.core.NormRect
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The same cases as the iPhone test NamePlaceTests. A "name" is a row of made-up letters, always the same for the same number. */
class NamePlaceTest {
    private fun rows(vararg names: Int, scale: Double = 1.0, portrait: Int = -1) = names.mapIndexed { row, name ->
        val w = (390 * scale).toInt(); val h = (72 * scale).toInt()
        val px = IntArray(w * h) { 20 }
        fun white(x: Double, y: Double, bw: Double, bh: Double) {
            for (yy in (y * scale).toInt() until min(h, ((y + bh) * scale).toInt())) for (xx in (x * scale).toInt() until min(w, ((x + bw) * scale).toInt())) px[yy * w + xx] = 255
        }
        var seed = name * 7919 + 17
        fun dice(): Int { seed = seed * 1_103_515_245 + 12345; return seed ushr 16 and 0xff }
        var x = 120.0 - row * 12
        repeat(6 + name % 5) {
            val bits = dice()
            white(x, 26.0, 5.0, 24.0)
            for (k in 0..2) if (bits shr k and 1 == 1) white(x, 26.0 + k * 10, 15.0, 5.0)
            if (bits shr 3 and 1 == 1) white(x + 11, 26.0, 5.0, 24.0)
            x += 20
        }
        if (portrait == row) white(0.0, 0.0, 60.0, 72.0)
        NamePlace.shape(w, h, NormRect(0.0, 0.0, 1.0, 1.0)) { a, b -> px[b * w + a] }
    }

    @Test fun aSwapIsSeenInTheSecondPicture() {
        val p = NamePlace()
        p.learn(rows(1, 2, 3), 0)
        assertNull(p.moved(rows(1, 2, 3)))
        assertNull(p.moved(rows(2, 1, 3)))
        assertEquals(1, p.moved(rows(2, 1, 3)))
        assertNull(p.moved(rows(2, 1, 3)))
        assertNull(p.moved(rows(2, 3, 1)))
        assertEquals(2, p.moved(rows(2, 3, 1)))
    }

    @Test fun othersSwappingACoveredNameAndAPortraitChangeNothing() {
        val p = NamePlace()
        p.learn(rows(1, 2, 3), 0)
        repeat(3) { assertNull(p.moved(rows(1, 3, 2))) }
        repeat(3) { assertNull(p.moved(rows(4, 2, 3))) }
        repeat(3) { assertNull(p.moved(rows(1, 2, 3, portrait = 0))) }
    }

    @Test fun aSmallerPictureAndAPortraitNextToTheName() {
        val p = NamePlace()
        p.learn(rows(1, 2, 3), 2)
        p.moved(rows(3, 2, 1, scale = 0.6, portrait = 0))
        assertEquals(0, p.moved(rows(3, 2, 1, scale = 0.6, portrait = 0)))
    }

    @Test fun nothingLearnedNothingMoves() {
        val p = NamePlace()
        assertNull(p.moved(rows(1, 2, 3)))
        p.learn(rows(1, 2, 3), 1)
        p.reset()
        repeat(2) { assertNull(p.moved(rows(2, 1, 3))) }
    }

    @Test fun ownerIdentityIsUnknownWhileAReorderIsPendingOrAmbiguous() {
        val p = NamePlace()
        p.learn(rows(1, 2, 3), 0)
        assertEquals(0, p.confirmed(rows(1, 2, 3)))
        assertNull(p.confirmed(rows(2, 1, 3)))
        assertEquals(1, p.confirmed(rows(2, 1, 3)))
        val duplicate = rows(1, 1, 3)
        assertNull(p.confirmed(duplicate))
        assertNull(p.confirmed(duplicate))
        assertEquals(1, p.confirmed(rows(2, 1, 3)))
    }
}
