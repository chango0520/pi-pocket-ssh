package dev.pipocket.rpc

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Strict JSONL byte framer for `pi --mode rpc`.
 *
 * Splits records ONLY on ASCII LF (0x0A), stripping an optional preceding CR (0x0D).
 * Unlike generic line readers, Unicode line/paragraph separators (U+2028, U+2029) are
 * preserved intact because they are legal inside JSON strings.
 */
class JsonlFramer(
    private val maxRecordBytes: Int = 16 * 1024 * 1024,
) {
    private val buffer = ByteArrayOutputStream()
    private var droppingOversized = false

    fun feed(chunk: ByteArray, length: Int = chunk.size): List<String> {
        val records = ArrayList<String>()
        var i = 0
        while (i < length) {
            val b = chunk[i]
            if (b == LF) {
                if (droppingOversized) {
                    droppingOversized = false
                    buffer.reset()
                } else {
                    val bytes = buffer.toByteArray()
                    buffer.reset()
                    val end = if (bytes.isNotEmpty() && bytes[bytes.lastIndex] == CR) {
                        bytes.size - 1
                    } else {
                        bytes.size
                    }
                    if (end > 0) {
                        records.add(String(bytes, 0, end, StandardCharsets.UTF_8))
                    }
                }
            } else if (!droppingOversized) {
                if (buffer.size() >= maxRecordBytes) {
                    droppingOversized = true
                    buffer.reset()
                } else {
                    buffer.write(b.toInt() and 0xFF)
                }
            }
            i++
        }
        return records
    }

    fun reset() {
        buffer.reset()
        droppingOversized = false
    }

    companion object {
        private const val LF: Byte = 0x0A
        private const val CR: Byte = 0x0D
    }
}
