package io.github.ahmetsirim.miniredis

import io.github.ahmetsirim.miniredis.command.CommandDispatcher
import io.github.ahmetsirim.miniredis.resp.RespDecoder
import io.github.ahmetsirim.miniredis.resp.RespProtocolException
import io.github.ahmetsirim.miniredis.resp.RespValue
import io.github.ahmetsirim.miniredis.resp.encodeToBytes
import java.net.Socket

/**
 * Builds the per-connection loop: decode one request, dispatch, encode
 * one reply, repeat until the client hangs up.
 *
 * On a RESP grammar violation the handler answers -ERR and then CLOSES
 * the connection instead of reading on: once framing is lost there is no
 * way to know where the next request starts, so continuing would parse
 * garbage forever. Redis makes the same call.
 */
fun respConnectionHandler(dispatcher: CommandDispatcher): suspend (Socket) -> Unit =
    { socket ->
        val decoder = RespDecoder(socket.getInputStream())
        val output = socket.getOutputStream()
        var connectionOpen = true
        while (connectionOpen) {
            val reply = try {
                decoder.decode()?.let { dispatcher.dispatch(it) }
            } catch (e: RespProtocolException) {
                connectionOpen = false
                RespValue.Error("ERR protocol error: ${e.message}")
            }
            if (reply == null) break
            output.write(reply.encodeToBytes())
            output.flush()
        }
    }
