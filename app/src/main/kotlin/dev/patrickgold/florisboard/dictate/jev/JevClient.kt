/*
 * Local addition (pill-only build): a Jev "decisions" client. Jev (typesafe/jev) answers typed yes/no
 * questions about a piece of state with a probability, via OpenRouter's alpha decisions endpoint.
 */

package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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

/** One yes/no question: [yes] and [no] are the criteria Jev weighs the [instructions] against. */
class JevQuestion(val instructions: String, val yes: String, val no: String)

class JevAnswers(val probs: Map<String, Double>, val cost: Double?)

/** The server answered with an error; the setup's key test tells a rejected key from an empty account by [code]. */
class JevHttpException(val code: Int) : IOException("Jev HTTP $code")

class JevClient(
    private val apiKey: String,
    private val base: String = JevConfig.API_BASE,
    private val model: String = JevConfig.MODEL,
) {
    suspend fun decide(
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
        call.execute().use { resp ->
            if (!resp.isSuccessful) throw JevHttpException(resp.code)
            val out: JsonObject = Json.parseToJsonElement(resp.body?.string() ?: throw IOException("Jev empty body")).jsonObject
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

    private companion object {
        val client: OkHttpClient by lazy { OkHttpClient.Builder().build() }
    }
}
