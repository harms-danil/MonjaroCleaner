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

data class ThreadLoad(val tid: Int, val name: String, val percent: Double, val core: Int)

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

    /** Threads of the chosen app, busiest first; [ThreadLoad.core] is where the thread was at the second snapshot. */
    fun threads(prev: CpuSnapshot, cur: CpuSnapshot): List<ThreadLoad> {
        val total = cur.total.total - prev.total.total
        if (total <= 0) return emptyList()
        val before = prev.threads.associateBy { it.id }
        return cur.threads.map { t -> ThreadLoad(t.id, t.comm, delta(before[t.id], t) * 100.0 / total, t.processor) }
            .filter { it.percent > 0.0 }.sortedByDescending { it.percent }
    }

    /**
     * Approximate load of one app on each core, as % of that core: a thread's time goes to the core it was on at the end
     * of the interval (Android does not count time per core; threads move between cores).
     */
    fun appCores(threads: List<ThreadLoad>, coreCount: Int): List<Double> = (0 until coreCount).map { c ->
        threads.filter { it.core == c }.sumOf { it.percent * coreCount }.coerceAtMost(100.0)
    }

    private fun delta(before: ProcSample?, now: ProcSample): Long =
        if (before == null || before.startTime != now.startTime) now.ticks else (now.ticks - before.ticks).coerceAtLeast(0)
}
