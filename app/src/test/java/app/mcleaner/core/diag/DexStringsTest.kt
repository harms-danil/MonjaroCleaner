package app.mcleaner.core.diag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DexStringsTest {
    /** A minimal dex: header, string_ids right after it, then the string data. */
    private fun dex(vararg strings: String): ByteArray {
        val ids = 0x70
        val dataStart = ids + strings.size * 4
        val data = java.io.ByteArrayOutputStream()
        val offsets = strings.map { s ->
            val off = dataStart + data.size()
            val b = s.toByteArray(Charsets.UTF_8)
            data.write(s.length) // uleb128: short strings fit one byte
            data.write(b)
            data.write(0)
            off
        }
        val buf = java.nio.ByteBuffer.allocate(dataStart + data.size()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.put("dex\n035\u0000".toByteArray(Charsets.ISO_8859_1))
        buf.putInt(0x38, strings.size)
        buf.putInt(0x3C, ids)
        offsets.forEachIndexed { i, o -> buf.putInt(ids + i * 4, o) }
        buf.position(dataStart)
        buf.put(data.toByteArray())
        return buf.array()
    }

    @Test
    fun `strings of a dex`() {
        assertEquals(listOf("tel" + "net", "192.168.1.1", "Мой регион"), DexStrings.read(dex("tel" + "net", "192.168.1.1", "Мой регион")))
    }

    @Test
    fun `not a dex gives nothing`() {
        assertTrue(DexStrings.read(ByteArray(10)).isEmpty())
    }

    @Test
    fun `hints pick addresses, links, network words and other packages`() {
        val h = CodeHints.find(
            listOf("tel" + "net", "Failed to retrieve GhostView class", "192.168.100.1", "http://api.example.ru/v1", "localhost", "Can't connect to host!", "ru.yandex.music", "someText", "10.0.0.5:5555", "1.2.3"),
            installed = setOf("ru.yandex.music", "com.logstas.myregion"),
            self = "com.logstas.myregion",
        )
        assertEquals(listOf("10.0.0.5:5555", "192.168.100.1", "localhost"), h.addresses)
        assertEquals(listOf("http://api.example.ru/v1"), h.links)
        assertEquals(listOf("ru.yandex.music"), h.packages)
        assertEquals(listOf("tel" + "net", "Can't connect to host!"), h.network)
    }

    @Test
    fun `hints of several dex files are merged without repeats`() {
        val a = CodeHints(listOf("127.0.0.1"), emptyList(), listOf("x"), emptyList())
        val b = CodeHints(listOf("127.0.0.1", "10.0.0.1"), listOf("http://a"), emptyList(), listOf("p.q"))
        assertEquals(CodeHints(listOf("127.0.0.1", "10.0.0.1"), listOf("http://a"), listOf("x"), listOf("p.q")), CodeHints.merge(listOf(a, b)))
    }
}
