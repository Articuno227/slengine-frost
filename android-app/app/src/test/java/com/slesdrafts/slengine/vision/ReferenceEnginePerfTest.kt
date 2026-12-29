package com.slesdrafts.slengine.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class ReferenceEnginePerfTest {
    private fun normalized(seed: Int, dim: Int = 300): FloatArray {
        val v = FloatArray(dim) { i -> ((seed * 31 + i * 17) % 101 - 50).toFloat() / 50f }
        var sq = 0f
        for (x in v) sq += x * x
        val inv = 1f / sqrt(sq)
        for (i in v.indices) v[i] *= inv
        return v
    }

    @Test
    fun primitiveBestAcrossShiftsMatchesExactScores() {
        val keys = listOf("SHELLY", "COLT", "SHELLY", "SPIKE", "BROCK", "COLT")
        val data = FloatArray(keys.size * 300)
        for (i in keys.indices) normalized(i + 1).copyInto(data, i * 300)
        val matrix = ReferenceMatrix(keys, data, 300)

        assertEquals(4, matrix.uniqueKeys.size)
        assertEquals(setOf("SHELLY", "COLT", "SPIKE", "BROCK"), matrix.keySet)

        val query = normalized(3) // exact match with row 2 ("SHELLY")
        val hit = ReferenceEngine.bestAcrossShifts(listOf(query), matrix)
        assertNotNull(hit)
        assertEquals("SHELLY", hit!!.key)
        assertTrue("score=${hit.score}", abs(hit.score - 1f) < 1e-4f)

        val excluded = ReferenceEngine.bestAcrossShifts(listOf(query), matrix, setOf("SHELLY"))
        assertNotNull(excluded)
        assertTrue(excluded!!.key != "SHELLY")
    }

    @Test
    fun singlePassIsFlashMatchesDefinition() {
        val flash = FloatArray(300) { 0.99f }
        flash[0] = 0.0f
        assertTrue(ReferenceEngine.isFlash(flash))

        val dark = FloatArray(300) { i -> (i % 100) / 100f }
        assertFalse(ReferenceEngine.isFlash(dark))
    }

    @Test
    fun lowerPartCacheIsStableAndNormalized() {
        val data = FloatArray(600)
        normalized(5).copyInto(data, 0)
        normalized(9).copyInto(data, 300)
        val m = ReferenceMatrix(listOf("A", "B"), data, 300)
        val l1 = m.lowerPart()
        val l2 = m.lowerPart()
        assertTrue(l1 === l2)
        assertEquals(210, l1.dim)
        var sq = 0f
        for (i in 0 until 210) sq += l1.data[i] * l1.data[i]
        assertTrue("norm=$sq", abs(sq - 1f) < 1e-4f)
    }

    @Test
    fun dotProductUnrolledMatchesScalar() {
        val a = normalized(11)
        val b = normalized(23)
        var scalar = 0f
        for (i in a.indices) scalar += a[i] * b[i]
        val fast = ReferenceEngine.dotProduct(a, b)
        assertTrue("scalar=$scalar fast=$fast", abs(scalar - fast) < 1e-5f)
    }

    @Test
    fun benchmarkBestAcrossShifts() {
        val rows = 1200
        val data = FloatArray(rows * 300)
        val keys = ArrayList<String>(rows)
        for (i in 0 until rows) {
            normalized(i + 1).copyInto(data, i * 300)
            keys.add("B${i % 100}")
        }
        val m = ReferenceMatrix(keys, data, 300)
        val shifts = (0 until 9).map { normalized(5000 + it) }
        // Warmup
        repeat(5) { ReferenceEngine.bestAcrossShifts(shifts, m) }
        val start = System.nanoTime()
        repeat(40) { assertNotNull(ReferenceEngine.bestAcrossShifts(shifts, m)) }
        val ms = (System.nanoTime() - start) / 1e6 / 40.0
        println("bestAcrossShifts(1200x300, 9 shifts): %.2f ms".format(ms))
        assertTrue(ms < 500.0)
    }
}
