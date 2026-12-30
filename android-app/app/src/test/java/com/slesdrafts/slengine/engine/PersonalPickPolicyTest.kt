package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.PickRecommendation
import org.junit.Assert.*
import org.junit.Test

class PersonalPickPolicyTest {
    private fun ranked(rank: Int, key: String, chance: Double, shown: Double = chance, partner: String? = null) =
        RankedAdvice(rank, PickRecommendation(key, key, chance, rawScore = 1.23, reasons = listOf("Server reason"),
            chanceAfter = shown, partnerKey = partner))

    @Test fun manualDiscomfortIsSoftAndPreservesServerObjects() {
        val top = ranked(1, "CHUCK", .61)
        val alternative = ranked(3, "LOU", .60)
        val entries = listOf(top, alternative)
        val result = PersonalPickPolicy.choose(entries, listOf("Chuck"))!!
        assertSame(alternative, result.ranked)
        assertEquals(PersonalPickReason.LESS_COMFORTABLE, result.reason)
        assertEquals(.60, result.ranked.recommendation.winChance, 0.0)
        assertEquals(listOf(top, alternative), entries)
        assertNull(PersonalPickPolicy.choose(listOf(top, ranked(2, "LOU", .58)), listOf("CHUCK")))
        assertNull(PersonalPickPolicy.choose(entries, listOf("CHUCK", "LOU")))
    }

    @Test fun familiarityCanOnlyBreakNearTiesAndNeverReorderOnChanceAlone() {
        val top = ranked(1, "CHUCK", .61)
        val close = ranked(2, "LOU", .607)
        assertNull(PersonalPickPolicy.choose(listOf(top, ranked(2, "LOU", .7)), emptyList()))
        assertEquals(close, PersonalPickPolicy.choose(listOf(top, close), emptyList()) { if (it == "LOU") 1.0 else 0.0 }?.ranked)
        assertNull(PersonalPickPolicy.choose(listOf(top, ranked(2, "LOU", .6)), emptyList()) { if (it == "LOU") 1.0 else 0.0 })
        assertNull(PersonalPickPolicy.choose(listOf(top, close), emptyList()) { Double.NaN })
        assertNull(PersonalPickPolicy.choose(listOf(top, close.copy(recommendation = close.recommendation.copy(chanceAfter = .58))), listOf("CHUCK")))
    }

    @Test fun localNotebookSignalHasSameStrictBoundAndExplicitProvenance() {
        val top = ranked(1, "CHUCK", .61)
        val close = ranked(2, "LOU", .607)
        val result = PersonalPickPolicy.choose(listOf(top, close), emptyList(),
            localFamiliarity = { if (it == "LOU") 1.0 else 0.0 })!!
        assertSame(close, result.ranked)
        assertEquals(PersonalPickReason.LOCAL_MATCH_FAMILIARITY, result.reason)
        assertNull(PersonalPickPolicy.choose(listOf(top, ranked(2, "LOU", .60)), emptyList(),
            localFamiliarity = { if (it == "LOU") 100.0 else 0.0 }))
        assertNull(PersonalPickPolicy.choose(listOf(top, close), emptyList(),
            localFamiliarity = { Double.NaN }))
    }

    @Test fun pairsAndDeepRankedRowsAreNotPersonalized() {
        val top = ranked(1, "CHUCK", .61, partner = "LOU")
        assertNull(PersonalPickPolicy.choose(listOf(top, ranked(2, "RICO", .61)), listOf("CHUCK")))
        val single = ranked(1, "CHUCK", .61)
        val entries = listOf(single, ranked(2, "PIPER", .50), ranked(3, "COLT", .50), ranked(4, "ASH", .50),
            ranked(5, "LOU", .61))
        assertNull(PersonalPickPolicy.choose(entries, listOf("CHUCK")))
    }
}
