package io.github.ahmetsirim.miniredis.resp

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * Decoding is asserted from exact spec wire bytes, mirroring
 * [RespEncoderTest]'s independent-oracle approach.
 *
 * The partial-read cases run the same bytes through [OneByteAtATimeInputStream],
 * which never returns more than one byte per read() call. Any decoder that
 * assumes a single read(buffer) fills the buffer fails those tests; over a
 * real socket the kernel makes exactly that assumption false.
 */
class RespDecoderTest {

    @Test
    fun `decodes a simple string`() {
        decoderOf("+OK\r\n").decode() shouldBe RespValue.SimpleString("OK")
    }

    @Test
    fun `decodes an error`() {
        decoderOf("-ERR boom\r\n").decode() shouldBe RespValue.Error("ERR boom")
    }

    @Test
    fun `decodes an integer`() {
        decoderOf(":1000\r\n").decode() shouldBe RespValue.Integer(1000)
    }

    @Test
    fun `decodes a negative integer`() {
        decoderOf(":-1\r\n").decode() shouldBe RespValue.Integer(-1)
    }

    @Test
    fun `decodes a bulk string`() {
        decoderOf("\$5\r\nhello\r\n").decode() shouldBe RespValue.BulkString("hello")
    }

    @Test
    fun `decodes an empty bulk string`() {
        decoderOf("\$0\r\n\r\n").decode() shouldBe RespValue.BulkString("")
    }

    @Test
    fun `decodes the null bulk string`() {
        decoderOf("\$-1\r\n").decode() shouldBe RespValue.BulkString(null)
    }

    @Test
    fun `decodes a bulk string whose payload contains CRLF`() {
        // The length prefix, not a delimiter scan, must decide where the
        // payload ends; a readLine-based decoder truncates this value.
        decoderOf("\$6\r\na\r\nb\r\n\r\n").decode() shouldBe RespValue.BulkString("a\r\nb\r\n")
    }

    @Test
    fun `decodes an array of bulk strings`() {
        decoderOf("*2\r\n\$3\r\nGET\r\n\$3\r\nkey\r\n").decode() shouldBe
            RespValue.Array(
                listOf(
                    RespValue.BulkString("GET"),
                    RespValue.BulkString("key"),
                ),
            )
    }

    @Test
    fun `decodes an empty array`() {
        decoderOf("*0\r\n").decode() shouldBe RespValue.Array(emptyList())
    }

    @Test
    fun `decodes consecutive values from one stream`() {
        val decoder = decoderOf("+first\r\n+second\r\n")
        decoder.decode() shouldBe RespValue.SimpleString("first")
        decoder.decode() shouldBe RespValue.SimpleString("second")
    }

    @Test
    fun `returns null on end of stream at a frame boundary`() {
        val decoder = decoderOf("+OK\r\n")
        decoder.decode() shouldBe RespValue.SimpleString("OK")
        decoder.decode().shouldBeNull()
    }

    @Test
    fun `decodes a value delivered one byte at a time`() {
        val bytes = "*2\r\n\$3\r\nGET\r\n\$3\r\nkey\r\n".toByteArray()
        val decoder = RespDecoder(OneByteAtATimeInputStream(bytes))
        decoder.decode() shouldBe
            RespValue.Array(
                listOf(
                    RespValue.BulkString("GET"),
                    RespValue.BulkString("key"),
                ),
            )
    }

    @Test
    fun `decodes a multi-byte-character bulk string one byte at a time`() {
        val bytes = "\$2\r\nü\r\n".toByteArray()
        RespDecoder(OneByteAtATimeInputStream(bytes)).decode() shouldBe RespValue.BulkString("ü")
    }

    @Test
    fun `rejects an unknown type byte`() {
        shouldThrow<RespProtocolException> { decoderOf("?what\r\n").decode() }
    }

    @Test
    fun `rejects a non-numeric integer payload`() {
        shouldThrow<RespProtocolException> { decoderOf(":abc\r\n").decode() }
    }

    @Test
    fun `rejects a stream truncated inside a bulk string`() {
        shouldThrow<RespProtocolException> { decoderOf("\$5\r\nhel").decode() }
    }

    @Test
    fun `rejects a bulk string missing its trailing CRLF`() {
        shouldThrow<RespProtocolException> { decoderOf("\$5\r\nhelloXX").decode() }
    }

    private fun decoderOf(wire: String) =
        RespDecoder(ByteArrayInputStream(wire.toByteArray()))

    /**
     * Saboteur stream: honours the InputStream contract while returning at
     * most one byte per read call, the worst legal fragmentation a TCP
     * socket can produce.
     */
    private class OneByteAtATimeInputStream(bytes: ByteArray) : InputStream() {
        private val delegate = ByteArrayInputStream(bytes)

        override fun read(): Int = delegate.read()

        override fun read(b: ByteArray, off: Int, len: Int): Int =
            delegate.read(b, off, minOf(len, 1))
    }
}
