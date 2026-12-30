package com.slesdrafts.slengine.model

import org.junit.Assert.*
import org.junit.Test

class AccountFamiliarityTest {
    private val loaded = 1_800_000_000_000L
    private val keys = BrawlerCatalog.all.map { it.key }.distinct()

    @Test fun fullRosterUsesRelativeProgressionAndNeverPunishesUnknownOrLowCounts() {
        val roster = keys.take(110)
        assertEquals(110, roster.size)
        val powers = roster.associateWith { 11 }
        val cups = roster.drop(10).mapIndexed { i, key -> key to (100 + i * 20) }.toMap()
        val profile = ConnectedAccount("TEST", "Synthetic", 0, null, null, powers, emptySet(), cups, loadedAtMs = loaded)
        val evidence = profile.familiarity
        assertEquals(110, evidence.rosterBrawlerCount)
        assertEquals(100, evidence.observedBrawlerCount)
        assertEquals(100.0 / 110, evidence.coverage, 1e-12)
        assertTrue(evidence.hasEvidence(loaded))
        assertTrue(evidence.score(roster.last(), loaded) > evidence.score(roster[90], loaded))
        assertTrue(evidence.score(roster[90], loaded) > 0.0)
        assertEquals(0.0, evidence.score(roster.first(), loaded), 0.0) // unknown
        assertEquals(0.0, evidence.score(roster[10], loaded), 0.0) // known low, not penalized
        assertEquals(0.0, evidence.score("not a brawler", loaded), 0.0)
        for (key in roster) assertTrue(evidence.score(key, loaded) in 0.0..1.0)
        assertEquals(50, evidence.positiveSignalBrawlerCount)
    }

    @Test fun tiesAndPartialCoverageAreConservative() {
        val roster = keys.take(16)
        val cups = roster.take(8).zip(listOf(50, 200, 300, 500, 600, 900, 1600, 1600)).toMap()
        val completeRoster = roster.take(8).associateWith { 11 }
        val partialRoster = roster.associateWith { 11 }
        val full = AccountFamiliarity.from(completeRoster, cups, loaded)
        val partial = AccountFamiliarity.from(partialRoster, cups, loaded)
        val top = roster[7]
        assertTrue(full.score(top, loaded) > 0.0)
        assertEquals(full.score(roster[6], loaded), full.score(top, loaded), 0.0)
        assertEquals(.5, partial.coverage, 0.0)
        assertEquals(full.score(top, loaded) / 2, partial.score(top, loaded), 1e-12)
        assertTrue(full.score(top, loaded) > full.score(roster[5], loaded))
        val sparse = AccountFamiliarity.from(keys.take(17).associateWith { 11 }, cups, loaded)
        assertFalse(sparse.hasEvidence(loaded))
        assertEquals(0.0, sparse.score(top, loaded), 0.0)
        // A newer server roster is not artificially treated as fully observed.
        val unknownRoster = partialRoster + mapOf("NOTCATALOGUED" to 11)
        val unknown = AccountFamiliarity.from(unknownRoster, cups + ("NOTCATALOGUED" to 9999), loaded)
        assertEquals(17, unknown.rosterBrawlerCount)
        assertEquals(8, unknown.observedBrawlerCount)
        assertFalse(unknown.hasEvidence(loaded))
    }

    @Test fun missingZeroAndFlatProfilesRemainNeutral() {
        val roster = keys.take(10)
        val powers = roster.associateWith { 11 }
        val few = roster.take(4).zip(listOf(200, 400, 800, 2000)).toMap()
        val zero = roster.associateWith { 0 }
        val flat = roster.associateWith { 1000 }
        for (cups in listOf(emptyMap(), few, zero, flat)) {
            val evidence = AccountFamiliarity.from(powers, cups, loaded)
            assertFalse(evidence.hasEvidence(loaded))
            assertEquals(0, evidence.positiveSignalBrawlerCount)
            assertEquals(0.0, evidence.score(roster.last(), loaded), 0.0)
        }
        assertFalse(AccountFamiliarity.from(emptyMap(), flat, loaded).hasEvidence(loaded))
    }

    @Test fun conflictingAliasesAndUnownedBrawlersAreNotEvidence() {
        val roster = listOf("ELPRIMO", "SHELLY", "NITA", "COLT", "BO", "DYNAMIKE")
        val powers = roster.associateWith { 11 }
        val cups = roster.zip(listOf(900, 100, 200, 300, 400, 3000)).toMap()
        val honest = AccountFamiliarity.from(powers, cups, loaded)
        assertEquals(honest.score("EL PRIMO", loaded), honest.score("PRIMO", loaded), 0.0)
        assertTrue(honest.score("EL PRIMO", loaded) > 0.0)
        val conflicted = AccountFamiliarity.from(powers, cups + mapOf("PRIMO" to 5, "FRANK" to 9999), loaded)
        assertEquals(5, conflicted.observedBrawlerCount)
        assertEquals(0.0, conflicted.score("ELPRIMO", loaded), 0.0)
        assertEquals(0.0, conflicted.score("FRANK", loaded), 0.0)
        assertTrue(conflicted.score("DYNA", loaded) > 0.0)
    }

    @Test fun freshnessAndRefreshingAccountCannotRetainOldEvidence() {
        val roster = keys.take(8)
        val powers = roster.associateWith { 11 }
        val cups = roster.zip(listOf(200, 300, 400, 500, 600, 900, 1200, 1800)).toMap()
        val profile = ConnectedAccount("TEST", "Synthetic", 0, null, null, powers, emptySet(), cups, loadedAtMs = loaded)
        val top = roster.last()
        val age = AccountFamiliarity.MAX_PROFILE_AGE_MS
        assertTrue(profile.familiarity.score(top, loaded + age) > 0.0)
        assertEquals(0.0, profile.familiarity.score(top, loaded + age + 1), 0.0)
        assertEquals(0.0, profile.familiarity.score(top, loaded - 1), 0.0)
        assertFalse(profile.copy(loadedAtMs = 0L).familiarity.hasEvidence(loaded))
        assertEquals(0.0, profile.copy(brawlerTrophies = emptyMap()).familiarity.score(top, loaded), 0.0)
        assertTrue(profile.copy(loadedAtMs = loaded + age + 1).familiarity.hasEvidence(loaded + age + 1))
        assertTrue(profile.familiarity.hasEvidence(loaded))  // Original remains unchanged.
    }
}
