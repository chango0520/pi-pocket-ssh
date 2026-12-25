package dev.pipocket.rpc

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.StandardCharsets

class JsonlFramerTest {

    @Test
    fun splitsOnlyOnLfAndPreservesUnicodeSeparators() {
        val framer = JsonlFramer()
        val raw = "{\"msg\":\"你好\\u2028世界\u2028!\u2029\"}\n{\"ok\":true}\r\n"
        val bytes = raw.toByteArray(StandardCharsets.UTF_8)

        // Feed split across multi-byte UTF-8 boundary
        val part1 = framer.feed(bytes.copyOfRange(0, 12))
        val part2 = framer.feed(bytes.copyOfRange(12, bytes.size))
        val all = part1 + part2

        assertEquals(2, all.size)
        assertEquals("{\"msg\":\"你好\\u2028世界\u2028!\u2029\"}", all[0])
        assertEquals("{\"ok\":true}", all[1])
    }

    @Test
    fun ignoresEmptyLines() {
        val framer = JsonlFramer()
        val out = framer.feed("\n\r\n{\"a\":1}\n\n".toByteArray(StandardCharsets.UTF_8))
        assertEquals(listOf("{\"a\":1}"), out)
    }
}
