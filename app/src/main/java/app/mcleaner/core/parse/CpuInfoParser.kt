package app.mcleaner.core.parse

/**
 * `dumpsys cpuinfo`: each process's average CPU over the last minute or two (the system keeps this window).
 * Steadier for sorting than one `top` frame. Processes `pkg:name` count towards `pkg`; system_server is "android".
 */
/** A process (or all processes of one app) and its share of the whole processor, in percent. */
/** [listedAs]: the app's process still carries a zygote name in cpuinfo («zygote64»); the package came from its pid. */
data class ProcessCpu(val name: String, val packageName: String?, val percent: Double, val listedAs: String? = null)

/** The `TOTAL` line of `dumpsys cpuinfo`: already a share of the whole processor. */
data class CpuTotal(val total: Double, val user: Double, val kernel: Double, val iowait: Double)

object CpuInfoParser {
    private val line = Regex("""^\s*[+-]?([\d.]+)% (\d+)/([^:\s]+(?::[^:\s]+)?): """)
    private val zygoteNames = setOf("zygote", "zygote64", "<pre-initialized>")

    /**
     * dumpsys counts 100% per core (on 8 cores a busy app shows up to 800%); [cores] turns that into a share of
     * the whole processor, the way the Overview shows the total.
     */
    fun perPackage(out: String, installed: Set<String>, cores: Int = 1, pidNames: Map<Int, String> = emptyMap()): Map<String, Double> {
        val result = LinkedHashMap<String, Double>()
        for (raw in out.lineSequence()) {
            val m = line.find(raw) ?: continue
            val process = resolved(m, pidNames) ?: m.groupValues[3]
            val pkg = if (process == "system_server") "android" else process.substringBefore(':')
            if (pkg !in installed) continue
            val pct = m.groupValues[1].toDoubleOrNull() ?: continue
            result[pkg] = (result[pkg] ?: 0.0) + pct
        }
        val n = cores.coerceAtLeast(1)
        return result.mapValues { (_, pct) -> Math.round(pct / n * 10) / 10.0 }
    }

    /**
     * Who loads the processor: apps (sub-processes summed per package, system_server as «android») and also native
     * daemons and kernel threads (`logd`, `surfaceflinger`, `kworker/…` grouped as `kworker`), which no app list shows.
     */
    fun topProcesses(out: String, installed: Set<String>, cores: Int, limit: Int, pidNames: Map<Int, String> = emptyMap()): List<ProcessCpu> {
        val sums = LinkedHashMap<Pair<String, String?>, Double>()
        val listedAs = HashMap<String, String>()
        for (raw in out.lineSequence()) {
            val m = line.find(raw) ?: continue
            val pct = m.groupValues[1].toDoubleOrNull() ?: continue
            val known = resolved(m, pidNames)
            val process = known ?: m.groupValues[3]
            val base = if (process == "system_server") "android" else process.substringBefore(':')
            val key = if (base in installed) base to base else process.substringBefore('/').substringBefore(':') to null
            // Only the app's main process decides the note: a named main process with an unnamed helper is not «listed as zygote».
            if (known != null && key.second != null && ':' !in process) listedAs[base] = m.groupValues[3]
            sums[key] = (sums[key] ?: 0.0) + pct
        }
        val n = cores.coerceAtLeast(1)
        return sums.map { (k, pct) -> ProcessCpu(k.first, k.second, Math.round(pct / n * 10) / 10.0, listedAs = k.second?.let { listedAs[it] }) }
            .filter { it.percent > 0 }
            .sortedByDescending { it.percent }
            .take(limit)
    }

    /** The real process name of a line listed under a zygote name, if the activity manager knows its pid. */
    private fun resolved(m: MatchResult, pidNames: Map<Int, String>): String? =
        if (m.groupValues[3] in zygoteNames) m.groupValues[2].toIntOrNull()?.let { pidNames[it] } else null

    /** Pids of processes listed under the zygote name: an app that never renamed its process. */
    fun unnamedPids(out: String): Set<Int> = out.lineSequence().mapNotNull { line.find(it) }
        .filter { it.groupValues[3] in zygoteNames }.mapNotNull { it.groupValues[2].toIntOrNull() }.toSet()

    /** Android 9 has no `dumpsys activity lru`; the «PID mappings» of `processes` are short and exact. */
    const val PIDS_COMMAND = "dumpsys activity processes | grep 'PID #'"
    private val pidLine = Regex("""\s(\d+):([A-Za-z0-9_.]+(?::[A-Za-z0-9_.]+)?)/\S+""")

    /** [PIDS_COMMAND]: pid → process name as the system knows it, even if `ps` still says zygote64. */
    fun pidMappings(out: String): Map<Int, String> = out.lineSequence().mapNotNull { pidLine.find(it) }
        .mapNotNull { m -> m.groupValues[1].toIntOrNull()?.let { it to m.groupValues[2] } }.toMap()

    private val totalLine = Regex("""^\s*([\d.]+)% TOTAL: (.*)$""")

    fun total(out: String): CpuTotal? {
        val m = out.lineSequence().firstNotNullOfOrNull { totalLine.find(it) } ?: return null
        fun part(name: String) = Regex("""([\d.]+)% $name""").find(m.groupValues[2])?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
        return CpuTotal(m.groupValues[1].toDoubleOrNull() ?: return null, part("user"), part("kernel"), part("iowait"))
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
