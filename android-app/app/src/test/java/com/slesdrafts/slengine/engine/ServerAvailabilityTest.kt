package com.slesdrafts.slengine.engine

import org.junit.Assert.*
import org.junit.Test

class ServerAvailabilityTest {
    @Test fun dailyLimitWithoutServerResetIsPersistentAndCannotBeBypassedByRestart() {
        var now = 1000L
        var saved = 0L
        val gate = ServerAvailability { now }
        gate.restoreDailyLimit(0L) { saved = it }
        assertTrue(runCatching { gate.observe(429) }.exceptionOrNull() is SlesdraftsApp.RateLimitedException)
        assertEquals(Long.MAX_VALUE, saved)
        now += 7 * 24 * 60 * 60 * 1000L
        assertTrue(gate.isRateLimited)
        val restarted = ServerAvailability { now }
        restarted.restoreDailyLimit(saved) { saved = it }
        assertTrue(runCatching { restarted.requireAvailable() }.exceptionOrNull() is SlesdraftsApp.RateLimitedException)
    }

    @Test fun validRetryAfterIsHonoredButInvalidResetDoesNotGuess() {
        var now = 1000L
        val gate = ServerAvailability { now }
        runCatching { gate.observe(429, "60") }
        assertEquals(61_000L, gate.dailyLimitUntil.value)
        now = 60_999L
        assertTrue(gate.isRateLimited)
        now++
        assertFalse(gate.isRateLimited)
        gate.requireAvailable()
        val unknown = ServerAvailability { now }
        runCatching { unknown.observe(429, "0") }
        assertEquals(Long.MAX_VALUE, unknown.dailyLimitUntil.value)
    }

    @Test fun httpDateUsesServerClockNotLocalTimezone() {
        val gate = ServerAvailability { 1000L }
        runCatching { gate.observe(429, "Wed, 30 Dec 2026 15:01:00 GMT", "Wed, 30 Dec 2026 15:00:00 GMT") }
        assertEquals(61_000L, gate.dailyLimitUntil.value)
    }

    @Test fun any503BlocksFiveMinutesWithoutAutomaticFollowup() {
        var now = 2000L
        var saved = 0L
        val gate = ServerAvailability { now }
        gate.restorePause(0L) { saved = it }
        assertTrue(runCatching { gate.observe(503, "0") }.exceptionOrNull() is SlesdraftsApp.PausedException)
        assertTrue(gate.isPaused)
        assertFalse(gate.isRateLimited)
        assertEquals(302_000L, gate.pausedUntilMs)
        assertEquals(302_000L, saved)
        val restarted = ServerAvailability { now }
        restarted.restorePause(saved) { saved = it }
        assertTrue(restarted.isPaused)
        assertTrue(runCatching { gate.requireAvailable() }.exceptionOrNull() is java.net.ProtocolException)
        now = 301_999L
        assertTrue(gate.isPaused)
        now++
        gate.requireAvailable()
        assertFalse(gate.isPaused)
        assertFalse(restarted.isPaused)
    }
}
