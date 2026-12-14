/*
 * Local addition (pill-only build): a Jev "decisions" client. Jev (typesafe/jev) answers typed yes/no
 * questions about a piece of state with a probability, via OpenRouter's alpha decisions endpoint.
 */

package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/** One yes/no question: [yes] and [no] are the criteria Jev weighs the [instructions] against. */
class JevQuestion(val instructions: String, val yes: String, val no: String)

class JevAnswers(val probs: Map<String, Double>, val cost: Double?)

/** The server answered with an error; the setup's key test tells a rejected key from an empty account by [code]. */
class JevHttpException(val code: Int) : IOException("Jev HTTP $code")

/** What answers the questions: [JevClient], or a stand-in in tests. */
fun interface JevDecider {
    suspend fun decide(state: Map<String, Any>, questions: Map<String, JevQuestion>, timeoutMs: Long): JevAnswers
}

class JevClient(
    private val apiKey: String,
    private val base: String = JevConfig.API_BASE,
    private val model: String = JevConfig.MODEL,
) : JevDecider {
    override suspend fun decide(
        state: Map<String, Any>,
        questions: Map<String, JevQuestion>,
        timeoutMs: Long,
    ): JevAnswers = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("model", model)
            putJsonObject("state") {
                for ((k, v) in state) {
                    if (v is List<*>) putJsonArray(k) { v.forEach { add(kotlinx.serialization.json.JsonPrimitive(it.toString())) } } else put(k, v.toString())
                }
            }
            putJsonObject("questions") {
                for ((name, q) in questions) {
                    putJsonObject(name) {
                        put("type", "noul")
                        put("instructions", q.instructions)
                        putJsonObject("criteria") {
                            put("true", q.yes)
                            put("false", q.no)
                        }
                    }
                }
            }
        }.toString()
        val request = Request.Builder()
            .url("$base/alpha/decisions")
            .header("Authorization", "Bearer $apiKey")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        val call = client.newCall(request)
        call.timeout().timeout(timeoutMs.coerceAtLeast(200L), TimeUnit.MILLISECONDS)
        run {
            val out: JsonObject = Json.parseToJsonElement(call.awaitBody()).jsonObject
            val answers = out["answers"]?.jsonObject ?: throw IOException("Jev answer missing")
            val probs = LinkedHashMap<String, Double>()
            for (name in questions.keys) {
                probs[name] = answers[name]?.jsonObject?.get("noul")?.jsonPrimitive?.doubleOrNull
                    ?: throw IOException("Jev answer missing: $name")
            }
            val cost = out["usage"]?.jsonObject?.get("cost")?.jsonPrimitive?.doubleOrNull
            JevAnswers(probs, cost)
        }
    }

    /** Like [Call.execute], but cancelling the coroutine cancels the request, so an unneeded one is not waited for. */
    private suspend fun Call.awaitBody(): String = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    // Slim Dictate: keep cancellation wired up until the body has arrived.
                    val body = runCatching {
                        response.use {
                            if (!it.isSuccessful) throw JevHttpException(it.code)
                            it.body.string()
                        }
                    }
                    cont.resumeWith(body)
                }
            },
        )
    }

    private companion object {
        val client: OkHttpClient by lazy { OkHttpClient.Builder().build() }
    }
}
