package app.mcleaner.core.diag

enum class CrashKind { CRASH, ANR, NATIVE }

/** One dropbox record. [date]/[time] are the unit's wall clock as Android wrote them. */
data class CrashEntry(val date: String, val time: String, val tag: String, val process: String, val pkg: String?) {
    val stamp get() = "$date $time"
}

/** Crashes of one app of one kind; [entries] newest first. */
data class CrashGroup(val name: String, val kind: CrashKind, val entries: List<CrashEntry>) {
    val count get() = entries.size
    val last get() = entries.first()
}

/**
 * «Сбои» from Android's dropbox: survives reboots, keeps about 3 days. The list is read compact (headers only);
 * the text of one record only when it is opened.
 */
object CrashLog {
    val TAGS = listOf(
        "data_app_crash", "system_app_crash", "data_app_anr", "system_app_anr",
        "data_app_native_crash", "system_app_native_crash", "SYSTEM_TOMBSTONE",
    )

    /** `--print` arguments are ANDed in Android 9, so one call per tag. */
    val LIST_COMMAND = "for t in ${TAGS.joinToString(" ")}; do dumpsys dropbox --print \$t; done | " +
        "grep -E '^[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9:]{8} |^Process: |^Package: |>>> .* <<<' | tail -c 190000"

    private val header = Regex("""^(\d{4}-\d{2}-\d{2}) (\d{2}:\d{2}:\d{2}) (\S+) \(""")
    private val tombName = Regex(""">>> (\S+) <<<""")

    fun kind(tag: String): CrashKind = when {
        "anr" in tag -> CrashKind.ANR
        "native" in tag || tag == "SYSTEM_TOMBSTONE" -> CrashKind.NATIVE
        else -> CrashKind.CRASH
    }

    fun parseList(out: String): List<CrashEntry> {
        val result = mutableListOf<CrashEntry>()
        var head: MatchResult? = null
        var process: String? = null
        var pkg: String? = null
        fun flush() {
            val h = head ?: return
            val name = process ?: pkg ?: return
            // An app's native crash is also written as *_native_crash by the activity manager: keep tombstones of
            // native services (a path) only, or the same crash counts twice.
            if (h.groupValues[3] == "SYSTEM_TOMBSTONE" && !name.startsWith("/")) return
            result += CrashEntry(h.groupValues[1], h.groupValues[2], h.groupValues[3], name, pkg)
        }
        for (line in out.lineSequence()) {
            val m = header.find(line)
            when {
                m != null -> {
                    flush()
                    head = m
                    process = null
                    pkg = null
                }
                line.startsWith("Process: ") -> process = line.removePrefix("Process: ").trim()
                // A shared process lists all its packages; the first is the one it is named after.
                line.startsWith("Package: ") -> if (pkg == null) pkg = line.removePrefix("Package: ").trim().substringBefore(' ')
                else -> tombName.find(line)?.let { if (process == null) process = it.groupValues[1] }
            }
        }
        flush()
        return result
    }

    /** By app and kind; groups with the newest record first (wall clock of the unit, as Android stores them). */
    fun group(entries: List<CrashEntry>): List<CrashGroup> =
        entries.groupBy { (it.pkg ?: it.process.substringBefore(':')) to kind(it.tag) }
            .map { (k, list) -> CrashGroup(k.first, k.second, list.sortedByDescending { it.stamp }) }
            .sortedByDescending { it.last.stamp }

    fun textCommand(e: CrashEntry): String = "dumpsys dropbox --print ${e.date} ${e.time} ${e.tag} | head -c 60000"

    /** The record(s) for [e] from [textCommand] output, without dumpsys' own header; several in one second → the matching one. */
    fun pickText(out: String, e: CrashEntry, maxLines: Int = 60): String {
        val records = mutableListOf<MutableList<String>>()
        for (line in out.lineSequence()) {
            if (header.find(line) != null) records += mutableListOf<String>() else records.lastOrNull()?.add(line)
        }
        val matching = records.filter { r -> r.any { it == "Process: ${e.process}" || (e.pkg != null && it.startsWith("Package: ${e.pkg} ")) } }
        return (matching.ifEmpty { records }).joinToString("\n\n") { it.joinToString("\n").trim() }
            .lineSequence().take(maxLines).joinToString("\n")
    }
}
