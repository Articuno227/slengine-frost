package com.slesdrafts.slengine.vision

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReferenceEngineParityTest {
    /** Scalar oracle with the original insertion order, including duplicate templates and score ties. */
    private fun scalar(m: ReferenceMatrix, shifts: List<FloatArray>, excluded: Set<String>): ReferenceMatch? {
        val scores = HashMap<String, Float>(minOf(m.count, 140) * 2)
        for ((i, key) in m.keys.withIndex()) {
            if (key in excluded) continue
            val row = m.data.copyOfRange(i * m.dim, (i + 1) * m.dim)
            for (shift in shifts) if (shift.size == m.dim) {
                val s = ReferenceEngine.dotProduct(row, shift)
                if (s > (scores[key] ?: -2f)) scores[key] = s
            }
        }
        val ranked = scores.entries.sortedByDescending { it.value }
        val top = ranked.firstOrNull() ?: return null
        return ReferenceMatch(top.key, top.value, maxOf(0f, ranked.getOrNull(1)?.value ?: 0f))
    }

    @Test fun distinctKeysAcrossShiftsMatchScalarScoresExactly() {
        val rng = Random(571)
        val keys = List(39) { "K${it % 17}" }
        for (dim in listOf(300, 480)) {
            val data = FloatArray(keys.size * dim) { (rng.nextFloat() - .5f) / 10 }
            val m = ReferenceMatrix(keys, data, dim)
            for (n in 0..12) {
                val vectors = List(n) { FloatArray(dim) { rng.nextFloat() - .5f } } + listOf(FloatArray(dim - 1))
                for (excluded in listOf(emptySet(), setOf("K0", "K4"), keys.toSet())) {
                    assertEquals(scalar(m, vectors, excluded), ReferenceEngine.bestAcrossShifts(vectors, m, excluded))
                }
            }
        }
    }

    @Test fun exclusionsKeepOriginalTieOrder() {
        val keys = listOf("Aa", "BB", "Aa", "C", "D", "E")
        val m = ReferenceMatrix(keys, FloatArray(keys.size) { 1f }, 1)
        val shifts = listOf(floatArrayOf(1f))
        for (excluded in listOf(emptySet(), setOf("D"), setOf("Aa"), setOf("BB"))) {
            assertEquals(scalar(m, shifts, excluded), ReferenceEngine.bestAcrossShifts(shifts, m, excluded))
        }
    }

    @Test fun alignedBanKeepsAllTemplatesAndDoesNotModifyTheCrop() {
        val engine = ReferenceEngine()
        fun entry(k: String, pos: Int): String {
            val values = IntArray(300).also { it[pos] = 1000; it[pos + 1] = -1000 }
            return """{"k":"$k","v":${values.contentToString()}}"""
        }
        val entries = listOf(entry("GALE", 95), entry("GALE", 115), entry("RICO", 125), entry("NITA", 135))
        assertTrue(engine.loadStandard("""{"b":[${entries.joinToString()}]}"""))
        val crop = FloatArray(300).apply { this[115] = .70710677f; this[116] = -.70710677f }
        val snapshot = crop.clone()
        for (blue in listOf(true, false)) {
            val hit = engine.matchBanAligned(blue, emptySet()) { _, _, _ -> crop }
            assertEquals("GALE", hit?.key)
            assertNull(engine.matchBanAligned(blue, setOf("GALE")) { _, _, _ -> crop })
            assertTrue(snapshot.contentEquals(crop))
        }
    }
}
