package io.github.ahmetsirim.miniredis.resp

/**
 * Raised when incoming bytes violate the RESP grammar.
 *
 * A dedicated type (not IOException or IllegalArgumentException) so the
 * connection loop can tell "this client speaks garbage, answer -ERR and
 * carry on" apart from "the socket itself failed, drop the connection".
 */
class RespProtocolException(message: String) : Exception(message)
