package com.slesdrafts.slengine.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** One gate shared by every Slesdrafts request. 429 may have a server-provided reset;
 * without one, the unknown daily window stays blocked rather than guessing midnight. */
internal class ServerAvailability(private val clock: () -> Long = System::currentTimeMillis) {
    private val mutableDailyLimit = MutableStateFlow(0L)
    val dailyLimitUntil: StateFlow<Long> = mutableDailyLimit.asStateFlow()
    private val mutablePause = MutableStateFlow(0L)
    val pauseUntil: StateFlow<Long> = mutablePause.asStateFlow()
    val pausedUntilMs: Long get() = mutablePause.value
    private var persist: (Long) -> Unit = {}
    private var persistPause: (Long) -> Unit = {}

    val isRateLimited: Boolean get() = clock() < mutableDailyLimit.value
    val isPaused: Boolean get() = clock() < pausedUntilMs

    /** The persistent limit belongs to the app, not a session or a version. */
    @Synchronized
    fun restoreDailyLimit(until: Long, save: (Long) -> Unit) {
        persist = save
        val restored = maxOf(until, mutableDailyLimit.value)
        mutableDailyLimit.value = restored
        if (restored > until) persist(restored)
    }

    @Synchronized
    fun restorePause(until: Long, save: (Long) -> Unit) {
        persistPause = save
        val restored = maxOf(until, pausedUntilMs)
        mutablePause.value = restored
        if (restored > until) persistPause(restored)
    }

    fun requireAvailable() {
        if (isRateLimited) throw SlesdraftsApp.RateLimitedException()
        if (isPaused) throw SlesdraftsApp.PausedException()
    }

    /** Throw nonrecoverable IO errors before OkHttp can automatically follow up a 503. */
    @Synchronized
    fun observe(code: Int, retryAfter: String? = null, serverDate: String? = null) {
        when (code) {
            429 -> {
                val now = clock()
                val until = limitUntil(now, retryAfter, serverDate)
                val previous = mutableDailyLimit.value
                val next = maxOf(previous, until)
                if (next != previous) {
                    mutableDailyLimit.value = next
                    persist(next)
                }
                throw SlesdraftsApp.RateLimitedException()
            }
            503 -> {
                val next = maxOf(pausedUntilMs, clock() + SlesdraftsApp.PAUSE_MS)
                if (next != pausedUntilMs) {
                    mutablePause.value = next
                    persistPause(next)
                }
                throw SlesdraftsApp.PausedException()
            }
        }
    }

    private fun limitUntil(now: Long, retryAfter: String?, serverDate: String?): Long {
        val header = retryAfter?.trim()?.takeIf { it.isNotEmpty() } ?: return Long.MAX_VALUE
        val seconds = header.toLongOrNull()
        if (seconds != null) {
            if (seconds <= 0) return Long.MAX_VALUE
            return try { Math.addExact(now, Math.multiplyExact(seconds, 1000L)) }
            catch (_: ArithmeticException) { Long.MAX_VALUE }
        }
        val reset = httpDate(header) ?: return Long.MAX_VALUE
        return try {
            val elapsed = Math.subtractExact(reset, httpDate(serverDate) ?: now)
            if (elapsed <= 0L) Long.MAX_VALUE else Math.addExact(now, elapsed)
        } catch (_: ArithmeticException) { Long.MAX_VALUE }
    }

    private fun httpDate(value: String?): Long? = value?.let {
        runCatching { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
    }
}
