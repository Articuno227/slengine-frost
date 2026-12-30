package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.*
import com.slesdrafts.slengine.service.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/** Keep this replay identical on both commits. Frame timestamps are synthetic, not a phone benchmark. */
class LiveTeamReplayTest {
    @Test fun replay() {
        val board = DraftSnapshot("GEMFORT", "Gem Fort", "GEMGRAB", DraftPhase.PICK,
            TeamColor.RED, emptyList(), listOf("COLT"), listOf("RICO"), myBlueSlot = 2)
        val local = QuickTeam(board.changeSignature, board, listOf("MAX", "PIPER"))
        val state = OverlayHudState(isLiveActive = true, snapshot = board, quickTeam = local)
        val ok = SlengineEvaluation(board.mapKey, .52, .8, TeamColor.BLUE,
            listOf(PickRecommendation("BROCK", "Brock", .56, partnerKey = "PIPER")), emptyList())
        val replies = listOf(null, ok.copy(picks = emptyList()), ok.copy(activeTeam = TeamColor.RED),
            ok.copy(mapKey = "OTHER"), ok.copy(picks = listOf(ok.picks.first().copy(key = "COLT"))),
            ok.copy(picks = listOf(ok.picks.first().copy(partnerKey = "RICO"))), ok)
        val tips = replies.map { teamTip(state.copy(evaluation = it))?.keys }
        assertEquals(local.keys, tips.first())
        assertEquals(listOf("BROCK", "PIPER"), tips.last())
        val first = board.copy(firstPick = TeamColor.BLUE, bluePicks = listOf("MAX"))
        val reversed = first.leadsToTeam(first.copy(redPicks = listOf("PIPER", "COLT")))
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { f ->
            f.writeInt(0x44435131)
            listOf("2000-01-01", "2100-01-01", "MAX,PIPER,COLT", "GEMFORT").forEach { f.writeUTF(it) }
            repeat(3) { f.writeShort(10 - it) }
            repeat(18) { f.writeShort(0) }
        }
        val field = RankedTable::class.java.getDeclaredField("table").apply { isAccessible = true }
        val saved = field.get(null)
        val sizes = try {
            field.set(null, RankedTable.read(bytes.toByteArray().inputStream()))
            (0..2).map { RankedTable.quick(board.copy(myBlueSlot = it), SlengineSettings()).size }
        } finally { field.set(null, saved) }

        val pace = ReadPace()
        pace.known(setOf("p3"), 1000L)
        // Optional new hook so the unmodified parent can execute this exact test.
        pace.javaClass.methods.firstOrNull { it.name == "pendingLock" }?.invoke(pace, true)
        val elapsed = (1..60).map { it * 1000L / 60 }.first {
            it >= pace.pictureMs(0, false, false, true, 1000L + it)
        }
        println("LIVE_REPLAY nextFrameMs=$elapsed usable=${tips.count { it != null }}/7 duoSizes=$sizes reverse=$reversed")
    }
}
