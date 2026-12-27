package com.slesdrafts.slengine.vision

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The game locks a pick with a white flash. Three of Frank's references were such flashes, so every pick read as Frank. */
class LockFlashTest {
    private val flashes = File("src/test/resources/lock-flash.txt").readLines().map { l -> unit(l.split(',').map { it.toFloat() }) }
    private val standard = File("src/main/assets/live-standard.json").readText()

    private fun unit(v: List<Float>): FloatArray {
        val n = kotlin.math.sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
        return FloatArray(v.size) { v[it] / n }
    }

    private fun engine(standardJson: String = standard) = ReferenceEngine().apply {
        assertTrue(loadRef(File("src/main/assets/sle-ref.json").readText()))
        assertTrue(loadStandard(standardJson))
    }

    private fun picks(json: String): List<Pair<String, FloatArray>> {
        val list = org.json.JSONObject(json).getJSONArray("p")
        return (0 until list.length()).map { i ->
            val o = list.getJSONObject(i); val v = o.getJSONArray("v")
            o.getString("k") to unit((0 until v.length()).map { v.getDouble(it).toFloat() })
        }
    }

    @Test fun theFlashNamesNobody() {
        val e = engine()
        for (f in flashes) for (blue in listOf(true, false)) assertNull(e.matchPick(listOf(f), blue))
    }

    /** Older files in the cache of the phone and uploads of others still hold such pictures. */
    @Test fun aFlashIsNoReference() {
        val v = flashes[0].joinToString(",") { (it * 1000).toInt().toString() }
        val e = engine(standard.replaceFirst("\"p\":[", "\"p\":[{\"k\":\"FRANK\",\"v\":[$v]},"))
        val before = engine().referenceCount
        assertEquals(before, e.referenceCount)
    }

    @Test fun noRealPortraitIsTakenForAFlash() {
        val all = picks(standard)
        assertTrue(all.size > 300)
        for ((k, v) in all) assertFalse(k, ReferenceEngine.isFlash(v))
        val e = engine()
        for (k in listOf("FANG", "FRANK")) for ((_, v) in all.filter { it.first == k })
            assertEquals(k, assertNotNullAnd(e.matchPick(listOf(v), true)).key)
    }

    /** Fading in and out, the flash is mixed with the portrait: half a flash was Starr Nova, Tick or Frank. */
    @Test fun halfAFlashNamesNobodyElse() {
        val e = engine()
        val dec = java.util.Base64.getDecoder()
        val root = org.json.JSONObject(File("src/main/assets/sle-ref.json").readText())
        var wrong = 0; var right = 0; var all = 0
        for ((side, blue) in listOf("p" to false, "pb" to true)) {
            val list = root.getJSONArray(side)
            for (i in 0 until list.length()) {
                val key = com.slesdrafts.slengine.model.BrawlerCatalog.canonicalKey(list.getJSONObject(i).getString("k"))
                val own = unit(dec.decode(list.getJSONObject(i).getString("v")).map { it.toFloat() })
                for (f in flashes) for (part in listOf(.3f, .5f, .6f, .7f, .8f, .9f)) {
                    val got = e.matchPick(listOf(unit(List(300) { part * f[it] + (1 - part) * own[it] })), blue)?.key
                    if (got == null) continue
                    if (got == key) right++ else { wrong++; assertFalse("$key at $part read as $got", key == "GROM" || key == "SPIKE" || got == "FRANK") }
                }
                all++
                assertEquals(key, e.matchPick(listOf(own), blue)?.key ?: key)
            }
        }
        assertTrue("$wrong wrong, $right right of $all", wrong <= 5 && right > 1500)
    }

    private fun assertNotNullAnd(m: ReferenceMatch?): ReferenceMatch { assertNotNull(m); return m!! }
}
