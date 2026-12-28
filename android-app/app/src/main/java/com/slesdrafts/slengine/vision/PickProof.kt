package com.slesdrafts.slengine.vision

import com.slesdrafts.slengine.model.PickOrder
import com.slesdrafts.slengine.model.TeamColor

/**
 * Which pick came before which: only what was really seen counts. A pick is earlier than another one when its
 * checkmark stood there in at least two pictures while the other place was still open and visible.
 * Same logic as iOS `PickProof.swift`.
 */
class PickProof {
    private val before = Array(6) { IntArray(6) }
    private val locked = BooleanArray(6)
    private val openAgain = IntArray(6)
    private var void = false

    fun reset() {
        for (i in 0 until 6) forget(i)
        void = false
    }

    /** The place is open again: what was seen of it belongs to another pick. */
    fun forget(i: Int) {
        for (j in 0 until 6) { before[i][j] = 0; before[j][i] = 0 }
        locked[i] = false
        openAgain[i] = 0
    }

    /** A made pick shows another brawler: read wrongly, or two players swapped places. The order is not sure any more. */
    fun giveUp() { void = true }

    fun see(readings: List<SlotReading>) {
        if (readings.size != 6) return
        // All checkmarks gone at once: a flash or the end of the draft, not six open places.
        if (readings.none { it.isLocked } && locked.count { it } >= 2) return
        val open = BooleanArray(6) { !readings[it].isLocked && !readings[it].isHidden }
        for (i in 0 until 6) {
            if (readings[i].isLocked) { locked[i] = true; openAgain[i] = 0 }
            else if (open[i] && locked[i] && ++openAgain[i] >= 3) forget(i)
        }
        for (i in 0 until 6) if (readings[i].isLocked) for (j in 0 until 6) if (open[j] && !locked[j]) before[i][j]++
    }

    /** null unless every step of the 1-2-2-1 order was seen. [keys]: the brawlers on the six places. */
    fun order(keys: List<String?>): PickOrder? {
        if (void || keys.size != 6 || keys.any { it == null }) return null
        fun sure(i: Int, j: Int) = before[i][j] >= LOOKS && before[j][i] == 0
        val p = (0 until 6).sortedByDescending { i -> (0 until 6).count { sure(i, it) } }
        val steps = listOf(listOf(p[0]), listOf(p[1], p[2]), listOf(p[3], p[4]), listOf(p[5]))
        for (s in 0 until 3) for (i in steps[s]) for (j in steps.drop(s + 1).flatten()) if (!sure(i, j)) return null
        val first = p[0] / 3
        if (p.map { it / 3 } != listOf(first, 1 - first, 1 - first, first, first, 1 - first)) return null
        return PickOrder(p.map { keys[it]!! }, if (first == 0) TeamColor.BLUE else TeamColor.RED, sure(p[1], p[2]) && sure(p[3], p[4]))
    }

    private companion object { const val LOOKS = 2 }
}
