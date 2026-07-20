package io.github.ahmetsirim.miniredis.resp

import java.io.BufferedInputStream
import java.io.InputStream

/**
 * Decodes RESP2 values from a blocking byte stream.
 *
 * Framing strategy: RESP is length-prefixed (bulk strings, arrays) or
 * CRLF-delimited (simple lines), so the decoder always knows exactly how
 * many bytes it still needs and simply blocks until they arrive. Partial
 * TCP delivery therefore needs no buffering state machine here; the
 * blocking stream IS the buffer. A non-blocking design (as in real Redis)
 * must instead keep an incremental parser per connection, which is the
 * main complexity this choice avoids.
 *
 * The stream is wrapped in a BufferedInputStream so the byte-at-a-time
 * reads below hit the kernel once per segment, not once per byte.
 */
class RespDecoder(input: InputStream) {

    private val input = BufferedInputStream(input)

    /** Returns the next value, or null on a clean EOF between frames. */
    fun decode(): RespValue? {
        val typeByte = input.read()
        if (typeByte == -1) return null
        return when (typeByte.toInt().toChar()) {
            '+' -> RespValue.SimpleString(readLine())
            '-' -> RespValue.Error(readLine())
            ':' -> RespValue.Integer(readIntegerLine())
            '$' -> readBulkString()
            '*' -> readArray()
            else -> throw RespProtocolException(
                "unknown RESP type byte: '${typeByte.toInt().toChar()}'",
            )
        }
    }

    private fun readIntegerLine(): Long =
        readLine().let {
            it.toLongOrNull() ?: throw RespProtocolException("not an integer: '$it'")
        }

    private fun readBulkString(): RespValue.BulkString {
        val length = readIntegerLine()
        if (length == -1L) return RespValue.BulkString(null)
        if (length < 0) throw RespProtocolException("negative bulk length: $length")
        val payload = readExactly(length.toInt())
        expectCrLf()
        return RespValue.BulkString(String(payload))
    }

    private fun readArray(): RespValue.Array {
        val count = readIntegerLine()
        // TODO (Assumption): RESP2's null array (*-1) is treated as a
        //  protocol error; no command in this server's subset ever sends
        //  or expects one.
        if (count < 0) throw RespProtocolException("negative array length: $count")
        return RespValue.Array(List(count.toInt()) { decodeRequired() })
    }

    private fun decodeRequired(): RespValue =
        decode() ?: throw RespProtocolException("stream ended inside an array")

    /** Reads bytes up to (not including) CRLF and consumes the CRLF. */
    private fun readLine(): String {
        val bytes = ArrayList<Byte>()
        while (true) {
            when (val byte = input.read()) {
                -1 -> throw RespProtocolException("stream ended inside a line")
                '\r'.code -> {
                    expectByte('\n')
                    return String(bytes.toByteArray())
                }
                else -> bytes.add(byte.toByte())
            }
        }
    }

    /**
     * Fills a buffer of exactly [count] bytes, looping until the stream
     * delivers them all. A single read(buffer) call may legally return
     * fewer bytes; assuming otherwise is the classic partial-read bug.
     */
    private fun readExactly(count: Int): ByteArray {
        val buffer = ByteArray(count)
        var filled = 0
        while (filled < count) {
            val read = input.read(buffer, filled, count - filled)
            if (read == -1) throw RespProtocolException("stream ended inside a bulk string")
            filled += read
        }
        return buffer
    }

    private fun expectCrLf() {
        expectByte('\r')
        expectByte('\n')
    }

    private fun expectByte(expected: Char) {
        val actual = input.read()
        if (actual != expected.code) {
            throw RespProtocolException("expected '$expected' (${expected.code}), got $actual")
        }
    }
}
