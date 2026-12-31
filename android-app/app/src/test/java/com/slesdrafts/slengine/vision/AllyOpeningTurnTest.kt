package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.engine.upcomingAlliedTurn
import com.slesdrafts.slengine.model.*
import com.slesdrafts.slengine.vision.core.DraftFrameAnalyzer as CoreAnalyzer
import org.junit.Assert.*
import org.junit.Test

class AllyOpeningTurnTest {
    private val map = MapRecognitionResult(DraftMapInfo("CENTERSTAGE", "Center Stage", "BRAWLBALL"), .98, "")
    private val open = FrameAnalysisResult.EMPTY.copy(
        isDraftScreen = true, isPickPhase = true,
        picks = List(6) { SlotReading(true, false, 1.0, .0, null, 0f) })
    private fun first(team: TeamColor) = open.copy(detectedFirstPick = team, detectedTurnTeam = team)

    @Test fun firstLiveFrameUsesTheActualOrderBadgeForBothSides() {
        TestAssets.loadReferences()
        val wide = DraftFrameAnalyzer().analyze(TestAssets.liveFrame("phone-wide-pick-brawlball-centerstage.jpg"))
        val t = DraftStateTracker()
        val red = t.forPlayer(t.updateLive(wide, map)!!, 2)
        assertEquals(TeamColor.RED, red.currentTurnTeam)
        assertEquals(6, red.myPickNumber)
        assertFalse(red.isMyOwnPickTurn)
        assertEquals(listOf(0, 1), red.upcomingAlliedTurn()?.teammateSlots)

        t.reset()
        val phone = DraftFrameAnalyzer().analyze(TestAssets.liveFrame("phone-pick-gemgrab-empty.jpg"))
        val blue = t.forPlayer(t.updateLive(phone, map)!!, 0)
        assertEquals(TeamColor.BLUE, blue.currentTurnTeam)
        assertEquals(1, blue.myPickNumber)
        assertTrue(blue.isMyOwnPickTurn)
    }

    @Test fun oneReadableBadgeSufficesButTwoContradictoryOnesHaveNoWinner() {
        for (team in TeamColor.entries) {
            val last = if (team == TeamColor.BLUE) 5 else 6
            assertEquals(team, CoreAnalyzer.openingFirstPick(null, last))
            assertEquals(team, CoreAnalyzer.openingFirstPick(team, null))
            assertEquals(team, CoreAnalyzer.openingFirstPick(team, last))
            assertNull(CoreAnalyzer.openingFirstPick(team.opponent, last))
        }
        assertNull(CoreAnalyzer.openingFirstPick(null, null))
    }

    @Test fun coveringOrderBadgesOnAnActualFrameSuppressesTheInitialTurnUntilVisible() {
        TestAssets.loadReferences()
        val image = TestAssets.liveFrame("phone-wide-pick-brawlball-centerstage.jpg")
        val analyzer = DraftFrameAnalyzer()
        val clear = analyzer.analyze(image)
        val rects = clear.areas!!.picks
        analyzer.setOcclusion(listOf(rects[0][1], rects[2][1]))
        val hidden = analyzer.analyze(image)
        assertTrue(hidden.isPickPhase)
        assertNull(hidden.detectedFirstPick)
        assertNull(hidden.detectedTurnTeam)
        val t = DraftStateTracker()
        repeat(4) {
            assertNull(t.updateLive(hidden, map))
            assertTrue(t.waitingForOpeningTurn)
        }
        analyzer.setOcclusion(emptyList())
        assertEquals(TeamColor.RED, t.updateLive(analyzer.analyze(image), map)!!.currentTurnTeam)
        assertFalse(t.waitingForOpeningTurn)
    }

    @Test fun missingOrPartialSignalsDoNotAccumulateFalseVotesOrDefaultToBlue() {
        val red = first(TeamColor.RED)
        val t = DraftStateTracker()
        repeat(5) {
            assertNull(t.updateLive(open, map))
            assertNull(t.updateLive(red.copy(detectedTurnTeam = TeamColor.BLUE), map))
            assertNull(t.updateLive(red.copy(picks = open.picks.dropLast(1)), map))
            assertNull(t.updateLive(red.copy(picks = open.picks.mapIndexed { i, p -> p.copy(isHidden = i == 3) }), map))
        }
        assertEquals(TeamColor.RED, t.updateLive(red, map)!!.firstPick)
        assertNull(t.updateLive(first(TeamColor.BLUE), map))
        t.reset()
        assertFalse(t.waitingForOpeningTurn)
    }

    @Test fun stableBadgeResistsNoiseAndProvenLocksOverrideItPermanently() {
        val t = DraftStateTracker()
        repeat(3) { t.updateLive(first(TeamColor.RED), map) }
        assertEquals(TeamColor.RED, t.updateLive(open, map)!!.firstPick)
        repeat(4) { assertEquals(TeamColor.RED, t.updateLive(first(TeamColor.BLUE), map)!!.firstPick) }
        assertEquals(TeamColor.BLUE, t.updateLive(first(TeamColor.BLUE), map)!!.firstPick)
        val locked = first(TeamColor.BLUE).copy(picks = open.picks.toMutableList().apply {
            this[3] = SlotReading(false, true, .1, .2, "COLT", .93f)
        })
        repeat(2) { t.updateLive(locked, map) }
        repeat(6) {
            val proven = t.updateLive(locked, map)!!
            assertEquals(TeamColor.RED, proven.firstPick)
            assertEquals(TeamColor.BLUE, proven.currentTurnTeam)
            assertTrue(proven.isDoublePickTurn)
        }
    }
}
