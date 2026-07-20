package io.github.ahmetsirim.miniredis.resp

/**
 * The RESP2 subset this server speaks, one variant per wire type.
 *
 * A sealed hierarchy (not raw strings or an enum + payload) so the
 * compiler forces every encoder/dispatcher `when` to handle every wire
 * type; adding a variant breaks the build at each site that must care.
 *
 * BulkString holds String?, with null standing for the RESP2 null bulk
 * string ($-1). Real bulk strings are arbitrary bytes; this model commits
 * to UTF-8 text, which is fine for a teaching store but would corrupt
 * binary payloads a real Redis accepts.
 */
sealed interface RespValue {
    data class SimpleString(val value: String) : RespValue
    data class Error(val message: String) : RespValue
    data class Integer(val value: Long) : RespValue
    data class BulkString(val value: String?) : RespValue
    data class Array(val elements: List<RespValue>) : RespValue
}
