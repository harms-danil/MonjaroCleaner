package app.mcleaner.core.maintenance

/** `am start -W` output: how long an app took to open from scratch. */
object LaunchTime {
    private val total = Regex("""(?m)^TotalTime:\s*(\d+)""")

    /**
     * TotalTime in ms; null on an error, a timeout or no time. «Activity not started, its current task has been
     * brought to the front» is not a failure: the caller makes sure the app's process is gone before each start,
     * so the task left in Recents is started anew and timed like any cold start.
     */
    fun parse(out: String): Int? {
        if (Regex("""(?m)^Error""").containsMatchIn(out)) return null
        if (!Regex("""(?m)^Status:\s*ok""").containsMatchIn(out)) return null
        return total.find(out)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    fun median(runs: List<Int>): Int? {
        if (runs.isEmpty()) return null
        val s = runs.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2
    }

    /** After against before, in percent: negative is faster. */
    fun changePercent(beforeMs: Int, afterMs: Int): Int? =
        if (beforeMs <= 0) null else Math.round((afterMs - beforeMs) * 100.0 / beforeMs).toInt()
}
