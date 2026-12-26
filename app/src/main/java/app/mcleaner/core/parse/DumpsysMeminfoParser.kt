package app.mcleaner.core.parse

import app.mcleaner.core.model.ProcessMem

/**
 * Parses the "Total PSS by process:" section of `dumpsys meminfo`.
 * Process names are reduced to packages: `pkg:sub` -> `pkg`; when [knownPackages] is given,
 * names like `com.google.android.gms.persistent` are mapped to the longest known prefix package.
 */
object DumpsysMeminfoParser {
    private const val HEADER = "Total PSS by process:"

    /**
     * dumpsys gives every service 10 s, then prints «DUMP TIMEOUT … EXPIRED» instead of the data; on the head unit
     * meminfo takes 4–11 s, so it gets 30.
     */
    const val COMMAND = "dumpsys -t 30 meminfo"

    /** A whole dump: the per-process section is there and dumpsys did not cut it off. */
    fun complete(text: String): Boolean = "DUMP TIMEOUT" !in text && text.lineSequence().any { it.trim() == HEADER }

    private val entry = Regex("""^([\d,]+)K:\s+(\S+)\s+\(pid""")

    fun parse(text: String, knownPackages: Set<String> = emptySet()): List<ProcessMem> {
        val lines = text.lines()
        val start = lines.indexOfFirst { it.trim() == HEADER }
        if (start < 0) return emptyList()
        val totals = LinkedHashMap<String, Long>()
        for (raw in lines.drop(start + 1)) {
            val line = raw.trim()
            if (line.isEmpty()) break
            val m = entry.find(line) ?: continue
            val kb = m.groupValues[1].replace(",", "").toLongOrNull() ?: continue
            val pkg = toPackage(m.groupValues[2], knownPackages)
            totals[pkg] = (totals[pkg] ?: 0L) + kb
        }
        return totals.map { (pkg, kb) -> ProcessMem(pkg, kb) }.sortedByDescending { it.pssKb }
    }

    /** `pkg:sub` → `pkg`; with [known], `com.google.android.gms.persistent` → the longest known package it starts with. */
    internal fun toPackage(processName: String, known: Set<String>): String {
        val base = processName.substringBefore(':')
        if (known.isEmpty() || base in known) return base
        var candidate = base
        while ('.' in candidate) {
            candidate = candidate.substringBeforeLast('.')
            if (candidate in known) return candidate
        }
        return base
    }
}
