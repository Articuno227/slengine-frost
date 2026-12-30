package com.slesdrafts.slengine.engine

import com.slesdrafts.slengine.model.DraftSnapshot
import com.slesdrafts.slengine.model.SlengineSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** The board and the preferences that actually change the answer, not the overlay's appearance. */
data class EvaluationKey(
    val board: String, val pool: PickPool?, val rankBlue: Int, val rankRed: Int,
    val model: String, val factors: String, val language: String
) {
    companion object {
        fun of(draft: DraftSnapshot, settings: SlengineSettings, ready: Set<String>?, favorites: Set<String>): EvaluationKey {
            val pool = if (PickPool.appliesTo(draft, draft.currentTurnTeam)) PickPool.of(settings, ready, favorites) else null
            return EvaluationKey(draft.changeSignature, pool, settings.rankBlue, settings.rankRed,
                settings.model, settings.factors, settings.language)
        }
    }
}

/** The board after one pick is also the board before the next pick. Share the entire
 * in-flight GET (including failures) with grading and forecasts, not just the cached success.
 * A superseded waiter does not abort a request another caller may still need. */
internal class DraftResponses(private val clock: () -> Long = System::nanoTime) {
    private class Flight {
        val result = CompletableDeferred<String>()
        var waiters = 0
    }
    private data class Cached(val answer: String, val stored: Long)

    private val lock = Any()
    private val responses = LinkedHashMap<String, Cached>(32, .75f, true)
    // Evict only completed answers. Evicting an active request could start a duplicate GET.
    private val flights = HashMap<String, Flight>()

    suspend fun get(url: String, load: suspend () -> String): String =
        getWithDemand(url) { load() }

    /** [load] starts exactly one request per active URL. It may finish for the cache even if
     * all callers leave, but its retry policy can check demand to avoid wasted later requests. */
    suspend fun getWithDemand(url: String, load: suspend (() -> Boolean) -> String): String {
        val context = currentCoroutineContext()
        context.ensureActive()
        val (flight, leader) = synchronized(lock) {
            responses[url]?.let {
                if (clock() - it.stored < TTL_NS) return it.answer
                responses.remove(url)
            }
            val active = flights[url]
            val shared = active ?: Flight().also { flights[url] = it }
            shared.waiters++
            shared to (active == null)
        }
        // The transport already owns an IO request. Do not tie its lifetime to the first
        // waiter: canceling a superseded forecast must never cancel a confirmed evaluation.
        // Keep the caller's dispatcher, but not its Job. The loader completes once and exits.
        if (leader) {
            CoroutineScope(context.minusKey(Job)).launch {
                val result = runCatching {
                    load { synchronized(lock) { flight.waiters > 0 } }
                }
                synchronized(lock) {
                    result.getOrNull()?.takeIf { it.length <= MAX_CHARS }?.let {
                        responses[url] = Cached(it, clock())
                        if (responses.size > MAX_CACHED) responses.remove(responses.keys.first())
                    }
                    flights.remove(url)
                }
                result.fold(flight.result::complete, flight.result::completeExceptionally)
            }
        }
        return try {
            flight.result.await()
        } finally {
            synchronized(lock) { flight.waiters-- }
        }
    }

    private companion object {
        const val MAX_CACHED = 32
        const val MAX_CHARS = 128 * 1024
        const val TTL_NS = 300_000_000_000L
    }
}

/** When it is worth asking ahead: at once for a pick that is made; for a selected brawler only when it stays, and not for
 * everyone who is tried out. */
internal class EarlyAsk {
    private var board = ""
    private var last = ""
    private val asked = HashSet<String>()
    private var tried = 0
    private val retryOnLock = HashSet<String>()

    /** One second chance when a speculative hover failed and a check mark now backs it. */
    fun missed(now: String, coming: String) {
        if (board == now && coming in asked) retryOnLock.add(coming)
    }

    fun worth(now: String, coming: String, sure: Boolean, urgent: Boolean = false): Boolean {
        if (now != board) { board = now; asked.clear(); retryOnLock.clear(); tried = 0; last = "" }
        val stays = coming == last
        last = coming
        if (coming == now) return false
        if (coming in asked) return sure && retryOnLock.remove(coming)
        if (!sure && ((!urgent && !stays) || tried >= MAX_TRIED)) return false
        if (!sure) tried++
        asked.add(coming)
        return true
    }

    companion object { const val MAX_TRIED = 4 }
}
