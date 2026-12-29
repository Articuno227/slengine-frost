package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*
import com.slesdrafts.slengine.service.teamTip
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.time.LocalDate

class RankedTableTest {
    private val today = LocalDate.parse("2026-12-29")
    private val d = DraftSnapshot("GEMFORT", "Gem Fort", "GEMGRAB", DraftPhase.PICK,
        TeamColor.BLUE, emptyList(), emptyList(), listOf("SHELLY"), myBlueSlot = 2)
    private fun table(): RankedTable {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { f ->
            f.writeInt(0x44435131)
            listOf("2026-12-17", "2027-01-09", "RICO,COLT,MAX,SHELLY,BELLE", "GEMFORT").forEach { f.writeUTF(it) }
            listOf(150, 125, 100, 200, -32768).forEach { f.writeShort(it) }
            repeat(50) { f.writeShort(if (it == 25 + 5 + 2) 150 else 0) }
        }
        return RankedTable.read(bytes.toByteArray().inputStream())
    }

    @Test fun neverSuggestsBannedTakenOrSparsePicks() {
        val t = table()
        assertEquals(listOf("RICO"), t.suggest(d, today))
        assertEquals(listOf("COLT"), t.suggest(d.copy(bans = listOf("SHELLY", "RICO")), today))
        assertTrue(t.suggest(d.copy(bans = listOf("SHELLY","RICO","COLT","MAX")), today).isEmpty())
        val pair = d.copy(firstPick = TeamColor.RED, redPicks = listOf("MAX"))
        assertEquals(listOf("COLT", "RICO"), t.suggest(pair, today))
        assertTrue(t.suggest(pair.copy(bluePicks = listOf("RICO", "COLT")), today).isEmpty())
    }

    @Test fun refusesUnknownMapsAndExpiredWindows() {
        val t = table()
        assertTrue(t.suggest(d, LocalDate.parse("2027-01-09")).isEmpty())
        assertTrue(t.suggest(d, LocalDate.parse("2026-12-16")).isEmpty())
        assertTrue(t.suggest(d.copy(mapKey = "OTHER"), today).isEmpty())
        assertTrue(runCatching { RankedTable.read(byteArrayOf(1, 2).inputStream()) }.isFailure)
    }

    @Test fun fullAnswerSupersedesLocalResult() {
        val local = QuickTeam(d.changeSignature, d, listOf("RICO"))
        val hud = OverlayHudState(isLiveActive = true, snapshot = d, quickTeam = local)
        assertEquals(listOf("RICO"), teamTip(hud)?.keys)
        val full = SlengineEvaluation(d.mapKey, .5, .8, TeamColor.BLUE,
            listOf(PickRecommendation("MAX", "Max", .6)), emptyList())
        assertEquals(listOf("MAX"), teamTip(hud.copy(evaluation = full))?.keys)
        assertNull(teamTip(hud.copy(snapshot = d.copy(bans = listOf("RICO")))))
    }
}
