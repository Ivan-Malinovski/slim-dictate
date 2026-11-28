// Added for Slim Dictate (see README.md).
// "Sign in with OpenRouter" without anything Android: the PKCE values, the sign-in address, the local callback
// and the exchange of its code for an API key. See https://openrouter.ai/docs/guides/overview/auth/oauth

package dev.patrickgold.florisboard.dictate.openrouter

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.Closeable
import java.io.IOException
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** What proves that the app asking for the key is the one that started the sign-in (RFC 7636, S256). */
class Pkce(val verifier: String) {
    val challenge: String = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    companion object {
        fun create(random: SecureRandom = SecureRandom()): Pkce = Pkce(randomToken(random))
    }
}

private fun base64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

/** 32 random bytes as text that is safe in an address. */
fun randomToken(random: SecureRandom = SecureRandom()): String =
    base64Url(ByteArray(32).also { random.nextBytes(it) })

/** The server refused to hand out a key. */
class OpenRouterAuthException(val code: Int) : IOException("OpenRouter sign-in HTTP $code")

class OpenRouterOAuth(
    private val base: String = "https://openrouter.ai",
    private val client: OkHttpClient = OkHttpClient(),
) {
    /** The page the user approves on. The key's name and spending limit are suggestions the user can change. */
    fun authUrl(port: Int, pkce: Pkce, state: String): String {
        val query = listOf(
            "callback_url" to "http://localhost:$port$CALLBACK_PATH",
            "code_challenge" to pkce.challenge,
            "code_challenge_method" to "S256",
            "state" to state,
            "key_label" to KEY_LABEL,
            "limit" to SUGGESTED_LIMIT_USD.toString(),
        ).joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }
        return "$base/auth?$query"
    }

    /** Trades the code from the callback for an API key. */
    suspend fun exchange(code: String, pkce: Pkce): String = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("code", code)
            put("code_verifier", pkce.verifier)
            put("code_challenge_method", "S256")
        }.toString()
        val request = Request.Builder()
            .url("$base/api/v1/auth/keys")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        val call = client.newCall(request)
        call.timeout().timeout(EXCHANGE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        call.execute().use { response ->
            if (!response.isSuccessful) throw OpenRouterAuthException(response.code)
            val text = response.body.string()
            // Anything unexpected is a failed exchange; the answer itself is never put into an error message.
            runCatching { Json.parseToJsonElement(text).jsonObject["key"]?.jsonPrimitive?.contentOrNull }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: throw IOException("OpenRouter sign-in: no key in the answer")
        }
    }

    companion object {
        const val CALLBACK_PATH = "/callback"
        const val KEY_LABEL = "Slim Dictate"
        const val SUGGESTED_LIMIT_USD = 5
        private const val EXCHANGE_TIMEOUT_MS = 15_000L
    }
}

/** What one request to the local port means. */
sealed interface CallbackRequest {
    class Approved(val code: String) : CallbackRequest

    /** The sign-in page came back without a code: the user said no. */
    data object Denied : CallbackRequest

    /** A code that does not belong to this sign-in. */
    data object Foreign : CallbackRequest

    /** A browser asking for an icon, or anything else. */
    data object Unrelated : CallbackRequest
}

/** Reads the first line of an HTTP request, such as `GET /callback?code=…&state=… HTTP/1.1`. */
fun parseCallback(requestLine: String, expectedState: String): CallbackRequest {
    val parts = requestLine.split(' ')
    if (parts.size < 2 || parts[0] != "GET") return CallbackRequest.Unrelated
    val target = parts[1]
    if (target.substringBefore('?') != OpenRouterOAuth.CALLBACK_PATH) return CallbackRequest.Unrelated
    val query = target.substringAfter('?', "").split('&').filter { '=' in it }.associate { pair ->
        val value = runCatching { URLDecoder.decode(pair.substringAfter('='), "UTF-8") }.getOrDefault("")
        pair.substringBefore('=') to value
    }
    val code = query["code"]
    return when {
        code.isNullOrBlank() -> CallbackRequest.Denied
        query["state"] != expectedState -> CallbackRequest.Foreign
        else -> CallbackRequest.Approved(code)
    }
}

/**
 * The address the browser returns to. It listens on the loopback addresses only, so nothing outside the device
 * can reach it, and both of them, because a browser may try either one for "localhost".
 */
class LoopbackCallback private constructor(private val sockets: List<ServerSocket>) : Closeable {
    val port: Int get() = sockets.first().localPort

    /** Serves requests until one answers this sign-in. Returns the code, or null when the user said no. */
    suspend fun await(expectedState: String): String? = coroutineScope {
        val answer = CompletableDeferred<String?>()
        val connections = ConcurrentHashMap.newKeySet<Socket>()
        val servers = sockets.map { server ->
            launch(Dispatchers.IO) {
                while (isActive) {
                    val socket = try {
                        server.accept()
                    } catch (e: IOException) {
                        // Closing the socket is how this loop is ended.
                        if (!server.isClosed) answer.completeExceptionally(e)
                        break
                    }
                    // Browsers open spare connections and say nothing on them, so each one is served on its own.
                    connections.add(socket)
                    launch {
                        serve(socket, expectedState, answer)
                        connections.remove(socket)
                    }
                }
            }
        }
        try {
            answer.await()
        } finally {
            close()
            // A silent connection would otherwise hold up the answer until its read times out.
            connections.forEach { runCatching { it.close() } }
            servers.forEach { it.cancel() }
        }
    }

    private fun serve(socket: Socket, expectedState: String, answer: CompletableDeferred<String?>) {
        try {
            socket.use {
                it.soTimeout = READ_TIMEOUT_MS
                val reader = it.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                val requestLine = reader.readLimitedLine() ?: return
                // The headers are read too: closing with unread data can make a browser drop the answer.
                var headers = 0
                while (headers++ < MAX_HEADERS && !reader.readLimitedLine().isNullOrEmpty()) Unit
                val request = parseCallback(requestLine, expectedState)
                val (status, message) = when (request) {
                    is CallbackRequest.Approved ->
                        "200 OK" to "Approved. Go back to Slim Dictate."
                    CallbackRequest.Denied ->
                        "200 OK" to "Sign-in was cancelled. Go back to Slim Dictate."
                    CallbackRequest.Foreign ->
                        "400 Bad Request" to "This sign-in is out of date. Start it again in Slim Dictate."
                    CallbackRequest.Unrelated -> "404 Not Found" to "Not found."
                }
                runCatching { it.getOutputStream().apply { write(page(status, message)) }.flush() }
                when (request) {
                    is CallbackRequest.Approved -> answer.complete(request.code)
                    CallbackRequest.Denied -> answer.complete(null)
                    else -> Unit
                }
            }
        } catch (e: IOException) {
            // A connection that broke or stayed silent says nothing about the sign-in.
        }
    }

    override fun close() {
        sockets.forEach { runCatching { it.close() } }
    }

    companion object {
        /** The same port every time when it is free, so OpenRouter sees one app. */
        const val PREFERRED_PORT = 48571
        private const val READ_TIMEOUT_MS = 5_000
        private const val MAX_LINE = 8_192
        private const val MAX_HEADERS = 100

        private fun java.io.BufferedReader.readLimitedLine(): String? {
            val line = StringBuilder()
            while (line.length < MAX_LINE) {
                val c = read()
                if (c == -1) return if (line.isEmpty()) null else line.toString()
                if (c == '\n'.code) return line.toString().removeSuffix("\r")
                line.append(c.toChar())
            }
            throw IOException("Request line too long")
        }

        private fun page(status: String, message: String): ByteArray {
            val body = "<!doctype html><meta charset=\"utf-8\">" +
                "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
                "<title>Slim Dictate</title>" +
                "<body style=\"font:20px sans-serif;margin:48px 24px;color-scheme:light dark\"><p>$message</p>"
            val bytes = body.toByteArray(Charsets.UTF_8)
            val head = "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
            return head.toByteArray(Charsets.US_ASCII) + bytes
        }

        private fun listen(address: String, port: Int): ServerSocket {
            val socket = ServerSocket()
            try {
                // Allows a new sign-in right after an old one on the same port.
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(InetAddress.getByName(address), port))
            } catch (e: IOException) {
                socket.close()
                throw e
            }
            return socket
        }

        /** Opens the callback on [preferred], or on another free port when that one is taken. */
        fun open(preferred: Int = PREFERRED_PORT): LoopbackCallback {
            for (wanted in listOf(preferred, 0, 0, 0)) {
                val first = try {
                    listen("127.0.0.1", wanted)
                } catch (e: BindException) {
                    continue
                }
                val second = try {
                    listen("::1", first.localPort)
                } catch (e: BindException) {
                    // Someone else has this port on the other address, and a browser could end up there.
                    if (hasIpv6Loopback()) {
                        first.close()
                        continue
                    }
                    null
                } catch (e: IOException) {
                    null
                }
                return LoopbackCallback(listOfNotNull(first, second))
            }
            throw IOException("No free port for the sign-in")
        }

        private fun hasIpv6Loopback(): Boolean = try {
            listen("::1", 0).close()
            true
        } catch (e: IOException) {
            false
        }
    }
}
