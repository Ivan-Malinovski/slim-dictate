// Added for Slim Dictate.
package dev.patrickgold.florisboard.dictate.jev

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.net.ServerSocket
import java.net.InetAddress
import kotlin.test.Test

class JevCancellationTest {
    @Test
    fun `cancellation releases a stalled response body before the network timeout`() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val client = JevClient("dummy", "http://127.0.0.1:${server.localPort}")
            val request = async(Dispatchers.IO) {
                client.decide(emptyMap(), emptyMap(), 15000)
            }
            server.accept().use { socket ->
                socket.soTimeout = 5000
                val input = socket.getInputStream().bufferedReader()
                while (!input.readLine().isNullOrEmpty()) Unit
                socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n{".toByteArray())
                delay(150)
                withTimeout(2000) { request.cancelAndJoin() }
            }
        }
    }
}
