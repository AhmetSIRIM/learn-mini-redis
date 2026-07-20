package io.github.ahmetsirim.miniredis

import java.net.Socket

/**
 * Milestone 1 connection handler: echoes each line back verbatim.
 *
 * Exists to prove the accept loop and per-connection lifecycle before any
 * protocol work; later milestones swap in a RESP-speaking handler through
 * the same `suspend (Socket) -> Unit` seam.
 */
suspend fun echo(socket: Socket) {
    val reader = socket.getInputStream().bufferedReader()
    val writer = socket.getOutputStream().bufferedWriter()
    while (true) {
        val line = reader.readLine() ?: break
        writer.write(line)
        writer.write("\n")
        writer.flush()
    }
}
