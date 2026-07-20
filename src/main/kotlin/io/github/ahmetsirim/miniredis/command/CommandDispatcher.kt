package io.github.ahmetsirim.miniredis.command

import io.github.ahmetsirim.miniredis.resp.RespValue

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
 * The backing store is a plain MutableMap ON PURPOSE at this milestone:
 * it is not safe under concurrent clients yet. Choosing the safety
 * mechanism (Mutex vs actor vs dispatcher confinement) is the next
 * milestone's entire lesson.
 */
class CommandDispatcher(
    private val store: MutableMap<String, String>,
) {
    fun dispatch(request: RespValue): RespValue {
        val parts = request.asCommandParts()
            ?: return RespValue.Error("ERR request must be an array of bulk strings")
        val name = parts.first().lowercase()
        val args = parts.drop(1)
        return when (name) {
            "ping" -> ping(args)
            "set" -> set(args)
            "get" -> get(args)
            "del" -> del(args)
            else -> RespValue.Error("ERR unknown command '${parts.first()}'")
        }
    }

    private fun ping(args: List<String>): RespValue = when (args.size) {
        0 -> RespValue.SimpleString("PONG")
        1 -> RespValue.BulkString(args.single())
        else -> wrongArity("ping")
    }

    private fun set(args: List<String>): RespValue = when (args.size) {
        2 -> {
            store[args[0]] = args[1]
            RespValue.SimpleString("OK")
        }
        else -> wrongArity("set")
    }

    private fun get(args: List<String>): RespValue = when (args.size) {
        1 -> RespValue.BulkString(store[args.single()])
        else -> wrongArity("get")
    }

    private fun del(args: List<String>): RespValue = when {
        args.isEmpty() -> wrongArity("del")
        else -> RespValue.Integer(args.count { store.remove(it) != null }.toLong())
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
