package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.DraftPhase
import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.EloEstimate
import com.slesdrafts.slengine.model.SetEnd
import com.slesdrafts.slengine.model.TeamColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LobbyEloTest {
    private fun draft(first: TeamColor, blue: List<String>, red: List<String>) = DraftSnapshot(
        mapKey = "PINBALLDREAMS", mapName = "Pinball Dreams", modeKey = "BRAWLBALL", phase = DraftPhase.PICK,
        firstPick = first, bluePicks = blue, redPicks = red, bans = listOf("GALE"),
    )

    /** Names as read by `netlify/functions/bs-draft.js`; the old `since`/`map` were ignored by the server. */
    @Test
    fun asksWithTheParametersOfTheServer() {
        val d = draft(TeamColor.BLUE, listOf("SURGE", "SAM"), listOf("BO"))
        assertEquals("${LobbyElo.ENDPOINT}?tag=ABC&ab=5&ma=PINBALLDREAMS&elo=immer&profile=1&br=SURGE%2CSAM&geg=BO", LobbyElo.url("ABC", d, 5, true))
        assertFalse(LobbyElo.url("ABC", d, 5, false).contains("br="))
    }

    @Test
    fun readsLobbyAndSetScore() {
        fun p(elo: String, we: Boolean, me: Boolean = false) = """{"tag":"X","name":"x","b":"BO","wir":$we,"ich":$me,"elo":$elo}"""
        val json = """{"stand":"1:0","fertig":false,"elo":9500,"spieler":[${p("9000", true)},${p("9600", true, true)},${p("null", true)},${p("9300", false)},${p("9300", false)},${p("9300", false)}]}"""
        val a = LobbyElo.parse(json, 100)
        assertEquals(listOf(105, 96, -96, -105), a.stakes)
        assertEquals("1:0", a.setScore)
        assertFalse(a.setFinished)
        val none = LobbyElo.parse("""{"stand":"0:0","fertig":false,"spieler":[]}""", 9000)
        assertNull(none.stakes)
        assertNull(none.setScore)
    }

    /** Values from the formula of the website (Build 753 / 798), incl. the floors at Masters and Mythic. */
    @Test
    fun stakesFollowTheWebsiteFormula() {
        assertEquals(listOf(105, 96, -50, -50), LobbyElo.stakes(listOf(8300), listOf(8300), 8300))
        assertEquals(listOf(107, 98, -97, -106), LobbyElo.stakes(listOf(7000), listOf(7000), 7000))
        assertEquals(-10, LobbyElo.stakes(listOf(6010), listOf(6010), 6010)[3])
    }

    /** Only what can still happen: after a win no 0:2, at 1:1 only the third game, at the end the result itself. */
    @Test
    fun endsFollowTheScoreOfTheSet() {
        fun elo(score: String?) = EloEstimate(listOf(48, 31, -22, -41), true, "", score)
        fun ends(score: String?) = SetEnd.of(.55, elo(score)).joinToString(" ") { "${it.label} ${it.eloText}" }
        assertEquals("2:0 +48 2:1 +31 1:2 \u221222 0:2 \u221241", ends(null))
        assertEquals("2:0 +48 2:1 +31 1:2 \u221222", ends("1:0"))
        assertEquals("2:1 +31 1:2 \u221222 0:2 \u221241", ends("0:1"))
        assertEquals("2:1 +31 1:2 \u221222", ends("1:1"))
        assertEquals("1:2 \u221222", ends("1:2"))
        for (score in listOf(null, "1:0", "0:1", "1:1", "2:0", "?")) assertEquals(100.0, SetEnd.of(.55, elo(score)).sumOf { it.percent }.toDouble(), 1.0)
        assertTrue(SetEnd.bluePercent(.55, elo("1:0")) > SetEnd.bluePercent(.55, null))
        assertTrue(SetEnd.bluePercent(.55, elo("0:1")) < SetEnd.bluePercent(.55, null))
        assertEquals(SetEnd.bluePercent(.55, null), SetEnd.bluePercent(.55, elo("2:0")))
        assertNull(SetEnd.of(.55, null)[0].elo)
    }

    @Test
    fun belowMastersTheEloIsInexact() {
        fun at(elo: Int) = LobbyElo.parse("""{"stand":"0:1","spieler":[{"wir":true,"ich":true,"elo":$elo},{"wir":false,"elo":9000}]}""", null).inexact
        assertTrue(at(8249))
        assertFalse(at(8250))
        // The numbers stand there all the same, marked as close.
        val rough = LobbyElo.parse("""{"stand":"0:1","spieler":[{"wir":true,"ich":true,"elo":7000},{"wir":false,"elo":7000}]}""", null)
            .let { EloEstimate(it.stakes!!, true, "", setScore = it.setScore, inexact = it.inexact) }
        assertEquals(listOf("+98", "\u221297", "\u2212106"), SetEnd.of(.55, rough).map { it.eloText })
        // The own account counts, not the team.
        assertTrue(LobbyElo.parse("""{"elo":7000,"spieler":[{"wir":true,"elo":9000},{"wir":false,"elo":9000}]}""", null).inexact)
    }

    /** The real number only if it fits to the result, else the one worked out. */
    @Test
    fun whatTheSetBrought() {
        val stakes = listOf(107, 98, -97, -106)
        assertEquals(104 to true, LobbyElo.result("2:1", 9000, 9104, stakes))
        assertEquals(-95 to true, LobbyElo.result("1:2", 9000, 8905, stakes))
        // The profile is late, unknown, or shows another set.
        assertEquals(98 to false, LobbyElo.result("2:1", 9000, 9000, stakes))
        assertEquals(98 to false, LobbyElo.result("2:1", null, 9104, stakes))
        assertEquals(98 to false, LobbyElo.result("2:1", 9000, 8900, stakes))
        assertEquals(-106 to false, LobbyElo.result("0:2", 9000, 7000, stakes))
        assertNull(LobbyElo.result("1:1", 9000, 9104, stakes))
        assertNull(LobbyElo.result(null, 9000, 9104, stakes))
        assertNull(LobbyElo.result("2:0", 9000, 9000, null))
        // Then only this number stands there, without the mark.
        val over = SetEnd.of(.55, EloEstimate(stakes, true, "", "2:1", inexact = false, real = 104))
        assertEquals(listOf("+104"), over.map { it.eloText })
        assertEquals(true, com.slesdrafts.slengine.model.OverlayHudState(eloEstimate = EloEstimate(stakes, true, "", "2:1")).setWon)
        assertNull(com.slesdrafts.slengine.model.OverlayHudState(eloEstimate = EloEstimate(stakes, true, "", "1:1")).setWon)
        assertEquals(9104, LobbyElo.parse("""{"elo":9104,"spieler":[]}""", 100).myElo)
        assertNull(LobbyElo.parse("""{"elo":null,"spieler":[]}""", 100).myElo)
    }

    @Test
    fun everyPickGetsItsOwnStateBeforeAndAfter() {
        val d = draft(TeamColor.RED, listOf("A", "B", "C"), listOf("D", "E", "F"))
        fun around(k: String, t: TeamColor) = d.stateAround(k, t)!!.let { (b, a) -> listOf(b.bluePicks, b.redPicks, a.bluePicks, a.redPicks).map { it.joinToString("") } }
        assertEquals(listOf("", "", "", "D"), around("D", TeamColor.RED))
        assertEquals(listOf("A", "D", "AB", "D"), around("B", TeamColor.BLUE))
        assertEquals(listOf("AB", "DEF", "ABC", "DEF"), around("C", TeamColor.BLUE))
        assertTrue(d.stateAround("C", TeamColor.BLUE)!!.second.phase == DraftPhase.FINISHED)
        // A pick is missing: the order does not fit, so nothing is guessed.
        assertNull(draft(TeamColor.RED, listOf("A", "B"), emptyList()).stateAround("A", TeamColor.BLUE))
        assertNull(d.stateAround("Z", TeamColor.BLUE))
    }
}
