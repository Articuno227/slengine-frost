package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.BrawlerCatalog
import com.slesdrafts.slengine.model.ConnectedAccount
import com.slesdrafts.slengine.model.SlengineSettings
import com.slesdrafts.slengine.model.SlesLang
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class BuildAdviceTest {
    @Before fun load() { SlesLang.set("en"); BuildAdvice.load(File("src/main/assets/builds.json").readText()) }
    @After fun german() = SlesLang.set("de")

    private fun account(missing: Map<String, String> = mapOf("LOU" to "G"), power: Int = 11, buffies: Map<String, Int> = emptyMap()) =
        ConnectedAccount("2PP", "x", 0, null, null, mapOf("VINCE" to power, "8BIT" to power, "LOU" to power), emptySet(), brawlerBuffies = buffies, brawlerMissing = missing)
    private fun ids(parts: List<BuildPart>) = parts.map { it.plain.substringAfterLast('/').substringBefore('.') }

    @Test fun theSameOnEveryMapOrPerMap() {
        assertEquals(listOf("23001452", "23001451", "vince-h"), ids(BuildAdvice.of("Vince", "GEMFORT", null)))
        // 8-Bit: no advice for the Gadget on the first map, the second one of the two on the next.
        assertEquals(listOf("23000168", "8bit-h"), ids(BuildAdvice.of("8BIT", "OUTINTHEOPEN", null)))
        assertEquals(listOf("23000318", "23000168", "8bit-h"), ids(BuildAdvice.of("8BIT", "SHOOTINGSTAR", null)))
        assertEquals("a map that is not on the list", ids(BuildAdvice.of("8BIT", "OUTINTHEOPEN", null)), ids(BuildAdvice.of("8BIT", "NEWMAP", null)))
        assertTrue(BuildAdvice.of("NOBODY", "GEMFORT", null).isEmpty())
    }

    @Test fun whatIsMissing() {
        val a = account(mapOf("8BIT" to "GSh", "VINCE" to "s23001451g23001453"), buffies = mapOf("8BIT" to 0, "LOU" to 3))
        val bit = BuildAdvice.of("8BIT", "SHOOTINGSTAR", a)
        assertEquals(listOf(true, true, false), bit.map { it.owned })
        assertTrue(bit[0].noBuffie && !bit[0].buffie)
        assertEquals("Hypercharge missing", BuildAdvice.note(bit))
        val vince = BuildAdvice.of("VINCE", "GEMFORT", a)
        assertEquals("the other Gadget is missing, not this one", listOf(true, false, true), vince.map { it.owned })
        assertEquals("Star Power missing", BuildAdvice.note(vince))
        val lou = BuildAdvice.of("LOU", "GEMFORT", a)
        assertTrue(lou.isNotEmpty() && lou.all { it.buffie && it.url.startsWith("https://slesdrafts.com/img/fehlt/lou-") && it.url.endsWith("b.webp") })
        assertNull(BuildAdvice.note(lou))
        // Below power 11 the server says nothing about it.
        assertTrue(BuildAdvice.of("8BIT", "SHOOTINGSTAR", account(mapOf("8BIT" to "h"), power = 9)).all { it.owned })
    }

    @Test fun mustHave() {
        val g = SlengineSettings(needGadget = true); val s = SlengineSettings(needStarPower = true); val h = SlengineSettings(needHypercharge = true)
        fun fits(fe: String, need: SlengineSettings, power: Int = 11) = BuildAdvice.fits(account(mapOf("VINCE" to fe), power), "VINCE", need)
        assertTrue("one of two is enough", fits("g23001452", g))
        assertFalse(fits("g23001452g23001453", g))
        assertFalse(fits("g", g))
        assertTrue(fits("g", s))
        assertFalse(fits("s", s))
        assertFalse(fits("h", h))
        assertTrue("only the Buffie is missing", fits("GSHr", SlengineSettings(needGadget = true, needStarPower = true, needHypercharge = true)))
        assertFalse(fits("", h, power = 9))
        assertTrue(fits("", s, power = 9))
        assertFalse(fits("", s, power = 8))
        val b = account(buffies = mapOf("VINCE" to 1))
        assertTrue(BuildAdvice.fits(b, "VINCE", SlengineSettings(minBuffies = 1)))
        assertFalse(BuildAdvice.fits(b, "VINCE", SlengineSettings(minBuffies = 2)))
        assertTrue("no Buffies in the game", BuildAdvice.fits(b, "LOU", SlengineSettings(minBuffies = 3)))
    }

    @Test fun missingBuildsHaveVerifiedDefaultIds() {
        fun pair(name: String) = ids(BuildAdvice.of(name, "GEMFORT", null)).take(2)
        assertEquals(listOf("23000886", "23000883"), pair("Ollie"))
        assertEquals(listOf("23001508", "23001505"), pair("Rey"))
        assertEquals(listOf("23001515", "23001513"), pair("Ruby"))
        val catalog = BrawlerCatalog.all.map { it.key }.toSet()
        val builds = org.json.JSONObject(File("src/main/assets/builds.json").readText()).getJSONObject("b")
        assertEquals(catalog, builds.keys().asSequence().toSet())
    }

    @Test fun theListFitsTheCatalog() {
        val o = org.json.JSONObject(File("src/main/assets/builds.json").readText())
        val maps = o.getJSONArray("maps").length()
        for (k in o.getJSONObject("b").keys()) {
            assertEquals(k, BrawlerCatalog.canonicalKey(k))
            assertTrue(k, BrawlerCatalog.info(k) != null)
            val v = o.getJSONObject("b").getJSONArray(k)
            for (i in 0..1) assertTrue("$k $i", v.getString(i).length in listOf(1, maps + 1))
            assertEquals(k, 4, v.getJSONArray(2).length())
        }
    }
}
