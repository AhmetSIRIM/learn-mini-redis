package io.github.ahmetsirim.miniredis.resp

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/**
 * Encoding is asserted against the exact wire bytes from the RESP spec
 * (https://redis.io/docs/latest/develop/reference/protocol-spec/), not
 * against a round-trip through our own decoder. A round-trip would pass
 * even if encoder and decoder shared the same misunderstanding of the
 * protocol; the spec strings are the independent oracle.
 */
class RespEncoderTest {

    @Test
    fun `encodes a simple string`() {
        RespValue.SimpleString("OK").encodeToBytes() shouldBe "+OK\r\n".toByteArray()
    }

    @Test
    fun `encodes an error`() {
        RespValue.Error("ERR unknown command").encodeToBytes() shouldBe
            "-ERR unknown command\r\n".toByteArray()
    }

    @Test
    fun `encodes an integer`() {
        RespValue.Integer(42).encodeToBytes() shouldBe ":42\r\n".toByteArray()
    }

    @Test
    fun `encodes a bulk string with its byte length prefix`() {
        RespValue.BulkString("hello").encodeToBytes() shouldBe "\$5\r\nhello\r\n".toByteArray()
    }

    @Test
    fun `encodes an empty bulk string`() {
        RespValue.BulkString("").encodeToBytes() shouldBe "\$0\r\n\r\n".toByteArray()
    }

    @Test
    fun `encodes the null bulk string as the RESP2 null`() {
        RespValue.BulkString(null).encodeToBytes() shouldBe "\$-1\r\n".toByteArray()
    }

    @Test
    fun `encodes an array of bulk strings`() {
        val value = RespValue.Array(
            listOf(
                RespValue.BulkString("GET"),
                RespValue.BulkString("key"),
            ),
        )
        value.encodeToBytes() shouldBe "*2\r\n\$3\r\nGET\r\n\$3\r\nkey\r\n".toByteArray()
    }

    @Test
    fun `bulk string length counts bytes not characters`() {
        // "ü" is 1 char but 2 bytes in UTF-8; a char-counting encoder
        // would write $1 and corrupt the frame for every real client.
        RespValue.BulkString("ü").encodeToBytes() shouldBe
            byteArrayOf('$'.code.toByte(), '2'.code.toByte(), 13, 10, 0xC3.toByte(), 0xBC.toByte(), 13, 10)
    }
}
