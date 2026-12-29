package com.slesdrafts.slengine.vision

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random
import kotlin.math.sqrt

/** One learned picture with the wrong name hid a ban on the iPad: Lou was suggested although banned. */
class LouBanTest {
    /** Three patterns that have nothing in common, mixed: like real pictures none of them is plain anywhere. */
    private val base = List(3) { n -> val r = Random(n + 7L); FloatArray(300) { r.nextGaussian().toFloat() } }

    private fun mix(vararg part: Float): FloatArray {
        val o = FloatArray(300) { i -> part.indices.sumOf { (part[it] * base[it][i]).toDouble() }.toFloat() }
        val n = sqrt(o.map { it * it }.sum())
        return FloatArray(300) { o[it] / n }
    }

    private fun json(v: FloatArray) = v.joinToString(",", "[", "]") { (it * 1000).toString() }

    @Test fun oneWronglyNamedPictureDoesNotHideABan() {
        val lou = mix(1f)
        val frank = mix(.8f, .6f)
        // The same icon a little further aside, called El Primo.
        val wrong = mix(.6f, 0f, .8f)
        val engine = ReferenceEngine()
        assertEquals(true, engine.loadStandard("""{"p":[],"m":[],"b":[{"k":"LOU","v":${json(lou)}},{"k":"FRANK","v":${json(frank)}}]}"""))
        fun ban() = engine.matchBanAligned(true, emptySet()) { dx, _, _ -> if (dx > 0) wrong else lou }?.key
        assertEquals("LOU", ban())
        assertEquals(true, engine.loadCommunity("""{"muster":[{"art":"b2","k":"ELPRIMO","v":${json(wrong)}}]}"""))
        assertEquals("LOU", ban())
        // A brawler only the learned pictures know is still named by them.
        assertEquals("ELPRIMO", engine.matchBanAligned(true, emptySet()) { _, _, _ -> wrong }?.key)
    }
}
