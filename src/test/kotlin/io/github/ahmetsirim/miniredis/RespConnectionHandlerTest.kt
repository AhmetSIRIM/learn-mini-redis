package io.github.ahmetsirim.miniredis

import io.github.ahmetsirim.miniredis.command.CommandDispatcher
import io.github.ahmetsirim.miniredis.store.KeyValueStore
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.Socket

/**
 * Wires the real TcpServer to the RESP handler and speaks raw RESP bytes
 * over a loopback socket: the smoke test that the milestone 1 handler
 * seam accepts the protocol stack. Exhaustive wire-level coverage
 * (fragmentation, pipelining, concurrent clients) is milestone 6's job.
 *
 * Same hygiene as TcpServerTest: bind port 0, read the assigned port
 * back, stop the server in teardown.
 */
class RespConnectionHandlerTest {

    private val server = TcpServer(
        handleConnection = respConnectionHandler(CommandDispatcher(store = KeyValueStore())),
    )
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
    fun `answers PING with PONG over the wire`() {
        Socket("127.0.0.1", port).use { client ->
            client.send("*1\r\n\$4\r\nPING\r\n")
            client.readReply(bytes = 7) shouldBe "+PONG\r\n"
        }
    }

    @Test
    fun `SET then GET round-trips a value over the wire`() {
        Socket("127.0.0.1", port).use { client ->
            client.send("*3\r\n\$3\r\nSET\r\n\$4\r\nname\r\n\$4\r\nmini\r\n")
            client.readReply(bytes = 5) shouldBe "+OK\r\n"
            client.send("*2\r\n\$3\r\nGET\r\n\$4\r\nname\r\n")
            client.readReply(bytes = 10) shouldBe "\$4\r\nmini\r\n"
        }
    }

    @Test
    fun `a protocol error is answered before the connection closes`() {
        Socket("127.0.0.1", port).use { client ->
            client.send("!not-resp\r\n")
            val reply = client.getInputStream().readBytes().decodeToString()
            reply.startsWith("-ERR protocol error") shouldBe true
        }
    }

    private fun Socket.send(wire: String) {
        getOutputStream().apply {
            write(wire.toByteArray())
            flush()
        }
    }

    private fun Socket.readReply(bytes: Int): String =
        getInputStream().readNBytes(bytes).decodeToString()
}
