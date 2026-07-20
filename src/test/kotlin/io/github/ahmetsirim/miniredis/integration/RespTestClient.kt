package io.github.ahmetsirim.miniredis.integration

import io.github.ahmetsirim.miniredis.resp.RespDecoder
import io.github.ahmetsirim.miniredis.resp.RespValue
import io.github.ahmetsirim.miniredis.resp.encodeToBytes
import java.io.Closeable
import java.net.Socket

/**
 * A real RESP client for integration tests: every byte crosses a real
 * loopback socket, nothing is stubbed. Requests are encoded with the
 * production encoder and replies parsed with the production decoder;
 * that reuse is safe as an oracle only because the codec test suites
 * already pin both against literal spec bytes.
 *
 * sendRaw exists so tests can control EXACTLY how bytes hit the wire
 * (fragmented, pipelined, half a frame at a time), which is the whole
 * point of this milestone.
 */
class RespTestClient(port: Int) : Closeable {

    private val socket = Socket("127.0.0.1", port)
    private val output = socket.getOutputStream()
    private val decoder = RespDecoder(socket.getInputStream())

    /** Sends one command and returns its reply. */
    fun command(vararg parts: String): RespValue? {
        sendRaw(encode(*parts))
        return readReply()
    }

    fun encode(vararg parts: String): ByteArray =
        RespValue.Array(parts.map { RespValue.BulkString(it) }).encodeToBytes()

    fun sendRaw(bytes: ByteArray) {
        output.write(bytes)
        output.flush()
    }

    fun readReply(): RespValue? = decoder.decode()

    override fun close() {
        socket.close()
    }
}
