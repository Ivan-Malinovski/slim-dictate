package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.runBlocking
import kotlin.test.Test

/** Live check against the real Jev API with MADE-UP sentences. Runs only when JEV_KEY is set in the environment. */
class JevLiveTest {
    @Test
    fun liveGate() {
        val key = System.getenv("JEV_KEY")?.trim().orEmpty()
        if (key.isEmpty()) return
        val gate = JevGate(JevClient(key), hybrid = true, termRepair = true, times = true, vocabulary = listOf("Proxmox", "CalDAV", "Tailscale"))
        val cases = listOf(
            "Let's meet at ten past five tomorrow",
            "the train leaves at twenty to six",
            "the call is at twelve thirty",
            "vi ses klokken ti over fem",
            "I need twenty five apples and three hundred grams of sugar",
            "She is thirty two years old and it costs fifty kroner",
            "One of them said that one day we will go",
            "there were twelve people at the table",
        )
        for (c in cases) {
            val t0 = System.nanoTime()
            val o = runBlocking { gate.run(c) }
            println("LIVE| in : $c\nLIVE| out: ${o.text}\nLIVE| llm=${o.needsLlm}  ${o.log} (${(System.nanoTime() - t0) / 1_000_000} ms)")
        }
    }
}
