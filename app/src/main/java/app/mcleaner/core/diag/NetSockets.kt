package app.mcleaner.core.diag

/** One line of /proc/net/{tcp,tcp6,udp,udp6}. Addresses as text, IPv4-mapped IPv6 shown as IPv4. */
data class NetSocket(
    val proto: String,
    val local: String,
    val localPort: Int,
    val remote: String,
    val remotePort: Int,
    val state: String,
    val uid: Int,
)

object NetSockets {
    /** Readable without root: the sockets of one uid (column 8), so the output stays small whatever the system holds. */
    fun command(uid: Int) = "for f in tcp tcp6 udp udp6; do echo \"## \$f\"; awk -v u=$uid 'NR==1||\$8==u' /proc/net/\$f 2>/dev/null; done"

    /** Listening TCP (0A) and bound UDP (07) sockets of the whole system: who could accept a connection. */
    const val LISTENING_COMMAND = "for f in tcp tcp6 udp udp6; do echo \"## \$f\"; awk 'NR==1||\$4==\"0A\"||\$4==\"07\"' /proc/net/\$f 2>/dev/null; done | head -c 150000"

    private val states = mapOf(
        "01" to "ESTABLISHED", "02" to "SYN_SENT", "03" to "SYN_RECV", "04" to "FIN_WAIT1", "05" to "FIN_WAIT2",
        "06" to "TIME_WAIT", "07" to "CLOSE", "08" to "CLOSE_WAIT", "09" to "LAST_ACK", "0A" to "LISTEN", "0B" to "CLOSING",
    )
    private val row = Regex("""^\s*\d+:\s+([0-9A-Fa-f]+):([0-9A-Fa-f]{4})\s+([0-9A-Fa-f]+):([0-9A-Fa-f]{4})\s+([0-9A-Fa-f]{2})\s+\S+\s+\S+\s+\S+\s+(\d+)""")

    fun parse(text: String, proto: String): List<NetSocket> = text.lineSequence().mapNotNull { line ->
        val m = row.find(line) ?: return@mapNotNull null
        val (la, lp, ra, rp, st, uid) = m.destructured
        NetSocket(
            proto, address(la) ?: return@mapNotNull null, lp.toInt(16),
            address(ra) ?: return@mapNotNull null, rp.toInt(16),
            if (proto.startsWith("udp") && st == "07") "LISTEN" else states[st.uppercase()] ?: st, uid.toIntOrNull() ?: return@mapNotNull null,
        )
    }.toList()

    /** Output of [COMMAND]: sections «## tcp», «## tcp6»… */
    fun parseAll(text: String): List<NetSocket> {
        val result = ArrayList<NetSocket>()
        var proto = "tcp"
        val section = StringBuilder()
        fun flush() {
            result += parse(section.toString(), proto)
            section.clear()
        }
        for (line in text.lineSequence()) {
            if (line.startsWith("## ")) {
                flush()
                proto = line.removePrefix("## ").trim()
            } else {
                section.append(line).append('\n')
            }
        }
        flush()
        return result
    }

    /** «remote:port STATE» → how many sockets, across samples; listening sockets left out. */
    fun remotes(sockets: List<NetSocket>): List<Pair<String, Int>> = sockets.filter { it.state != "LISTEN" && it.remotePort != 0 }
        .groupingBy { "${it.remote}:${it.remotePort} ${it.state}" }.eachCount()
        .entries.sortedByDescending { it.value }.map { it.key to it.value }

    /** /proc/net keeps each 32-bit word in host (little-endian) order. */
    private fun address(hex: String): String? = when (hex.length) {
        8 -> ipv4(hex)
        32 -> {
            val words = hex.chunked(8)
            if (words[0] == "00000000" && words[1] == "00000000" && words[2].uppercase() == "FFFF0000") {
                ipv4(words[3])
            } else {
                words.flatMap { w -> w.chunked(2).reversed() }.chunked(2).joinToString(":") { (a, b) -> (a + b).trimStart('0').ifEmpty { "0" }.lowercase() }
            }
        }
        else -> null
    }

    private fun ipv4(word: String): String? = runCatching { word.chunked(2).reversed().joinToString(".") { it.toInt(16).toString() } }.getOrNull()
}
