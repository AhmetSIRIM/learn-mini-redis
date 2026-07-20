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
 *
 * Expiry is LAZY: a key past its deadline is evicted only when some
 * operation touches it, so an unread expired key occupies memory
 * indefinitely. Trades memory for simplicity; real Redis adds active
 * sampling on top of exactly this mechanism. The clock is injected so
 * tests advance time by mutating a variable instead of sleeping.
 */
class KeyValueStore(
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private data class Entry(val value: String, val expiresAtMillis: Long?)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val confinedDispatcher = Dispatchers.Default.limitedParallelism(1)

    private val entries = HashMap<String, Entry>()

    /** Stores [value] and clears any armed expiry, matching Redis SET. */
    suspend fun set(key: String, value: String): Unit = confined {
        entries[key] = Entry(value, expiresAtMillis = null)
    }

    suspend fun get(key: String): String? = confined {
        liveEntry(key)?.value
    }

    suspend fun delete(keys: List<String>): Int = confined {
        keys.count { liveEntry(it) != null && entries.remove(it) != null }
    }

    /** Arms a timeout on a live key; false if the key does not exist. */
    suspend fun expire(key: String, ttlSeconds: Long): Boolean = confined {
        val entry = liveEntry(key) ?: return@confined false
        entries[key] = entry.copy(expiresAtMillis = clock() + ttlSeconds * 1_000)
        true
    }

    suspend fun ttl(key: String): Ttl = confined {
        val entry = liveEntry(key) ?: return@confined Ttl.NoKey
        val expiresAt = entry.expiresAtMillis ?: return@confined Ttl.NoExpiry
        // TODO (Assumption): remaining time is rounded UP to whole
        //  seconds so a live key never reports 0; real Redis rounds to
        //  the nearest second instead.
        Ttl.Remaining(seconds = (expiresAt - clock() + 999) / 1_000)
    }

    /**
     * The single eviction point: every operation resolves keys through
     * here, so "expired" and "absent" are indistinguishable everywhere
     * above, which is precisely Redis's contract.
     */
    private fun liveEntry(key: String): Entry? {
        val entry = entries[key] ?: return null
        val expiresAt = entry.expiresAtMillis
        if (expiresAt != null && expiresAt <= clock()) {
            entries.remove(key)
            return null
        }
        return entry
    }

    private suspend fun <T> confined(block: () -> T): T =
        withContext(confinedDispatcher) { block() }
}
