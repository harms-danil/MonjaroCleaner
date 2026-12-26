package app.mcleaner.core.parse

/**
 * Memory by package from the kernel's own per-process totals, `/proc/<pid>/smaps_rollup` (kernel 4.14 and later),
 * read as root in one pass: Pss + SwapPss, which is what `dumpsys meminfo` prints as a process's TOTAL when it has
 * no graphics memory (none on the head unit). On the car 2026-12-26 it took 0.74 s where `dumpsys meminfo` took
 * 5–9 s and made every app process answer; the figures agreed within 0.1 %.
 */
object SmapsRollupParser {
    /** Process names, then `/proc/<pid>/smaps_rollup:Pss:  123 kB` lines; `end` only when both ran. */
    const val COMMAND = "ps -A -o PID=,NAME= && echo '##rollup' && " +
        "{ grep -H -E '^(Pss|SwapPss):' /proc/[0-9]*/smaps_rollup 2>/dev/null; true; } && echo end"

    private val rollup = Regex("""^/proc/(\d+)/smaps_rollup:(?:Pss|SwapPss):\s+(\d+)\s+kB""")

    /**
     * kB by package; null when the output is not whole or the kernel has no smaps_rollup (then the caller asks
     * `dumpsys meminfo`). Process names become packages as in [DumpsysMeminfoParser.toPackage].
     */
    fun parse(out: String, knownPackages: Set<String> = emptySet()): Map<String, Long>? {
        val lines = out.lines().map { it.trim() }
        val split = lines.indexOf("##rollup")
        if (split < 0 || "end" !in lines.subList(split, lines.size)) return null
        val names = HashMap<Int, String>()
        for (line in lines.subList(0, split)) {
            val pid = line.substringBefore(' ').toIntOrNull() ?: continue
            val name = line.substringAfter(' ', "").trim()
            if (name.isNotEmpty()) names[pid] = name
        }
        val byPid = HashMap<Int, Long>()
        for (line in lines.subList(split + 1, lines.size)) {
            val m = rollup.find(line) ?: continue
            byPid.merge(m.groupValues[1].toInt(), m.groupValues[2].toLong(), Long::plus)
        }
        if (byPid.isEmpty()) return null
        val totals = LinkedHashMap<String, Long>()
        for ((pid, kb) in byPid) {
            val name = names[pid] ?: continue
            totals.merge(DumpsysMeminfoParser.toPackage(name, knownPackages), kb, Long::plus)
        }
        return totals
    }
}
