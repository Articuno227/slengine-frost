package com.slesdrafts.slengine.service

import org.junit.Assert.assertEquals
import org.junit.Test

class PickExplanationTest {
    @Test fun keepsFirstEvidenceOfEachCandidate() {
        assertEquals("Counters Mortis", concisePickReason(listOf("Counters Mortis", "Fits the team")))
        assertEquals("Strong on this map", concisePickReason(listOf(" ", "Strong on this map")))
        assertEquals("", concisePickReason(emptyList()))
    }

    @Test fun singleLineOnlyWithoutChangingMeaning() {
        assertEquals("Plays well with Colt", concisePickReason(listOf("  Plays well\nwith\tColt ")))
        assertEquals("Strong pair", concisePickReason(listOf("Strong pair")))
    }
}
