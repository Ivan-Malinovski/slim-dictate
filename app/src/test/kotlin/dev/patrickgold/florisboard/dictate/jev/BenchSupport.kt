package dev.patrickgold.florisboard.dictate.jev

import dev.patrickgold.florisboard.dictate.data.prompts.DictatePromptDefaults
import dev.patrickgold.florisboard.dictate.provider.ChatRequest
import dev.patrickgold.florisboard.dictate.provider.OpenAiCompatibleClient
import dev.patrickgold.florisboard.dictate.provider.ProviderRegistry
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.DoubleAdder

/**
 * The real cleanup (Jev, then the language model where Jev asks for it) for the tests that call OpenRouter. They
 * run only when JEV_KEY is set in the environment, and only on MADE-UP text.
 */
internal object Bench {
    val key = System.getenv("JEV_KEY")?.trim().orEmpty()
    val jevCost = DoubleAdder()

    /** A client that remembers every probability it was given, by question name. */
    class Recording(private val inner: JevDecider = JevClient(key)) : JevDecider {
        /** The first answer per question: the one about the text as spoken. */
        val first = ConcurrentHashMap<String, Double>()

        override suspend fun decide(state: Map<String, Any>, questions: Map<String, JevQuestion>, timeoutMs: Long): JevAnswers {
            val answers = inner.decide(state, questions, timeoutMs)
            answers.cost?.let { jevCost.add(it) }
            answers.probs.forEach { first.putIfAbsent(it.key, it.value) }
            return answers
        }
    }

    class Run(
        val text: String,
        val ms: Long,
        val llm: Boolean,
        val failed: Boolean,
        /** The model's answer, when the length guard threw it away. */
        val rejected: String?,
        val probs: Map<String, Double>,
    )

    suspend fun clean(
        text: String,
        vocabulary: List<String> = emptyList(),
        corrections: List<CorrectionLearning.Fix> = emptyList(),
        /** Where the requests go through, as in the app's "clean while you talk"; null sends them directly. */
        memo: RequestMemo? = null,
    ): Run {
        val t0 = System.nanoTime()
        val jev = Recording()
        val gate = JevGate(
            memo?.decider(jev) ?: jev, hybrid = true, termRepair = true, times = true, vocabulary = vocabulary, corrections = corrections,
        ).run(text)
        var out = gate.text
        var failed = "gate_error" in gate.log
        var rejected: String? = null
        if (gate.needsLlm) {
            try {
                val llm = OpenAiCompatibleClient.from(ProviderRegistry.OPENROUTER, key, timeoutSeconds = 30)
                val request = DictatePromptDefaults.buildRewordingRequest(
                    JevDefaults.PROMPT, DictatePromptDefaults.REWORDING_BE_PRECISE, out,
                )
                val send = suspend {
                    llm.complete(ChatRequest.ofUser("qwen/qwen3.7-flash", request, reasoningEffort = "none"))
                }
                val answer = DictatePromptDefaults.stripTextTags(
                    (memo?.through(request, send) ?: send()).text.trim(),
                )
                if (answer.isNotBlank()) {
                    if (FixCheck.isFix(out, answer, "restated" in gate.flags)) out = answer else rejected = answer
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
                val kind = (e as? dev.patrickgold.florisboard.dictate.provider.DictateApiException)?.kind
                println("BENCH| llm error ${e.javaClass.simpleName} $kind early=${memo != null}")
            }
        }
        return Run(out, (System.nanoTime() - t0) / 1_000_000, gate.needsLlm, failed, rejected, jev.first)
    }

    fun word(w: String) = Regex("(?iu)(?<![\\p{L}\\p{N}])(?:$w)(?![\\p{L}\\p{N}])")

    fun line(s: String) = s.replace("\n", "\\n")
}
