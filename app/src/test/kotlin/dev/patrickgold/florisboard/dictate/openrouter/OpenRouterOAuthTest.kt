// Added for Slim Dictate (see README.md). Made-up codes and keys; nothing leaves the machine.

package dev.patrickgold.florisboard.dictate.openrouter

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpenRouterOAuthTest {
    @Test fun challengeMatchesTheStandardsExample() = assertEquals(
        // RFC 7636, appendix B.
        "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
        Pkce("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk").challenge,
    )

    @Test fun verifiersAreLongRandomAndUrlSafe() {
        val verifier = Pkce.create().verifier
        assertTrue(verifier.matches(Regex("[A-Za-z0-9_-]{43}")), verifier)
        assertNotEquals(verifier, Pkce.create().verifier)
    }

    @Test fun theSignInAddressCarriesEverything() {
        val pkce = Pkce("made-up-verifier")
        val url = OpenRouterOAuth().authUrl(48571, pkce, "made-up-state")
        assertTrue(url.startsWith("https://openrouter.ai/auth?"), url)
        val query = url.substringAfter('?').split('&').associate {
            it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
        }
        assertEquals("http://localhost:48571/callback", query["callback_url"])
        assertEquals(pkce.challenge, query["code_challenge"])
        assertEquals("S256", query["code_challenge_method"])
        assertEquals("made-up-state", query["state"])
        assertEquals("Slim Dictate", query["key_label"])
        assertEquals("5", query["limit"])
        // The secret half stays in the app.
        assertTrue("made-up-verifier" !in url)
    }

    @Test fun aCodeWithTheRightStateIsAccepted() {
        val request = parseCallback("GET /callback?code=abc%2D1&state=s HTTP/1.1", "s")
        assertEquals("abc-1", assertIs<CallbackRequest.Approved>(request).code)
    }

    @Test fun aCodeWithAnotherStateIsNot() =
        assertEquals(CallbackRequest.Foreign, parseCallback("GET /callback?code=abc&state=x HTTP/1.1", "s"))

    @Test fun aCodeWithoutStateIsNot() =
        assertEquals(CallbackRequest.Foreign, parseCallback("GET /callback?code=abc HTTP/1.1", "s"))

    @Test fun noCodeMeansDenied() =
        assertEquals(CallbackRequest.Denied, parseCallback("GET /callback?error=access_denied HTTP/1.1", "s"))

    @Test fun otherRequestsAreIgnored() {
        assertEquals(CallbackRequest.Unrelated, parseCallback("GET /favicon.ico HTTP/1.1", "s"))
        assertEquals(CallbackRequest.Unrelated, parseCallback("POST /callback?code=abc&state=s HTTP/1.1", "s"))
        assertEquals(CallbackRequest.Unrelated, parseCallback("", "s"))
    }

    private fun get(port: Int, target: String, host: String = "127.0.0.1"): String =
        Socket(InetAddress.getByName(host), port).use { socket ->
            socket.soTimeout = 5_000
            socket.getOutputStream().apply {
                write("GET $target HTTP/1.1\r\nHost: localhost\r\n\r\n".toByteArray())
                flush()
            }
            socket.getInputStream().readBytes().toString(Charsets.UTF_8)
        }

    @Test fun theCallbackIgnoresStrangersAndReturnsTheCode() = runBlocking {
        withTimeout(20_000) {
            LoopbackCallback.open(preferred = 0).use { callback ->
                val code = async(Dispatchers.Default) { callback.await("s") }
                // A spare connection that never speaks must not hold up the real one.
                Socket(InetAddress.getByName("127.0.0.1"), callback.port).use {
                    launch(Dispatchers.IO) {
                        assertTrue(get(callback.port, "/favicon.ico").startsWith("HTTP/1.1 404"))
                        assertTrue(get(callback.port, "/callback?code=bad&state=x").startsWith("HTTP/1.1 400"))
                        val page = get(callback.port, "/callback?code=good&state=s")
                        assertTrue(page.startsWith("HTTP/1.1 200"), page)
                        assertTrue("Approved" in page, page)
                    }.join()
                    // Without waiting for the silent connection to time out.
                    assertEquals("good", withTimeout(2_000) { code.await() })
                }
            }
        }
    }

    @Test fun theCallbackAnswersOnTheIpv6AddressToo() = runBlocking {
        val hasIpv6 = runCatching { ServerSocket(0, 1, InetAddress.getByName("::1")).close() }.isSuccess
        if (hasIpv6) {
            withTimeout(20_000) {
                LoopbackCallback.open(preferred = 0).use { callback ->
                    val code = async(Dispatchers.Default) { callback.await("s") }
                    launch(Dispatchers.IO) { get(callback.port, "/callback?code=six&state=s", host = "::1") }.join()
                    assertEquals("six", code.await())
                }
            }
        }
    }

    @Test fun aRefusalEndsTheWait() = runBlocking {
        withTimeout(20_000) {
            LoopbackCallback.open(preferred = 0).use { callback ->
                val code = async(Dispatchers.Default) { callback.await("s") }
                launch(Dispatchers.IO) { get(callback.port, "/callback") }.join()
                assertNull(code.await())
            }
        }
    }

    @Test fun cancellingClosesThePort() = runBlocking {
        withTimeout(20_000) {
            val callback = LoopbackCallback.open(preferred = 0)
            val waiting = launch(Dispatchers.Default) { callback.await("s") }
            kotlinx.coroutines.delay(200)
            waiting.cancelAndJoin()
            assertFailsWith<IOException> { get(callback.port, "/callback?code=late&state=s") }
            Unit
        }
    }

    @Test fun aTakenPortIsSteppedAround() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { taken ->
            LoopbackCallback.open(preferred = taken.localPort).use { callback ->
                assertNotEquals(taken.localPort, callback.port)
            }
        }
    }

    private fun answering(status: Int, body: String, seen: (Request) -> Unit = {}) = OpenRouterOAuth(
        client = OkHttpClient.Builder().addInterceptor { chain ->
            seen(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("made up")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build(),
    )

    @Test fun theCodeIsExchangedForAKey() = runBlocking {
        var url = ""
        var sent = ""
        var auth: String? = "unset"
        val oauth = answering(200, """{"key":"sk-or-v1-made-up","user_id":null}""") { request ->
            url = request.url.toString()
            auth = request.header("Authorization")
            sent = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        }
        assertEquals("sk-or-v1-made-up", oauth.exchange("the-code", Pkce("the-verifier")))
        assertEquals("https://openrouter.ai/api/v1/auth/keys", url)
        assertNull(auth)
        assertEquals("""{"code":"the-code","code_verifier":"the-verifier","code_challenge_method":"S256"}""", sent)
    }

    @Test fun aRefusedExchangeSaysWhy() = runBlocking {
        val error = assertFailsWith<OpenRouterAuthException> { answering(403, "{}").exchange("c", Pkce("v")) }
        assertEquals(403, error.code)
    }

    @Test fun anAnswerWithoutAKeyFails() = runBlocking {
        assertFailsWith<IOException> { answering(200, "<html>").exchange("c", Pkce("v")) }
        assertFailsWith<IOException> { answering(200, """{"key":""}""").exchange("c", Pkce("v")) }
        Unit
    }
}
