package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.model.*
import com.slesdrafts.slengine.vision.core.DraftFrameAnalyzer as CoreAnalyzer
import com.slesdrafts.slengine.vision.core.NamePlace
import com.slesdrafts.slengine.vision.core.NormRect
import com.slesdrafts.slengine.vision.core.RgbaFrame
import org.junit.Assert.*
import org.junit.Test

class AllySlotTest {
    private val open = DraftSnapshot("CENTERSTAGE", "Center Stage", "BRAWLBALL", DraftPhase.PICK,
        TeamColor.RED, emptyList(), emptyList(), emptyList())
    private val player = LiveBlueSlot()
    private var clock = 10_000L
    private var reads = 0
    private val labels = List(3) { i -> NamePlace.Shape(.5f, FloatArray(3) { if (it == i) 1f else 0f }) }

    private fun see(rows: List<NamePlace.Shape?>, anchor: Int? = null, name: String? = "test",
                    board: DraftSnapshot = open, resumed: Boolean = false, allow: Boolean = true): Int? {
        clock += 200
        return player.read(board, name, clock, resumed, allow, { rows }) { reads++; anchor }
    }

    @Test fun followsTheSecondProcessedFrameAcrossBansAndPicksForAllSixOrders() {
        // The demo has anonymized strips. Use its measured geometry/background and synthetic glyphs.
        TestAssets.loadReferences()
        val f = TestAssets.liveFrame("phone-wide-pick-brawlball-centerstage.jpg")
        val real = CoreAnalyzer().analyze(RgbaFrame().also { it.copyFromArgb(f.pixels, f.width, f.height) })
        assertEquals(TeamColor.RED, real.detectedFirstPick)
        val strips = real.blueNameNormalizedRects
        assertEquals(3, strips.size)
        fun rows(order: List<Int>) = strips.mapIndexed { i, strip ->
            val id = order[i]
            val left = (strip.x * f.width).toInt() + 40 - i * 4
            val top = ((strip.y + strip.height * .30) * f.height).toInt()
            NamePlace.shape(f.width, f.height, strip) { x, y ->
                val a = x - left
                val b = y - top
                val color = f.pixels[y * f.width + x]
                if (a in 0..(70 + 9 * id) && b in 0..14 &&
                    (a % (9 + 3 * id) < 3 || b in id * 5..id * 5 + 2)) 255
                else minOf(color shr 16 and 255, color shr 8 and 255, color and 255)
            }
        }
        val start = listOf(0, 1, 2)
        val original = rows(start)
        assertTrue(original.all { it != null })
        for (a in start) for (b in start - a) {
            val order = listOf(a, b, 3 - a - b)
            val after = rows(order)
            for (owner in start) {
                player.reset()
                val target = order.indexOf(owner)
                assertEquals(owner, see(original, owner, board = open.copy(phase = DraftPhase.BAN)))
                assertEquals(owner.takeIf { it == target }, see(after, allow = false))
                assertEquals(owner != target, player.moving)
                assertEquals(target, see(after, allow = false))
                assertFalse(player.moving)
                assertEquals(target, see(after))
            }
        }
        assertEquals(18, reads)
    }

    @Test fun noAccountMissingAnchorOrAmbiguousRecognitionNeverGuessesTheOwner() {
        assertNull(see(labels, anchor = 1, name = null))
        assertNull(see(labels, allow = false))
        assertEquals(0, reads)
        assertNull(see(labels))
        assertNull(see(labels.reversed()))
        assertFalse(player.moving)
        player.reset()
        assertNull(see(listOf(labels[0], labels[0], labels[2]), 0))
        player.reset()
        assertNull(see(listOf(null, labels[1], labels[2]), 0))
        assertNull(see(labels))
        assertFalse(player.moving)
    }

    @Test fun flashCoverAndDuplicateInterruptTheMoveAndNeverPublishTheOldRow() {
        assertEquals(0, see(labels, 0))
        val swap = labels.reversed()
        assertNull(see(swap))
        assertTrue(player.moving)
        player.interrupt()
        assertFalse(player.moving)
        assertNull(see(swap))
        assertNull(see(listOf(null, labels[1], labels[0])))
        assertFalse(player.moving)
        assertNull(see(swap))
        assertNull(see(listOf(labels[0], labels[1], labels[0])))
        assertFalse(player.moving)
        assertNull(see(swap))
        assertEquals(2, see(swap))
        assertEquals(1, reads)
        assertNull(see(emptyList()))
        assertEquals(2, see(swap))
        val area = NormRect(.12, .20, .18, .04)
        assertTrue(LiveBlueSlot.covered(area, listOf(NormRect(.25, .19, .4, .25))))
        assertFalse(LiveBlueSlot.covered(area, listOf(NormRect(.32, .19, .4, .25))))
    }

    @Test fun interruptedSwapRecoversAndTheNextDraftOrAccountNeedsItsOwnAnchor() {
        assertEquals(0, see(labels, 0))
        assertNull(see(labels.reversed()))
        assertEquals(0, see(labels))
        assertNull(see(labels, name = "other", allow = false))
        assertEquals(1, see(labels, 1, name = "other"))
        assertNull(see(labels, name = "other", resumed = true, allow = false))
        assertEquals(2, see(labels, 2))
        assertNull(see(labels, board = open.copy(mapKey = "HIDEOUT"), allow = false))
        assertNull(see(labels, name = null))
        assertFalse(player.moving)
    }

    @Test fun ocrBudgetDoesNotGrowWhenSearchFails() {
        repeat(320) { assertNull(see(labels)) }
        assertEquals(10, reads)
    }
}
