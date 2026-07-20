package io.github.ahmetsirim.miniredis

import io.github.ahmetsirim.miniredis.command.CommandDispatcher
import io.github.ahmetsirim.miniredis.store.KeyValueStore

/**
 * Runs the server on 6379 (or the port given as the first argument) and
 * blocks forever; Ctrl-C is the shutdown story. Kept free of any logic
 * worth testing: everything interesting is behind start().
 */
fun main(args: Array<String>) {
    val requestedPort = args.firstOrNull()?.toInt() ?: 6379
    val server = TcpServer(
        handleConnection = respConnectionHandler(CommandDispatcher(store = KeyValueStore())),
    )
    val port = server.start(requestedPort)
    println("mini-redis listening on port $port")
    Thread.currentThread().join()
}
