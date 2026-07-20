package io.github.ahmetsirim.miniredis.command

import io.github.ahmetsirim.miniredis.resp.RespValue
import io.github.ahmetsirim.miniredis.store.KeyValueStore
import io.github.ahmetsirim.miniredis.store.Ttl

/**
 * Maps decoded RESP requests to replies, Redis-style: a request is an
 * array of bulk strings, the first being the case-insensitive command
 * name.
 *
 * Client mistakes (unknown command, wrong arity, malformed request)
 * come back as RespValue.Error replies, never as exceptions: in Redis
 * an error is a normal answer on a healthy connection, and the client
 * decides what to do with it. Exceptions are reserved for the transport
 * actually breaking.
 *
 * dispatch() is suspend because the store now is: confinement makes
 * every store operation a hop onto its single-threaded dispatcher, and
 * that suspension point must propagate to the caller instead of being
 * hidden behind runBlocking.
 */
class CommandDispatcher(
    private val store: KeyValueStore,
) {
    suspend fun dispatch(request: RespValue): RespValue {
        val parts = request.asCommandParts()
            ?: return RespValue.Error("ERR request must be an array of bulk strings")
        val name = parts.first().lowercase()
        val args = parts.drop(1)
        return when (name) {
            "ping" -> ping(args)
            "set" -> set(args)
            "get" -> get(args)
            "del" -> del(args)
            "expire" -> expire(args)
            "ttl" -> ttl(args)
            else -> RespValue.Error("ERR unknown command '${parts.first()}'")
        }
    }

    private fun ping(args: List<String>): RespValue = when (args.size) {
        0 -> RespValue.SimpleString("PONG")
        1 -> RespValue.BulkString(args.single())
        else -> wrongArity("ping")
    }

    private suspend fun set(args: List<String>): RespValue = when (args.size) {
        2 -> {
            store.set(key = args[0], value = args[1])
            RespValue.SimpleString("OK")
        }
        else -> wrongArity("set")
    }

    private suspend fun get(args: List<String>): RespValue = when (args.size) {
        1 -> RespValue.BulkString(store.get(args.single()))
        else -> wrongArity("get")
    }

    private suspend fun del(args: List<String>): RespValue = when {
        args.isEmpty() -> wrongArity("del")
        else -> RespValue.Integer(store.delete(args).toLong())
    }

    private suspend fun expire(args: List<String>): RespValue = when (args.size) {
        2 -> when (val ttlSeconds = args[1].toLongOrNull()) {
            null -> RespValue.Error("ERR value is not an integer or out of range")
            else -> RespValue.Integer(if (store.expire(args[0], ttlSeconds)) 1 else 0)
        }
        else -> wrongArity("expire")
    }

    private suspend fun ttl(args: List<String>): RespValue = when (args.size) {
        1 -> RespValue.Integer(
            // Redis's sentinel convention: the store's sealed answers
            // collapse to integers only here, at the wire's edge.
            when (val ttl = store.ttl(args.single())) {
                Ttl.NoKey -> -2
                Ttl.NoExpiry -> -1
                is Ttl.Remaining -> ttl.seconds
            },
        )
        else -> wrongArity("ttl")
    }

    private fun wrongArity(name: String) =
        RespValue.Error("ERR wrong number of arguments for '$name' command")

    private fun RespValue.asCommandParts(): List<String>? {
        if (this !is RespValue.Array || elements.isEmpty()) return null
        return elements.map { element ->
            if (element is RespValue.BulkString && element.value != null) element.value else return null
        }
    }
}
