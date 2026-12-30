package com.slesdrafts.slengine.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class ComfortListsTest {
    @Test fun moveOnlyChosenBrawlerAcrossLists() {
        val before = ComfortLists(setOf("DYNA", "COLT"), setOf("DYNAMIKE", "LOU"))
        val after = before.choose("Dynamike", ComfortChoice.LESS_COMFORTABLE)
        assertEquals(setOf("COLT"), after.comfortable)
        assertEquals(setOf("DYNAMIKE", "LOU"), after.lessComfortable)
        assertEquals(ComfortLists(setOf("COLT", "DYNAMIKE"), setOf("LOU")),
            after.choose("DYNA", ComfortChoice.COMFORTABLE))
    }
    @Test fun clearAndUnknown() {
        val before = ComfortLists(setOf("COLT"), setOf("COLT", "LOU"))
        assertEquals(ComfortLists(emptySet(), setOf("LOU")), before.choose("COLT", ComfortChoice.CLEAR))
        assertEquals(before, before.choose("Not a brawler", ComfortChoice.COMFORTABLE))
    }
}
