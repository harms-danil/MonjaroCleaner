package app.mcleaner.core.cpu

import app.mcleaner.core.model.CpuTimes

/** One reading: the whole-CPU line, each core, every process, and the threads of the app being looked at. */
data class CpuSnapshot(
    val total: CpuTimes,
    val cores: List<CpuTimes>,
    val procs: List<ProcSample>,
    /** pid → full process name (from `ps`, with `zygote64` resolved where known). */
    val names: Map<Int, String>,
    val threads: List<ProcSample> = emptyList(),
)

/** Loads between two snapshots, as a share of the whole processor (all cores), like the rest of MCleaner. */
object CpuLoad {
    /** pid → % of the whole CPU. A pid missing before, or with another start time (reused), is new: all its time counts. */
    fun perProcess(prev: CpuSnapshot, cur: CpuSnapshot): Map<Int, Double> {
        val total = cur.total.total - prev.total.total
        if (total <= 0) return emptyMap()
        val before = prev.procs.associateBy { it.id }
        return cur.procs.associate { p -> p.id to delta(before[p.id], p) * 100.0 / total }.filterValues { it > 0.0 }
    }

    /** Busy % of each core (0..100), by core number. */
    fun perCore(prev: CpuSnapshot, cur: CpuSnapshot): List<Double> = cur.cores.mapIndexed { i, c ->
        val p = prev.cores.getOrNull(i) ?: return@mapIndexed 0.0
        val total = c.total - p.total
        if (total <= 0) 0.0 else ((total - (c.idle - p.idle)) * 100.0 / total).coerceIn(0.0, 100.0)
    }

    private fun delta(before: ProcSample?, now: ProcSample): Long =
        if (before == null || before.startTime != now.startTime) now.ticks else (now.ticks - before.ticks).coerceAtLeast(0)
}
