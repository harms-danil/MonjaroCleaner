package app.mcleaner.core.diag

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The string table of a classes.dex: every literal the code uses — addresses, links, log texts. */
object DexStrings {
    fun read(dex: ByteArray, limit: Int = 400_000): List<String> {
        if (dex.size < 0x70 || dex[0] != 'd'.code.toByte() || dex[1] != 'e'.code.toByte() || dex[2] != 'x'.code.toByte()) return emptyList()
        val b = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        val count = b.getInt(0x38)
        val idsOff = b.getInt(0x3C)
        if (count <= 0 || idsOff < 0 || idsOff.toLong() + count * 4L > dex.size) return emptyList()
        val out = ArrayList<String>(minOf(count, limit))
        for (i in 0 until minOf(count, limit)) {
            var p = b.getInt(idsOff + i * 4)
            if (p < 0 || p >= dex.size) continue
            // uleb128 length in UTF-16 units — skip it, the data ends with a zero byte.
            while (p < dex.size && dex[p].toInt() and 0x80 != 0) p++
            p++
            if (p >= dex.size) continue
            var end = p
            while (end < dex.size && dex[end] != 0.toByte()) end++
            out += String(dex, p, end - p, Charsets.UTF_8)
        }
        return out
    }
}

/** What the code of an app points at: addresses, links, network-related texts, other installed apps. */
data class CodeHints(val addresses: List<String>, val links: List<String>, val network: List<String>, val packages: List<String>) {
    companion object {
        /** Hints of several dex files of one app, first file first. */
        fun merge(parts: List<CodeHints>) = CodeHints(
            parts.flatMap { it.addresses }.distinct().take(MAX), parts.flatMap { it.links }.distinct().take(MAX),
            parts.flatMap { it.network }.distinct().take(MAX), parts.flatMap { it.packages }.distinct().take(MAX),
        )

        private val ipv4 = Regex("""^((25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(25[0-5]|2[0-4]\d|1?\d?\d)(:\d{1,5})?$""")
        private val hostPort = Regex("""^[A-Za-z0-9.-]+\.[A-Za-z]{2,}:\d{1,5}$""")
        private val link = Regex("""^(https?|wss?|tcp|udp|ftp|rtsp|mqtt)://\S+$""", RegexOption.IGNORE_CASE)
        /** Word → weight: texts about a host or a raw connection come first, generic library texts last. */
        private val networkWords = mapOf("tel" + "net" to 4, "host" to 2, "socket" to 2, "refused" to 2, "unreachable" to 2, "connect" to 1, "timeout" to 1)
        /** Whole words only: «Ghost» is not about a host. «connect» also matches «connection», «connected». */
        private val wordRegex = networkWords.keys.associateWith { Regex("""(?<![a-z])$it""") }
        private const val MAX = 300

        fun find(strings: List<String>, installed: Set<String>, self: String): CodeHints {
            val addresses = sortedSetOf<String>()
            val links = sortedSetOf<String>()
            val network = HashMap<String, Int>()
            val packages = sortedSetOf<String>()
            for (raw in strings) {
                val s = raw.trim()
                if (s.isEmpty() || s.length > 200) continue
                when {
                    ipv4.matches(s) || hostPort.matches(s) || s == "localhost" -> addresses += s
                    link.matches(s) -> links += s
                }
                val lower = s.lowercase()
                if (s.length <= 120 && ' ' in s || lower == "tel" + "net") {
                    val weight = networkWords.entries.sumOf { (w, n) -> if (wordRegex.getValue(w).containsMatchIn(lower)) n else 0 }
                    if (weight > 0) network[s] = weight
                }
                // A package name or a component «pkg/.Service» of another installed app.
                val pkg = s.substringBefore('/')
                if (pkg != self && '.' in pkg && pkg in installed) packages += pkg
            }
            return CodeHints(addresses.take(MAX), links.take(MAX), network.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key }.take(MAX), packages.take(MAX))
        }
    }
}
