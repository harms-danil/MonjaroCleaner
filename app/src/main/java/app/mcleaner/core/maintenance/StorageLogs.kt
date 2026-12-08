package app.mcleaner.core.maintenance

/** What vold reports about a storage trim (`sm fstrim`) in the system log. */
sealed interface TrimEvent {
    data class Started(val path: String) : TrimEvent
    data class Trimmed(val path: String, val bytes: Long, val ms: Long) : TrimEvent
    data class Failed(val path: String, val reason: String) : TrimEvent
}

object VoldTrimLog {
    private val deviceTime = Regex("""^\d\d-\d\d \d\d:\d\d:\d\d\.\d{3}$""")

    /**
     * vold's lines since [dateOut] (`date +'%m-%d %H:%M:%S.000'` taken just before `sm fstrim`). Counting lines
     * does not work: ECARX floods the log and old vold lines roll out while the trim runs. Null: unusable time.
     */
    fun sinceCommand(dateOut: String): String? {
        val t = dateOut.trim()
        if (!deviceTime.matches(t)) return null
        return "logcat -d -t '$t' -s vold 2>/dev/null"
    }

    /**
     * vold's lines since boot. logd filters by pid itself; with `-s vold` alone it sends the whole log to logcat,
     * which took 25–60 s on the head unit.
     */
    const val BOOT_COMMAND = "p=\$(pidof vold) && logcat -d -b main,system --pid=\$p -s vold 2>/dev/null | tail -n 400"

    private val started = Regex("""Starting trim of (\S+)""")
    private val trimmed = Regex("""Trimmed (\d+) bytes on (\S+) in (\d+)ms""")
    private val failed = Regex("""Trim failed on ([^:\s]+): (.+)$""")

    /** The storage (or its driver) does not take TRIM at all: nothing to fix, nothing wrong. */
    fun unsupported(e: TrimEvent.Failed): Boolean =
        listOf("not supported", "not a typewriter", "inappropriate ioctl").any { e.reason.contains(it, ignoreCase = true) }

    /** Every partition that reported back refused TRIM as unsupported: there is nothing to maintain on this unit. */
    fun noneSupported(events: List<TrimEvent>): Boolean {
        val results = events.filter { it !is TrimEvent.Started }
        return results.isNotEmpty() && results.all { it is TrimEvent.Failed && unsupported(it) }
    }

    /**
     * A finished trim proved the storage takes no TRIM: every started partition reported back, all refused it.
     * Results still missing (trim running, timed out, log rolled over) prove nothing.
     */
    fun finishedUnsupported(events: List<TrimEvent>): Boolean {
        val starts = events.count { it is TrimEvent.Started }
        return starts > 0 && events.size - starts >= starts && noneSupported(events)
    }

    /** `logcat -d -s vold` output → trim events in order. */
    fun parse(out: String): List<TrimEvent> = out.lineSequence().mapNotNull { line ->
        trimmed.find(line)?.let { TrimEvent.Trimmed(it.groupValues[2], it.groupValues[1].toLong(), it.groupValues[3].toLong()) }
            ?: failed.find(line)?.let { TrimEvent.Failed(it.groupValues[1], it.groupValues[2].trim()) }
            ?: started.find(line)?.let { TrimEvent.Started(it.groupValues[1]) }
    }.toList()
}

/** Bytes an app read from and wrote to storage (storaged keeps the last days, by hour). */
data class AppIo(val packageName: String, val readBytes: Long, val writtenBytes: Long)

object Storaged {
    private val row = Regex("""^([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)((?:\s+\d+){8})\s*$""")

    /**
     * `dumpsys storaged`: per app `read write` for foreground and background, with the charger off and on
     * (8 numbers). Summed per app over all records, biggest writers first.
     */
    fun parse(out: String): List<AppIo> {
        val sums = LinkedHashMap<String, LongArray>()
        for (line in out.lineSequence()) {
            val m = row.find(line.trim()) ?: continue
            val n = m.groupValues[2].trim().split(Regex("\\s+")).map { it.toLong() }
            val acc = sums.getOrPut(m.groupValues[1]) { LongArray(2) }
            for (i in n.indices) acc[i % 2] += n[i]
        }
        return sums.map { (k, v) -> AppIo(k, v[0], v[1]) }.sortedByDescending { it.writtenBytes }
    }
}
