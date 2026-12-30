package com.slesdrafts.slengine.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DraftResponsesTest {
    @Test fun failureFansOutOnceThenASeparateRequestCanRetry() = runBlocking {
        val responses = DraftResponses()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        suspend fun load(): String {
            calls++
            entered.complete(Unit)
            release.await()
            error("offline")
        }
        val first = async { runCatching { responses.get("board", ::load) } }
        entered.await()
        val followers = List(5) {
            async(start = CoroutineStart.UNDISPATCHED) {
                runCatching { responses.get("board", ::load) }
            }
        }
        release.complete(Unit)
        assertEquals("offline", first.await().exceptionOrNull()?.message)
        followers.forEach { assertEquals("offline", it.await().exceptionOrNull()?.message) }
        assertEquals(1, calls)
        assertEquals("online", responses.get("board") { calls++; "online" })
        assertEquals(2, calls)
    }

    @Test fun cancellingFirstWaiterDoesNotCancelConfirmedEvaluation() = runBlocking {
        val responses = DraftResponses()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val first = async {
            responses.get("board") { calls++; entered.complete(Unit); release.await(); "correct" }
        }
        entered.await()
        val promoted = async(start = CoroutineStart.UNDISPATCHED) {
            responses.get("board") { error("a second request is not needed") }
        }
        first.cancelAndJoin()
        assertFalse(promoted.isCompleted)
        release.complete(Unit)
        assertEquals("correct", promoted.await())
        assertEquals("correct", responses.get("board") { error("already cached") })
        assertEquals(1, calls)
    }

    @Test fun activeRequestIsNeverEvictedByMoreThanThirtyTwoOtherBoards() = runBlocking {
        val responses = DraftResponses()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val first = async {
            responses.get("active") { calls++; entered.complete(Unit); release.await(); "same" }
        }
        entered.await()
        repeat(40) { n -> assertEquals("board$n", responses.get("board$n") { "board$n" }) }
        val follower = async(start = CoroutineStart.UNDISPATCHED) {
            responses.get("active") { calls++; "duplicate" }
        }
        release.complete(Unit)
        assertEquals(first.await(), follower.await())
        assertEquals(1, calls)
        // Only the 32 most recent successful responses remain.
        assertEquals("new", responses.get("board0") { "new" })
        assertEquals("board39", responses.get("board39") { error("still cached") })
    }

    @Test fun lastWaiterCancellationRemovesRetryDemand() = runBlocking {
        val responses = DraftResponses()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val observed = CompletableDeferred<Boolean>()
        val first = async {
            responses.getWithDemand("board") { demanded ->
                assertTrue(demanded())
                entered.complete(Unit)
                release.await()
                observed.complete(demanded())
                "completed"
            }
        }
        entered.await()
        first.cancelAndJoin()
        release.complete(Unit)
        assertFalse(observed.await())
        // The already running transport may still complete. A new demand reuses its answer.
        assertEquals("completed", responses.get("board") { error("reissue") })
    }

    @Test fun oversizedResponseSharedOnlyWhileInFlight() = runBlocking {
        val responses = DraftResponses()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val large = "a".repeat(128 * 1024 + 1)
        val first = async {
            responses.get("board") { entered.complete(Unit); release.await(); large }
        }
        entered.await()
        val follower = async(start = CoroutineStart.UNDISPATCHED) {
            responses.get("board") { error("duplicate") }
        }
        release.complete(Unit)
        assertEquals(large, first.await())
        assertEquals(large, follower.await())
        assertEquals("new", responses.get("board") { "new" })
    }
}
