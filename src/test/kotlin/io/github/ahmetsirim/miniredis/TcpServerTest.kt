package io.github.ahmetsirim.miniredis

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.Socket

/**
 * Exercises [TcpServer] over real sockets on the loopback interface.
 *
 * Test hygiene contract for every server test in this repo:
 * the server binds port 0 so the OS assigns a free port, the test reads
 * that port back for its client, and teardown stops the server (closing
 * the listening socket and cancelling the server's coroutine scope).
 * Tests therefore never collide on a fixed port and never leak accept
 * loops across the test JVM.
 */
class TcpServerTest {

    private val server = TcpServer(handleConnection = ::echo)
    private var port = 0

    @BeforeEach
    fun startServer() {
        port = server.start(port = 0)
    }

    @AfterEach
    fun stopServer() {
        server.stop()
    }

    @Test
    fun `echoes each line back to the client`() {
        Socket("127.0.0.1", port).use { client ->
            client.sendLine("hello mini-redis")
            client.readLine() shouldBe "hello mini-redis"
        }
    }

    @Test
    fun `serves two clients connected at the same time`() {
        Socket("127.0.0.1", port).use { first ->
            Socket("127.0.0.1", port).use { second ->
                // The SECOND client speaks first on purpose: if the accept
                // loop were stuck serving the first connection, this reply
                // would never arrive.
                second.sendLine("from second")
                second.readLine() shouldBe "from second"

                first.sendLine("from first")
                first.readLine() shouldBe "from first"
            }
        }
    }

    private fun Socket.sendLine(line: String) {
        getOutputStream().apply {
            write((line + "\n").toByteArray())
            flush()
        }
    }

    private fun Socket.readLine(): String? =
        getInputStream().bufferedReader().readLine()
}
