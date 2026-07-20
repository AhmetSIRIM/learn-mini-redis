package io.github.ahmetsirim.miniredis.integration

import io.github.ahmetsirim.miniredis.TcpServer
import io.github.ahmetsirim.miniredis.command.CommandDispatcher
import io.github.ahmetsirim.miniredis.respConnectionHandler
import io.github.ahmetsirim.miniredis.store.KeyValueStore
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.github.ahmetsirim.miniredis.resp.RespValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * The wire itself is under test: a full server (real store, real clock)
 * behind a real loopback socket, exercised only through RESP bytes.
 * Framing, fragmented delivery, pipelining, and concurrent connections
 * are properties that in-memory tests structurally cannot catch, so
 * nothing here bypasses the socket.
 *
 * Port hygiene as everywhere in this repo: bind 0, read the assigned
 * port back, tear the server down after each test.
 */
class ServerIntegrationTest {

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
    fun `full command surface works over the wire`() {
        RespTestClient(port).use { client ->
            client.command("PING") shouldBe RespValue.SimpleString("PONG")
            client.command("SET", "lang", "kotlin") shouldBe RespValue.SimpleString("OK")
            client.command("GET", "lang") shouldBe RespValue.BulkString("kotlin")
            client.command("EXPIRE", "lang", "100") shouldBe RespValue.Integer(1)
            client.command("TTL", "lang")
                .shouldBeInstanceOf<RespValue.Integer>().value shouldBeGreaterThan 0
            client.command("DEL", "lang") shouldBe RespValue.Integer(1)
            client.command("GET", "lang") shouldBe RespValue.BulkString(null)
        }
    }

    @Test
    fun `a request fragmented into single bytes is parsed correctly`() {
        RespTestClient(port).use { client ->
            // Each byte is its own TCP write: the harshest legal
            // fragmentation the kernel could ever inflict on the server.
            client.encode("SET", "frag", "mented").forEach { byte ->
                client.sendRaw(byteArrayOf(byte))
            }
            client.readReply() shouldBe RespValue.SimpleString("OK")
            client.command("GET", "frag") shouldBe RespValue.BulkString("mented")
        }
    }

    @Test
    fun `a frame split across two writes mid bulk string is parsed correctly`() {
        RespTestClient(port).use { client ->
            val frame = client.encode("SET", "split", "0123456789")
            val cut = frame.size - 4 // splits inside the value's payload
            client.sendRaw(frame.copyOfRange(0, cut))
            client.sendRaw(frame.copyOfRange(cut, frame.size))
            client.readReply() shouldBe RespValue.SimpleString("OK")
            client.command("GET", "split") shouldBe RespValue.BulkString("0123456789")
        }
    }

    @Test
    fun `pipelined commands in one write are answered in order`() {
        RespTestClient(port).use { client ->
            client.sendRaw(
                client.encode("SET", "p", "1") +
                    client.encode("GET", "p") +
                    client.encode("DEL", "p"),
            )
            client.readReply() shouldBe RespValue.SimpleString("OK")
            client.readReply() shouldBe RespValue.BulkString("1")
            client.readReply() shouldBe RespValue.Integer(1)
        }
    }

    @Test
    fun `a value larger than any single TCP segment round-trips intact`() {
        val bigValue = "x".repeat(1_000_000)
        RespTestClient(port).use { client ->
            client.command("SET", "big", bigValue) shouldBe RespValue.SimpleString("OK")
            client.command("GET", "big") shouldBe RespValue.BulkString(bigValue)
        }
    }

    @Test
    fun `a multi-byte UTF-8 value round-trips intact`() {
        RespTestClient(port).use { client ->
            client.command("SET", "tr", "pekiştirme ödülü") shouldBe RespValue.SimpleString("OK")
            client.command("GET", "tr") shouldBe RespValue.BulkString("pekiştirme ödülü")
        }
    }

    @Test
    fun `EXPIRE really evicts under the real clock`() {
        RespTestClient(port).use { client ->
            client.command("SET", "fleeting", "value") shouldBe RespValue.SimpleString("OK")
            client.command("EXPIRE", "fleeting", "1") shouldBe RespValue.Integer(1)
            client.command("GET", "fleeting") shouldBe RespValue.BulkString("value")
            Thread.sleep(1_100)
            client.command("GET", "fleeting") shouldBe RespValue.BulkString(null)
            client.command("TTL", "fleeting") shouldBe RespValue.Integer(-2)
        }
    }

    @Test
    fun `32 concurrent connections each see their own writes`() = runBlocking<Unit> {
        val clients = 32
        val results = (0 until clients).map { id ->
            async(Dispatchers.IO) {
                RespTestClient(port).use { client ->
                    client.command("SET", "client:$id", "value-$id")
                    client.command("GET", "client:$id")
                }
            }
        }.awaitAll()

        results.forEachIndexed { id, reply ->
            reply shouldBe RespValue.BulkString("value-$id")
        }
    }

    @Test
    fun `one client speaking garbage does not disturb another mid-session`() {
        RespTestClient(port).use { healthy ->
            healthy.command("SET", "stable", "value") shouldBe RespValue.SimpleString("OK")

            RespTestClient(port).use { garbage ->
                garbage.sendRaw("!nonsense\r\n".toByteArray())
                garbage.readReply().shouldBeInstanceOf<RespValue.Error>()
            }

            healthy.command("GET", "stable") shouldBe RespValue.BulkString("value")
        }
    }
}
