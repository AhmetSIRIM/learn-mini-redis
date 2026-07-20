package io.github.ahmetsirim.miniredis.store

import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/**
 * Behavioural tests use runBlocking rather than runTest: the store's
 * safety comes from confining mutations to one dispatcher, and runTest's
 * single-threaded virtual-time scheduler would never produce real
 * parallelism, silently passing even for an unsafe store.
 *
 * The stress test is probabilistic by nature: a plain HashMap loses
 * entries under parallel writes with very high likelihood at this volume,
 * but not with certainty. It documents and guards the safety property;
 * the deterministic proof is the confinement in the implementation.
 */
class KeyValueStoreTest {

    private val store = KeyValueStore()

    @Test
    fun `set then get returns the value`() = runBlocking<Unit> {
        store.set("key", "value")
        store.get("key") shouldBe "value"
    }

    @Test
    fun `get of a missing key returns null`() = runBlocking<Unit> {
        store.get("ghost").shouldBeNull()
    }

    @Test
    fun `set overwrites an existing value`() = runBlocking<Unit> {
        store.set("key", "first")
        store.set("key", "second")
        store.get("key") shouldBe "second"
    }

    @Test
    fun `delete removes keys and counts only those that existed`() = runBlocking<Unit> {
        store.set("a", "1")
        store.set("b", "2")
        store.delete(listOf("a", "b", "ghost")) shouldBe 2
        store.get("a").shouldBeNull()
    }

    @Test
    fun `parallel writers on distinct keys lose no entries`() = runBlocking<Unit> {
        val writers = 64
        val keysPerWriter = 200
        (0 until writers).map { writer ->
            launch(Dispatchers.Default) {
                repeat(keysPerWriter) { i ->
                    store.set(key = "w$writer-k$i", value = "$i")
                }
            }
        }.forEach { it.join() }

        val missing = (0 until writers).sumOf { writer ->
            (0 until keysPerWriter).count { i -> store.get("w$writer-k$i") == null }
        }
        missing shouldBe 0
    }
}
