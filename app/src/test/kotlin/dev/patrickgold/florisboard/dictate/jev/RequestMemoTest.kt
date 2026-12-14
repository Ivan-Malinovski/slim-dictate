package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RequestMemoTest {
    private val memo = RequestMemo(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    private val calls = AtomicInteger()

    /** A request that answers with its number, once [gate] opens; [started] says that it is under way. */
    private suspend fun request(
        key: String = "a",
        gate: CompletableDeferred<Unit>? = null,
        started: CompletableDeferred<Unit>? = null,
    ): Int = memo.through(key) {
        val n = calls.incrementAndGet()
        started?.complete(Unit)
        gate?.await()
        n
    }

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(5_000) { block() } }

    private fun CoroutineScope.early(
        key: String = "a",
        gate: CompletableDeferred<Unit>? = null,
        started: CompletableDeferred<Unit>? = null,
    ) = async(RequestMemo.Ahead, start = CoroutineStart.UNDISPATCHED) { request(key, gate, started) }

    @Test
    fun `without an early pass every request is sent`() = test {
        assertEquals(1, request())
        assertEquals(2, request())
        assertEquals(RequestMemo.Stats(0, 0, 0), memo.clear())
    }

    @Test
    fun `an early answer is used once`() = test {
        assertEquals(1, early().await())
        assertEquals(1, request())
        assertEquals(2, request())
        val stats = memo.clear()
        assertEquals(1 to 1, stats.sent to stats.used)
    }

    @Test
    fun `the same early request goes out once`() = test {
        assertEquals(1, early().await())
        assertEquals(1, early().await())
        assertEquals(1, memo.clear().sent)
    }

    @Test
    fun `another request does not get the early answer`() = test {
        early("a").await()
        assertEquals(2, request("b"))
        val stats = memo.clear()
        assertEquals(1 to 0, stats.sent to stats.used)
    }

    @Test
    fun `a request under way is waited for`() = test {
        val gate = CompletableDeferred<Unit>()
        val first = early(gate = gate)
        val last = async(start = CoroutineStart.UNDISPATCHED) { request() }
        gate.complete(Unit)
        assertEquals(1, last.await())
        assertEquals(1, first.await())
        assertEquals(1, calls.get())
    }

    @Test
    fun `cancelling the early pass leaves its request under way`() = test {
        val gate = CompletableDeferred<Unit>()
        early(gate = gate).cancelAndJoin()
        val last = async(start = CoroutineStart.UNDISPATCHED) { request() }
        gate.complete(Unit)
        assertEquals(1, last.await())
        assertEquals(1, calls.get())
    }

    @Test
    fun `a failed early request is sent again`() = test {
        val early = async(RequestMemo.Ahead) {
            runCatching { memo.through("a") { calls.incrementAndGet(); throw IOException("no net") } }
        }
        assertTrue(early.await().isFailure)
        assertEquals(2, request())
        assertEquals(0, memo.clear().used)
    }

    @Test
    fun `a request that fails while it is waited for is sent again`() = test {
        val gate = CompletableDeferred<Unit>()
        val first = async(RequestMemo.Ahead, start = CoroutineStart.UNDISPATCHED) {
            runCatching {
                memo.through("a") {
                    if (calls.incrementAndGet() == 1) {
                        gate.await()
                        throw IOException("no net")
                    }
                    2
                }
            }
        }
        val last = async(start = CoroutineStart.UNDISPATCHED) { request() }
        gate.complete(Unit)
        assertEquals(2, last.await())
        assertTrue(first.await().isFailure)
    }

    @Test
    fun `cancelling the final waiter stops the adopted early request without retrying`() = test {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val first = early(gate = gate, started = started)
        started.await()
        val last = launch(start = CoroutineStart.UNDISPATCHED) { request() }
        last.cancelAndJoin()
        assertFailsWith<CancellationException> { first.await() }
        assertEquals(1, calls.get())
    }

    @Test
    fun `clear drops what is left`() = test {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val first = early(gate = gate, started = started)
        started.await()
        memo.clear()
        assertFailsWith<CancellationException> { first.await() }
        gate.complete(Unit)
        assertEquals(2, request())
    }

    @Test
    fun `jev questions are matched by what they ask`() = test {
        val jev = memo.decider({ _, _, _ -> calls.incrementAndGet(); JevAnswers(mapOf("q" to 0.5), null) })
        fun ask(yes: String) = mapOf("q" to JevQuestion("is it", yes, "no"))
        async(RequestMemo.Ahead) { jev.decide(mapOf("transcript" to "hi"), ask("yes"), 1000) }.await()
        // A different time limit is the same question; different words or criteria are not.
        jev.decide(mapOf("transcript" to "hi"), ask("yes"), 2000)
        assertEquals(1, calls.get())
        async(RequestMemo.Ahead) { jev.decide(mapOf("transcript" to "hi"), ask("yes"), 1000) }.await()
        jev.decide(mapOf("transcript" to "hi there"), ask("yes"), 1000)
        jev.decide(mapOf("transcript" to "hi"), ask("surely"), 1000)
        assertEquals(4, calls.get())
    }
}
