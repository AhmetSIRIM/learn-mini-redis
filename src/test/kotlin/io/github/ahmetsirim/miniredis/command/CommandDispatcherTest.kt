package io.github.ahmetsirim.miniredis.command

import io.github.ahmetsirim.miniredis.resp.RespValue
import io.github.ahmetsirim.miniredis.store.KeyValueStore
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/**
 * Dispatch is tested at the RespValue level, below the socket: requests
 * are RESP arrays exactly as the decoder would produce them, replies are
 * asserted as RESP values before encoding. Socket-level behaviour is
 * milestone 6's territory; here only the command semantics are on trial.
 */
class CommandDispatcherTest {

    private val dispatcher = CommandDispatcher(store = KeyValueStore())

    @Test
    fun `PING replies PONG`() = runBlocking<Unit> {
        dispatcher.dispatch(request("PING")) shouldBe RespValue.SimpleString("PONG")
    }

    @Test
    fun `PING with a message echoes it as a bulk string`() = runBlocking<Unit> {
        dispatcher.dispatch(request("PING", "hello")) shouldBe RespValue.BulkString("hello")
    }

    @Test
    fun `SET stores a value and replies OK`() = runBlocking<Unit> {
        dispatcher.dispatch(request("SET", "name", "mini-redis")) shouldBe
            RespValue.SimpleString("OK")
        dispatcher.dispatch(request("GET", "name")) shouldBe
            RespValue.BulkString("mini-redis")
    }

    @Test
    fun `SET overwrites an existing value`() = runBlocking<Unit> {
        dispatcher.dispatch(request("SET", "key", "first"))
        dispatcher.dispatch(request("SET", "key", "second"))
        dispatcher.dispatch(request("GET", "key")) shouldBe RespValue.BulkString("second")
    }

    @Test
    fun `GET of a missing key replies the null bulk string`() = runBlocking<Unit> {
        dispatcher.dispatch(request("GET", "ghost")) shouldBe RespValue.BulkString(null)
    }

    @Test
    fun `DEL removes a key and reports the count`() = runBlocking<Unit> {
        dispatcher.dispatch(request("SET", "key", "value"))
        dispatcher.dispatch(request("DEL", "key")) shouldBe RespValue.Integer(1)
        dispatcher.dispatch(request("GET", "key")) shouldBe RespValue.BulkString(null)
    }

    @Test
    fun `DEL counts only the keys that existed`() = runBlocking<Unit> {
        dispatcher.dispatch(request("SET", "a", "1"))
        dispatcher.dispatch(request("SET", "b", "2"))
        dispatcher.dispatch(request("DEL", "a", "b", "ghost")) shouldBe RespValue.Integer(2)
    }

    @Test
    fun `command names are case-insensitive`() = runBlocking<Unit> {
        dispatcher.dispatch(request("set", "key", "value")) shouldBe
            RespValue.SimpleString("OK")
        dispatcher.dispatch(request("gEt", "key")) shouldBe RespValue.BulkString("value")
    }

    @Test
    fun `unknown command replies an error naming the command`() = runBlocking<Unit> {
        val reply = dispatcher.dispatch(request("FLUSHALL"))
        reply.shouldBeInstanceOf<RespValue.Error>().message shouldStartWith "ERR unknown command"
    }

    @Test
    fun `wrong argument count replies an error naming the command`() = runBlocking<Unit> {
        val reply = dispatcher.dispatch(request("SET", "only-key"))
        reply.shouldBeInstanceOf<RespValue.Error>().message shouldBe
            "ERR wrong number of arguments for 'set' command"
    }

    @Test
    fun `a request that is not an array replies an error`() = runBlocking<Unit> {
        val reply = dispatcher.dispatch(RespValue.SimpleString("PING"))
        reply.shouldBeInstanceOf<RespValue.Error>()
    }

    @Test
    fun `an empty array request replies an error`() = runBlocking<Unit> {
        val reply = dispatcher.dispatch(RespValue.Array(emptyList()))
        reply.shouldBeInstanceOf<RespValue.Error>()
    }

    private fun request(vararg parts: String) =
        RespValue.Array(parts.map { RespValue.BulkString(it) })
}
