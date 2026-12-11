package app.mcleaner.core.cpu

/** One process or thread from `/proc/<pid>/stat` (or `/proc/<pid>/task/<tid>/stat`). [ticks] = utime + stime. */
data class ProcSample(val id: Int, val comm: String, val ticks: Long, val startTime: Long, val processor: Int)

object ProcStatParser {
    /**
     * Lines of `stat` files. The name sits in parentheses and may itself hold spaces or «)», so fields are counted from
     * the last «)». A line cut short (output limit) or garbled is skipped.
     */
    fun parse(text: String): List<ProcSample> = text.lineSequence().mapNotNull(::line).toList()

    private fun line(l: String): ProcSample? {
        val open = l.indexOf('(')
        val close = l.lastIndexOf(')')
        if (open <= 0 || close < open) return null
        val id = l.substring(0, open).trim().toIntOrNull() ?: return null
        val rest = l.substring(close + 1).trim().split(' ')
        // rest[0] is field 3 (state): utime 14, stime 15, starttime 22, processor 39.
        if (rest.size <= 36) return null
        val utime = rest[11].toLongOrNull() ?: return null
        val stime = rest[12].toLongOrNull() ?: return null
        val start = rest[19].toLongOrNull() ?: return null
        val cpu = rest[36].toIntOrNull() ?: return null
        return ProcSample(id, l.substring(open + 1, close), utime + stime, start, cpu)
    }
}

/** `ps -A -o PID,NAME`: pid → full process name (`stat` cuts it to 15 characters). */
object PsNames {
    private val row = Regex("""^\s*(\d+)\s+(\S.*?)\s*$""")

    fun parse(text: String): Map<Int, String> = text.lineSequence().mapNotNull { row.find(it) }
        .mapNotNull { m -> m.groupValues[1].toIntOrNull()?.let { it to m.groupValues[2] } }.toMap()
}

/** `cpuinfo_max_freq` of each core, one line each (kHz, or «-» when unreadable) → MHz; 0 (emulators report «2») → null. */
object CpuFreq {
    fun parseMhz(text: String): List<Int?> = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
        .map { it.toLongOrNull()?.let { khz -> (khz / 1000).toInt() }?.takeIf { mhz -> mhz > 0 } }.toList()
}
