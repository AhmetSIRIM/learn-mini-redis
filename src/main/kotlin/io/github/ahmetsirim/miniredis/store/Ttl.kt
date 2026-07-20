package io.github.ahmetsirim.miniredis.store

/**
 * The three answers TTL can give, as types instead of Redis's -2/-1/n
 * integer sentinels. The store speaks domain language; translating to
 * wire sentinels is the command layer's job. Sentinels in the core would
 * let a -2 leak into arithmetic somewhere; a sealed type cannot be
 * misused that way.
 */
sealed interface Ttl {
    data object NoKey : Ttl
    data object NoExpiry : Ttl
    data class Remaining(val seconds: Long) : Ttl
}
