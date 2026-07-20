package io.github.ahmetsirim.miniredis.command

import io.github.ahmetsirim.miniredis.resp.RespValue
import io.github.ahmetsirim.miniredis.store.KeyValueStore
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/**
 * EXPIRE/TTL at the command layer: what these tests pin down is the
 * translation from the store's sealed Ttl type to Redis's integer
 * sentinel convention (-2 missing key, -1 no expiry, n seconds left),
 * plus the input validation that only exists at this layer.
 */
class ExpiryCommandsTest {

    private var nowMillis = 0L
    private val dispatcher = CommandDispatcher(store = KeyValueStore(clock = { nowMillis }))

    @Test
    fun `EXPIRE on an existing key replies 1`() = runBlocking<Unit> {
        dispatcher.dispatch(request("SET", "key", "value"))
        dispatcher.dispatch(request("EXPIRE", "key", "10")) shouldBe RespValue.Integer(1)
    }

    @Test
    fun `EXPIRE on a missing key replies 0`() = runBlocking<Unit> {
        dispatcher.dispatch(request("EXPIRE", "ghost", "10")) shouldBe RespValue.Integer(0)
    }

    @Test
    fun `GET after the deadline replies the null bulk string`() = runBlocking<Unit> {
        dispatcher.dispatch(request("SET", "key", "value"))
        dispatcher.dispatch(request("EXPIRE", "key", "1"))
        nowMillis = 1_000
        dispatcher.dispatch(request("GET", "key")) shouldBe RespValue.BulkString(null)
    }

    @Test
    fun `TTL of a missing key replies -2`() = runBlocking<Unit> {
        dispatcher.dispatch(request("TTL", "ghost")) shouldBe RespValue.Integer(-2)
    }

    @Test
    fun `TTL of a key without expiry replies -1`() = runBlocking<Unit> {
        dispatcher.dispatch(request("SET", "key", "value"))
        dispatcher.dispatch(request("TTL", "key")) shouldBe RespValue.Integer(-1)
    }

    @Test
    fun `TTL of a key with expiry replies the remaining seconds`() = runBlocking<Unit> {
        dispatcher.dispatch(request("SET", "key", "value"))
        dispatcher.dispatch(request("EXPIRE", "key", "10"))
        dispatcher.dispatch(request("TTL", "key")) shouldBe RespValue.Integer(10)
    }

    @Test
    fun `EXPIRE with a non-integer ttl replies an error`() = runBlocking<Unit> {
        dispatcher.dispatch(request("SET", "key", "value"))
        val reply = dispatcher.dispatch(request("EXPIRE", "key", "soon"))
        reply.shouldBeInstanceOf<RespValue.Error>().message shouldBe
            "ERR value is not an integer or out of range"
    }

    @Test
    fun `EXPIRE with wrong arity replies an error`() = runBlocking<Unit> {
        val reply = dispatcher.dispatch(request("EXPIRE", "key"))
        reply.shouldBeInstanceOf<RespValue.Error>().message shouldBe
            "ERR wrong number of arguments for 'expire' command"
    }

    @Test
    fun `TTL with wrong arity replies an error`() = runBlocking<Unit> {
        val reply = dispatcher.dispatch(request("TTL"))
        reply.shouldBeInstanceOf<RespValue.Error>().message shouldBe
            "ERR wrong number of arguments for 'ttl' command"
    }

    private fun request(vararg parts: String) =
        RespValue.Array(parts.map { RespValue.BulkString(it) })
}
