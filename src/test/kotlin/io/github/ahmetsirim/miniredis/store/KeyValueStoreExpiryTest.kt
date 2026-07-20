package io.github.ahmetsirim.miniredis.store

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/**
 * Expiry tests drive time through an injected clock instead of sleeping:
 * the store asks "what time is it" on every access, so advancing a
 * variable IS the passage of time. Tests stay instant and deterministic;
 * a Thread.sleep-based suite would be slow and flaky by construction.
 *
 * The fake clock diverges from the real one in that it never advances on
 * its own; it matches the real one in every property the store relies on
 * (monotonic non-decreasing millis).
 */
class KeyValueStoreExpiryTest {

    private var nowMillis = 0L
    private val store = KeyValueStore(clock = { nowMillis })

    @Test
    fun `expire on an existing key arms a timeout and reports true`() = runBlocking<Unit> {
        store.set("key", "value")
        store.expire("key", ttlSeconds = 10) shouldBe true
    }

    @Test
    fun `expire on a missing key reports false`() = runBlocking<Unit> {
        store.expire("ghost", ttlSeconds = 10) shouldBe false
    }

    @Test
    fun `get before the deadline returns the value`() = runBlocking<Unit> {
        store.set("key", "value")
        store.expire("key", ttlSeconds = 10)
        nowMillis = 9_999
        store.get("key") shouldBe "value"
    }

    @Test
    fun `get at the deadline evicts and returns null`() = runBlocking<Unit> {
        store.set("key", "value")
        store.expire("key", ttlSeconds = 10)
        nowMillis = 10_000
        store.get("key").shouldBeNull()
    }

    @Test
    fun `ttl of a missing key is NoKey`() = runBlocking<Unit> {
        store.ttl("ghost") shouldBe Ttl.NoKey
    }

    @Test
    fun `ttl of a key without expiry is NoExpiry`() = runBlocking<Unit> {
        store.set("key", "value")
        store.ttl("key") shouldBe Ttl.NoExpiry
    }

    @Test
    fun `ttl of a key with expiry is the remaining whole seconds rounded up`() = runBlocking<Unit> {
        store.set("key", "value")
        store.expire("key", ttlSeconds = 10)
        nowMillis = 500
        store.ttl("key") shouldBe Ttl.Remaining(seconds = 10)
    }

    @Test
    fun `ttl of an expired key is NoKey`() = runBlocking<Unit> {
        store.set("key", "value")
        store.expire("key", ttlSeconds = 1)
        nowMillis = 1_000
        store.ttl("key") shouldBe Ttl.NoKey
    }

    @Test
    fun `set clears a previously armed expiry`() = runBlocking<Unit> {
        store.set("key", "old")
        store.expire("key", ttlSeconds = 1)
        store.set("key", "new")
        nowMillis = 5_000
        store.get("key") shouldBe "new"
        store.ttl("key") shouldBe Ttl.NoExpiry
    }

    @Test
    fun `delete does not count an expired key`() = runBlocking<Unit> {
        store.set("key", "value")
        store.expire("key", ttlSeconds = 1)
        nowMillis = 1_000
        store.delete(listOf("key")) shouldBe 0
    }

    @Test
    fun `expire on an expired key reports false`() = runBlocking<Unit> {
        store.set("key", "value")
        store.expire("key", ttlSeconds = 1)
        nowMillis = 1_000
        store.expire("key", ttlSeconds = 10) shouldBe false
    }
}
