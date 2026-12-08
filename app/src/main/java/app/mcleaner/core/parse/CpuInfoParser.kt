package app.mcleaner.core.parse

/**
 * `dumpsys cpuinfo`: each process's average CPU over the last minute or two (the system keeps this window).
 * Steadier for sorting than one `top` frame. Processes `pkg:name` count towards `pkg`; system_server is "android".
 */
object CpuInfoParser {
    private val line = Regex("""^\s*[+-]?([\d.]+)% \d+/([^:\s]+(?::[^:\s]+)?): """)

    /**
     * dumpsys counts 100% per core (on 8 cores a busy app shows up to 800%); [cores] turns that into a share of
     * the whole processor, the way the Overview shows the total.
     */
    fun perPackage(out: String, installed: Set<String>, cores: Int = 1): Map<String, Double> {
        val result = LinkedHashMap<String, Double>()
        for (raw in out.lineSequence()) {
            val m = line.find(raw) ?: continue
            val process = m.groupValues[2]
            val pkg = if (process == "system_server") "android" else process.substringBefore(':')
            if (pkg !in installed) continue
            val pct = m.groupValues[1].toDoubleOrNull() ?: continue
            result[pkg] = (result[pkg] ?: 0.0) + pct
        }
        val n = cores.coerceAtLeast(1)
        return result.mapValues { (_, pct) -> Math.round(pct / n * 10) / 10.0 }
    }

    /** `/sys/devices/system/cpu/present` («0-7», «0-3,6») → number of cores; [fallback] if unreadable. */
    fun coreCount(possible: String?, fallback: Int): Int {
        val ranges = possible?.trim()?.split(',')?.filter { it.isNotBlank() } ?: return fallback
        var n = 0
        for (r in ranges) {
            val a = r.substringBefore('-').trim().toIntOrNull() ?: return fallback
            val b = (if ('-' in r) r.substringAfter('-').trim().toIntOrNull() else a) ?: return fallback
            if (b < a) return fallback
            n += b - a + 1
        }
        return if (n > 0) n else fallback
    }
}
