package io.github.ahmetsirim.miniredis

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException

/**
 * A TCP server that runs [handleConnection] in its own coroutine per client.
 *
 * Concurrency model: blocking java.net sockets on Dispatchers.IO rather than
 * NIO or a networking library. Trades raw scalability (each blocked read
 * parks an IO thread) for stdlib-only code whose control flow reads
 * top-to-bottom; at teaching scale the IO pool (64 threads by default) is
 * plenty. A SupervisorJob keeps one client's crash from killing the rest.
 *
 * Shutdown gotcha: a thread blocked in accept() cannot be interrupted by
 * coroutine cancellation alone, so [stop] closes the listening socket first,
 * which makes accept() throw and lets the loop observe cancellation.
 */
class TcpServer(
    private val handleConnection: suspend (Socket) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null

    /** Binds [port] (0 = OS picks a free one) and returns the actual port. */
    fun start(port: Int): Int {
        val socket = ServerSocket(port)
        serverSocket = socket
        scope.launch { acceptLoop(socket) }
        return socket.localPort
    }

    fun stop() {
        serverSocket?.close()
        scope.cancel()
    }

    private fun CoroutineScope.acceptLoop(serverSocket: ServerSocket) {
        while (true) {
            val client = try {
                serverSocket.accept()
            } catch (_: SocketException) {
                break
            }
            launch { client.use { handleConnection(it) } }
        }
    }
}
