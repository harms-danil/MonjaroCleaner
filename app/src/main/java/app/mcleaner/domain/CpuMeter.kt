package app.mcleaner.domain

import app.mcleaner.core.cpu.CpuFreq
import app.mcleaner.core.cpu.CpuLoad
import app.mcleaner.core.cpu.CpuRow
import app.mcleaner.core.cpu.CpuRows
import app.mcleaner.core.cpu.CpuSnapshot
import app.mcleaner.core.cpu.ProcStatParser
import app.mcleaner.core.cpu.PsNames
import app.mcleaner.core.cpu.ThreadLoad
import app.mcleaner.core.log.L
import app.mcleaner.core.parse.CpuInfoParser
import app.mcleaner.core.parse.CpuStatParser
import app.mcleaner.privileged.Privileged
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * CPU load from the kernel's own counters: one shell call per reading, loads = difference between two readings.
 * Not thread-safe: one instance per user (the live tab, the background history).
 */
class CpuMeter(
    private val privileged: Privileged,
    private val packages: suspend () -> Set<String>,
    private val now: () -> Long,
) {
    data class Sample(
        val rows: List<CpuRow>,
        val cores: List<Double>,
        val threads: List<ThreadLoad>,
        val appCores: List<Double>,
        val durationMs: Long,
    )

    private var prev: Pair<CpuSnapshot, Long>? = null
    private var prevThreadPids: List<Int> = emptyList()
    /** Keyed by pid and start time: a reused pid is another process and must not inherit the name. */
    private val pidNameCache = mutableMapOf<Pair<Int, Long>, String>()
    private val pidMisses = mutableSetOf<Pair<Int, Long>>()
    private var packageCache: Pair<Long, Set<String>>? = null
    private var freqs: List<Int?>? = null

    /** Readings in a row that failed (command error, output over the shell limit, nothing parsed). */
    var failures = 0
        private set

    fun reset() {
        prev = null
    }

    /** Null on the first reading, after a failed one, and without Shizuku. [threadPids]: processes whose threads to read. */
    suspend fun sample(threadPids: List<Int> = emptyList()): Sample? {
        if (!privileged.isAvailable) return null.also { reset() }
        val r = privileged.exec(command(threadPids))
        // 50–100 KB of text every 4 s: parse off the main thread.
        val snap = if (r.ok) withContext(Dispatchers.Default) { parse(r.out) } else null
        if (snap == null) {
            // Logged once per streak: the live tab retries every 4 s.
            if (failures++ == 0) L.w("Diag", "cpu reading failed: code=${r.code}, ${r.out.take(200)}")
            return null.also { reset() }
        }
        failures = 0
        val t = now()
        val before = prev
        val samePids = threadPids == prevThreadPids
        prev = snap to t
        prevThreadPids = threadPids
        if (before == null) return null
        val (p, _) = before
        val pk = packageSet(t)
        val threads = if (samePids) CpuLoad.threads(p, snap) else emptyList()
        return Sample(
            rows = CpuRows.group(CpuLoad.perProcess(p, snap), snap.names, pk),
            cores = CpuLoad.perCore(p, snap),
            threads = threads,
            // Right after picking an app nothing is measured yet: empty, so the tab says «Измеряю…» instead of zeros.
            appCores = if (samePids) CpuLoad.appCores(threads, snap.cores.size) else emptyList(),
            durationMs = awakeMs(p, snap),
        )
    }

    /**
     * Time the CPU counted between the readings: jiffies of all online cores / cores / USER_HZ. Unlike the wall or
     * elapsed clock it stands still while the unit sleeps, so an interval spanning a night stays a few minutes long.
     */
    private fun awakeMs(prev: CpuSnapshot, cur: CpuSnapshot): Long {
        val cores = cur.cores.count { it.total > 0 }.coerceAtLeast(1)
        return ((cur.total.total - prev.total.total).coerceAtLeast(0) * 1000 / (USER_HZ * cores))
    }

    /** Max frequency of each core in MHz (null where the firmware hides it); read once. */
    suspend fun maxFreqsMhz(coreCount: Int): List<Int?> {
        freqs?.let { return it }
        if (coreCount <= 0 || !privileged.isAvailable) return emptyList()
        val r = privileged.exec(
            "for i in \$(seq 0 ${coreCount - 1}); do cat /sys/devices/system/cpu/cpu\$i/cpufreq/cpuinfo_max_freq 2>/dev/null || echo -; done",
        )
        return if (r.ok) CpuFreq.parseMhz(r.out).also { freqs = it } else emptyList()
    }

    private suspend fun packageSet(t: Long): Set<String> {
        packageCache?.let { (at, set) -> if (t - at < PACKAGES_TTL_MS && t >= at) return set }
        return packages().also { packageCache = t to it }
    }

    private suspend fun parse(out: String): CpuSnapshot? {
        val parts = sections(out)
        val stat = parts[""] ?: return null
        val total = CpuStatParser.parse(stat) ?: return null
        val procs = ProcStatParser.parse(parts["##proc"].orEmpty())
        if (procs.isEmpty()) return null
        val ps = PsNames.parse(parts["##ps"].orEmpty())
        val names = procs.associate { it.id to (ps[it.id] ?: it.comm) }.toMutableMap()
        resolveZygote(names, procs.associate { it.id to it.startTime })
        return CpuSnapshot(total, CpuStatParser.perCore(stat), procs, names, ProcStatParser.parse(parts["##threads"].orEmpty()))
    }

    /**
     * An app that never renamed its process shows up as «zygote64» (GMC in the car). The activity manager knows whose
     * pid it is; asked only when such a pid is new, since that dump takes the AMS lock. The zygotes themselves stay misses.
     */
    private suspend fun resolveZygote(names: MutableMap<Int, String>, starts: Map<Int, Long>) {
        val unnamed = names.filterValues { it in ZYGOTES }.keys.map { it to (starts[it] ?: 0L) }.toSet()
        pidNameCache.keys.retainAll(unnamed)
        pidMisses.retainAll(unnamed)
        if (unnamed.any { it !in pidNameCache && it !in pidMisses }) {
            val r = privileged.exec(CpuInfoParser.PIDS_COMMAND)
            val map = if (r.ok) CpuInfoParser.pidMappings(r.out) else emptyMap()
            for (k in unnamed) if (k !in pidNameCache) map[k.first]?.let { pidNameCache[k] = it } ?: pidMisses.add(k)
        }
        for (k in unnamed) pidNameCache[k]?.let { names[k.first] = it }
    }

    companion object {
        /** Package names change rarely; reading them every 5-minute background reading would cost more than the reading. */
        private const val PACKAGES_TTL_MS = 30 * 60_000L
        /** Kernel clock ticks per second for /proc counters; 100 on Android. */
        private const val USER_HZ = 100L
        private val ZYGOTES = setOf("zygote64", "zygote")
        private val MARKERS = listOf("##ps", "##proc", "##threads")

        /** Everything in one call; `; true` because `cat` fails on processes that exit while it runs. */
        fun command(threadPids: List<Int>): String = buildString {
            append("cat /proc/stat; echo '##ps'; ps -A -o PID,NAME; echo '##proc'; cat /proc/[0-9]*/stat 2>/dev/null")
            if (threadPids.isNotEmpty()) {
                append("; echo '##threads'; cat ")
                append(threadPids.joinToString(" ") { "/proc/$it/task/*/stat" })
                append(" 2>/dev/null")
            }
            append("; true")
        }

        private fun sections(out: String): Map<String, String> {
            val map = mutableMapOf<String, StringBuilder>()
            var cur = ""
            for (line in out.lineSequence()) {
                if (line.trim() in MARKERS) cur = line.trim() else map.getOrPut(cur) { StringBuilder() }.append(line).append('\n')
            }
            return map.mapValues { it.value.toString() }
        }
    }
}
