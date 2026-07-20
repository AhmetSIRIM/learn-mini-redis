package io.github.ahmetsirim.miniredis.resp

/**
 * Encodes a value to its RESP2 wire bytes.
 *
 * Returns bytes, not String: the bulk string length prefix counts BYTES,
 * so building the frame as text and converting at the end would misframe
 * any non-ASCII payload. Encoding is where the byte/char distinction
 * first bites in this project.
 */
fun RespValue.encodeToBytes(): ByteArray = when (this) {
    is RespValue.SimpleString -> "+$value\r\n".toByteArray()
    is RespValue.Error -> "-$message\r\n".toByteArray()
    is RespValue.Integer -> ":$value\r\n".toByteArray()
    is RespValue.BulkString -> when (val bytes = value?.toByteArray()) {
        null -> "$-1\r\n".toByteArray()
        else -> "$${bytes.size}\r\n".toByteArray() + bytes + "\r\n".toByteArray()
    }
    is RespValue.Array ->
        elements.fold("*${elements.size}\r\n".toByteArray()) { acc, element ->
            acc + element.encodeToBytes()
        }
}
