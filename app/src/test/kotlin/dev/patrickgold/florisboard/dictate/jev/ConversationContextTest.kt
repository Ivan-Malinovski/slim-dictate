// Added for Slim Dictate.
package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConversationContextTest {
    @Test fun keepsNamesTogetherAndBoundsHints() {
        val ctx = ConversationContext()
        val lines = listOf("Use Slim Dictate with Claude Code.", "Fluid Speech Pro", "Google Play Store",
            "Android Studio", "OpenRouter", "Kubernetes", "Home Assistant", "alice@example.org", "123456")
        val terms = ctx.hints("a", lines, "compare slim dictate and fluid speech pro")
        assertTrue("Slim Dictate" in terms && "Fluid Speech Pro" in terms)
        assertTrue(terms.size <= 6)
        assertTrue(ctx.hints("a", lines, "pick up some milk").isEmpty())
        assertTrue(ConversationContext.extract(listOf("alice@example.org", "123456", "sk-or-abcdef")).isEmpty())
        assertFalse("Google Play" in ConversationContext.extract(listOf("Google", "Play")))
    }

    @Test fun memoryExpiresAndWindowsAreIsolated() {
        var time = 0L
        val ctx = ConversationContext { time }
        fun hints(editor: String) = ctx.hints(editor, emptyList(), "fluid is good")
        ctx.remember("app/1", "I tested Fluid Speech Pro today.")
        assertTrue("Fluid Speech Pro" in hints("app/1"))
        time = 180000
        assertTrue(hints("app/1").isEmpty())
        ctx.remember("app/1", "Fluid Speech Pro")
        assertTrue(hints("app/2").isEmpty())
        assertTrue(hints("app/1").isEmpty())
        ctx.remember("app/2", "Fluid Speech Pro")
        ctx.clear()
        assertTrue(hints("app/2").isEmpty())
    }

    @Test fun contextOnlyUsesExistingBatchAndDoesNotLearnOrExpand() = runBlocking {
        var calls = 0
        val decider = JevDecider { state, qs, _ ->
            calls++
            assertTrue("topic_terms" in state)
            JevAnswers(qs.keys.associateWith { if (it.startsWith("t")) 1.0 else 0.0 }, null)
        }
        fun gate(terms: List<String>) = JevGate(decider, false, true, false, emptyList(), topic = terms)
        val out = gate(listOf("Slim Dictate")).run("please use slim dictate")
        assertEquals("please use Slim Dictate", out.text)
        assertTrue(out.fromScreen.isEmpty())
        assertEquals(1, calls)
        assertEquals("fluid is great", gate(listOf("Fluid Speech Pro")).run("fluid is great").text)
        assertEquals(2, calls)
    }

    @Test fun compareSyntheticSpeech() = runBlocking {
        val key = System.getenv("SLIM_CONTEXT_TEST_KEY") ?: return@runBlocking
        val examples = listOf(
            "I installed slim dictate yesterday." to "Slim Dictate",
            "I use fluid speech pro for dictation." to "Fluid Speech Pro",
            "I use cloud code for programming." to "Claude Code",
            "I bought a cloud storage plan." to "Claude Code",
            "I need a home assistant to help with cleaning." to "Home Assistant",
            "I use android studio for development." to "Android Studio",
            "This is a good place to play." to "Google Play Store",
            "Jeg bruger slim dictate til beskeder." to "Slim Dictate",
        )
        for ((text, term) in examples) {
            val ctx = ConversationContext()
            ctx.remember("a", "Yesterday I used $term.")
            val hints = ctx.hints("a", emptyList(), text)
            suspend fun check(topic: List<String>) = JevGate(JevClient(key), false, true, false, emptyList(), topic = topic).run(text)
            val a = check(emptyList())
            val b = check(hints)
            println("SYNTH| ${a.text} -> ${b.text} | ${b.log}")
        }
    }
}
