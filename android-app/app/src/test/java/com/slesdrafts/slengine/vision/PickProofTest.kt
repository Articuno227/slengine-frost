package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.engine.DraftShare
import com.slesdrafts.slengine.engine.LobbyElo
import com.slesdrafts.slengine.model.DraftMapInfo
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.TeamColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Only a pick order that was really seen may be shared. */
class PickProofTest {
    private val keys = listOf("COLT", "MAX", "EDGAR", "VINCE", "BO", "NITA")
    private val map = MapRecognitionResult(DraftMapInfo("BELLESROCK", "Belle's Rock", "KNOCKOUT"), .9, "")
    private val empty = SlotReading(true, false, 1.0, .0, null, 0f)
    private val hidden = empty.copy(isHidden = true)
    private fun locked(key: String) = SlotReading(false, true, .1, .2, key, .9f)

    private inner class Game {
        val tracker = DraftStateTracker()
        val made = LinkedHashMap<Int, String>()
        var last: DraftSnapshot? = null

        fun look(n: Int = 3, cover: Int? = null) = apply {
            repeat(n) {
                last = tracker.update(FrameAnalysisResult.EMPTY.copy(isDraftScreen = true, isPickPhase = true, isBanPhase = false,
                    picks = List(6) { i -> if (i == cover) hidden else made[i]?.let(::locked) ?: empty }, bans = emptyList()), map)
            }
        }

        fun pick(vararg places: Int) = apply { places.forEach { made[it] = keys[it] }; look() }
    }

    @Test fun everyPickSeen() {
        val o = Game().look().pick(4).pick(2).pick(0).pick(5).pick(3).pick(1).last!!.order!!
        assertEquals(TeamColor.RED, o.first)
        assertEquals(listOf("BO", "EDGAR", "COLT", "NITA", "VINCE", "MAX"), o.picks)
        assertTrue(o.exact)
    }

    @Test fun doublePickInTheSamePicture() {
        val o = Game().look().pick(0).pick(3, 4).pick(1).pick(2).pick(5).last!!.order!!
        assertEquals(TeamColor.BLUE, o.first)
        assertFalse(o.exact)
        assertEquals("COLT", o.picks.first())
        assertEquals("NITA", o.picks.last())
    }

    @Test fun notBeforeTheEnd() = assertNull(Game().look().pick(0).pick(3).last!!.order)

    @Test fun cameTooLate() = assertNull(Game().pick(0, 3).pick(4).pick(1).pick(2).pick(5).last!!.order)

    /** The window lay on red while red picked: its picks appear later than they were made. */
    @Test fun coveredPlace() {
        val g = Game().look().pick(0)
        g.made[3] = keys[3]; g.look(3, cover = 3)
        g.pick(4).pick(1).pick(2).pick(5)
        assertFalse(g.last!!.order!!.exact && g.last!!.order!!.picks[1] == "BO")
        val h = Game().look().pick(0)
        h.made[3] = keys[3]; h.made[4] = keys[4]; h.look(3, cover = 3)
        h.made[1] = keys[1]; h.look(3, cover = 3)
        assertNull(h.pick(2).pick(5).last!!.order)
    }

    @Test fun placesSwappedAfterThePick() {
        val g = Game().look().pick(0).pick(3).pick(4)
        g.made[3] = keys[4]; g.made[4] = keys[3]; g.look(8)
        assertNull(g.pick(1).pick(2).pick(5).last!!.order)
    }

    @Test fun aSecondDraftStartsFromNothing() {
        val g = Game().look().pick(0).pick(3).pick(4).pick(1).pick(2).pick(5)
        g.tracker.reset(); g.made.clear()
        assertNull(g.pick(0, 1, 2, 3, 4, 5).last!!.order)
    }

    @Test fun whatIsSent() {
        val d = Game().look().pick(3).pick(0).pick(1).pick(4).pick(5).pick(2).last!!.copy(bans = listOf("A", "B"), blueBans = listOf("A"), redBans = listOf("B"))
        val b = DraftShare.body("x", d, 5L, 19, "1.2", true to "2:1")!!
        assertEquals("b", b.getString("wir"))
        assertEquals("[\"VINCE\",\"COLT\",\"MAX\",\"BO\",\"NITA\",\"EDGAR\"]", b.getJSONArray("picks").toString())
        assertEquals("[\"B\"]", b.getJSONArray("bansA").toString())
        assertEquals(2, b.getInt("gen"))
        assertTrue(b.getBoolean("sieg") && b.getBoolean("geprueft"))
        // Whatever is added later: this list is what the settings and the privacy page promise.
        assertEquals(setOf("id", "t0", "mo", "ma", "wir", "picks", "seiten", "bans", "bansA", "bansB", "fpq", "bw", "gen", "profil", "build", "rang", "sieg", "stand", "geprueft"), b.keys().asSequence().toSet())
        assertFalse(DraftShare.body("x", d, 5L, null, "1.2", null)!!.has("sieg"))
        assertNull(DraftShare.body("x", d.copy(order = null), 5L, 19, "1.2", null))
    }

    @Test fun resultOnlyFromTheSameMatch() {
        assertEquals(true, LobbyElo.parse("""{"fertig":true,"geprueft":true,"sieg":true,"stand":"2:0"}""", null).won)
        assertEquals(false, LobbyElo.parse("""{"fertig":true,"geprueft":true,"sieg":false,"stand":"1:2"}""", null).won)
        assertNull(LobbyElo.parse("""{"fertig":true,"geprueft":false,"sieg":true}""", null).won)
        assertNull(LobbyElo.parse("""{"fertig":false,"geprueft":true,"sieg":null}""", null).won)
    }
}
