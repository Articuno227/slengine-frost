package com.slesdrafts.slengine.service

import com.slesdrafts.slengine.vision.core.NormRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowedMarksTest {
    @Test fun coveredAndUnrequestedMissesDoNotRetireAMark() {
        val marks = FollowedMarks()
        val area = NormRect(.4, .1, .6, .9)
        val cell = NormRect(.6, .35, .1, .1)
        val keys = setOf("GALE")
        fun update(cells: Map<String, NormRect>, asked: Set<String> = keys, covered: List<NormRect> = emptyList()) =
            marks.found(cells, asked, 20, 670, area, covered, 50, 1000)
        fun current() = marks.at(20, 0.0, 670, area, emptyList(), 50, width = 1000)
        update(mapOf("GALE" to cell))
        val first = current()
        repeat(3) {
            update(emptyMap(), covered = listOf(cell))
            update(emptyMap(), asked = setOf("RICO"))
        }
        update(emptyMap())
        assertEquals(first, current())
        val moved = cell.copy(x = .7)
        update(mapOf("GALE" to moved))
        update(emptyMap())
        assertEquals(moved, current()["GALE"])
        assertEquals(cell, first["GALE"])
        update(emptyMap())
        assertTrue(current().isEmpty())
    }
}
