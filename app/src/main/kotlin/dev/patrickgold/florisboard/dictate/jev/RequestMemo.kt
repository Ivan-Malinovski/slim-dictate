// Added for Slim Dictate (see README.md).

package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Requests sent early, while the user still talks ("clean while you talk"), and picked up by the same requests
 * when the dictation ends. A request made with [Ahead] in the coroutine context is kept; the same request made
 * without it takes the kept answer, or waits for the one under way, instead of sending a second one. A request
 * that was not made early, or that failed, is sent as usual, so the result is what it would have been anyway.
 *
 * An early request runs in [scope]: cancelling the pass that asked for it leaves it under way.
 */
class RequestMemo(private val scope: CoroutineScope) {
    /** Marks a pass over a dictation that is still being spoken: it writes nothing and changes no state. */
    object Ahead : AbstractCoroutineContextElement(Key) {
        object Key : CoroutineContext.Key<Ahead>
    }

    /** [sent] requests went out early, [used] of them were picked up, after [waitedMs] of waiting in all. */
    data class Stats(val sent: Int, val used: Int, val waitedMs: Long)

    private val kept = ConcurrentHashMap<Any, Deferred<Any?>>()
    private val sent = AtomicInteger()
    private val used = AtomicInteger()
    private val waitedNs = AtomicLong()

    /** [call], or its early answer. [key] must hold everything the answer depends on. */
    @Suppress("UNCHECKED_CAST")
    suspend fun <T> through(key: Any, call: suspend () -> T): T {
        if (isAhead()) {
            // A failed one is cancelled as far as the Deferred is concerned, and is asked again.
            val early = kept.compute(key) { _, old ->
                if (old != null && !old.isCancelled) {
                    old
                } else {
                    sent.incrementAndGet()
                    scope.async { call() }
                }
            }!!
            return early.await() as T
        }
        val early = kept.remove(key)
        if (early != null && !early.isCancelled) {
            val t0 = System.nanoTime()
            try {
                val answer = early.await() as T
                used.incrementAndGet()
                waitedNs.addAndGet(System.nanoTime() - t0)
                return answer
            } catch (e: Exception) {
                // Our own cancellation ends here; a failed early request is sent again below.
                // Slim Dictate: removed from kept, so clear() can no longer cancel this request.
                early.cancel()
                currentCoroutineContext().ensureActive()
            }
        }
        return call()
    }

    /** [inner], with its questions asked through this memo. */
    fun decider(inner: JevDecider, id: Any = Unit): JevDecider = JevDecider { state, questions, timeoutMs ->
        // The timeout is not part of what is asked.
        val key = listOf(id, state, questions.mapValues { (_, q) -> listOf(q.instructions, q.yes, q.no) })
        through(key) { inner.decide(state, questions, timeoutMs) }
    }

    /** Drops what is left, requests under way included, and returns what happened since the last time. */
    fun clear(): Stats {
        for (key in kept.keys.toList()) kept.remove(key)?.cancel()
        return Stats(sent.getAndSet(0), used.getAndSet(0), waitedNs.getAndSet(0) / 1_000_000)
    }

    companion object {
        /** The one the dictation chain uses. */
        val shared = RequestMemo(CoroutineScope(SupervisorJob() + Dispatchers.IO))

        /** Whether this is an early pass over a dictation that is still being spoken. */
        suspend fun isAhead(): Boolean = currentCoroutineContext()[Ahead.Key] != null
    }
}
