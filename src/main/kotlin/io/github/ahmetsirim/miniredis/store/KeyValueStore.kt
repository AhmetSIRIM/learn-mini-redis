package io.github.ahmetsirim.miniredis.store

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The key-value store, made concurrency-safe by CONFINEMENT: every
 * operation hops onto a single-threaded dispatcher view, so the plain
 * HashMap underneath is only ever touched by one thread at a time. This
 * mirrors real Redis, whose entire data plane is one event-loop thread;
 * per-operation atomicity falls out of the architecture instead of being
 * bolted on.
 *
 * Mechanisms weighed and rejected:
 * - Mutex-guarded map: equally correct and slightly cheaper per op, but
 *   the safety lives in a discipline ("remember to lock") that every new
 *   method must re-apply, and nothing ties the lock to the data.
 * - Actor + Channel: same serialization with backpressure for free, but
 *   each operation needs a message class plus a CompletableDeferred for
 *   the reply; the boilerplate grows linearly with the API and buys
 *   nothing at this scale.
 * Confinement keeps the invariant structural: the map is private and
 * every public method routes through the same dispatcher, so a future
 * operation cannot forget to participate.
 *
 * The trade-off paid: two context switches per operation (in and out of
 * the confined dispatcher), even for pure reads that a RWLock would run
 * in parallel. Redis accepts the same serial-reads cost for the same
 * simplicity reasons.
 */
class KeyValueStore {

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val confinedDispatcher = Dispatchers.Default.limitedParallelism(1)

    private val entries = HashMap<String, String>()

    suspend fun set(key: String, value: String): Unit = confined {
        entries[key] = value
    }

    suspend fun get(key: String): String? = confined {
        entries[key]
    }

    suspend fun delete(keys: List<String>): Int = confined {
        keys.count { entries.remove(it) != null }
    }

    private suspend fun <T> confined(block: () -> T): T =
        withContext(confinedDispatcher) { block() }
}
