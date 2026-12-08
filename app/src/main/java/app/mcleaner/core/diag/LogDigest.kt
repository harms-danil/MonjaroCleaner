package app.mcleaner.core.diag

/** A process's log in short: which tags and threads write most, which messages repeat, over how long. */
data class LogDigest(
    val lines: Int,
    val seconds: Double,
    val tags: List<Pair<String, Int>>,
    val messages: List<Pair<String, Int>>,
    val threads: Map<Int, Int>,
) {
    companion object {
        private val row = Regex("""^\d\d-\d\d (\d\d):(\d\d):(\d\d)\.(\d{3})\s+\d+\s+(\d+)\s+[VDIWEF]\s+(.*?)\s*:\s(.*)$""")
        private val number = Regex("""\d+([.,]\d+)?""")

        fun of(log: String, top: Int = 20): LogDigest {
            val tags = LinkedHashMap<String, Int>()
            val messages = LinkedHashMap<String, Int>()
            val threads = LinkedHashMap<Int, Int>()
            // Several processes' logs come one after another: take the earliest and the latest time, not first and last.
            var first: Double? = null
            var last: Double? = null
            var lines = 0
            for (line in log.lineSequence()) {
                val m = row.find(line) ?: continue
                val g = m.groupValues
                lines++
                val t = g[1].toInt() * 3600 + g[2].toInt() * 60 + g[3].toInt() + g[4].toInt() / 1000.0
                if (first == null || t < first) first = t
                if (last == null || t > last) last = t
                val tag = g[6].trim()
                tags[tag] = (tags[tag] ?: 0) + 1
                val key = "$tag: " + number.replace(g[7].trim(), "#")
                messages[key] = (messages[key] ?: 0) + 1
                g[5].toIntOrNull()?.let { threads[it] = (threads[it] ?: 0) + 1 }
            }
            fun ranked(m: Map<String, Int>) = m.entries.sortedByDescending { it.value }.take(top).map { it.key to it.value }
            val span = if (first != null && last != null) last - first else 0.0
            return LogDigest(lines, Math.round(span * 1000) / 1000.0, ranked(tags), ranked(messages), threads)
        }
    }
}
