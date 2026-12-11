package app.mcleaner.core.cpu

/** What a row of the CPU list stands for; [code] is how history stores it. */
sealed interface RowKey {
    val code: String

    data class App(val pkg: String) : RowKey {
        override val code get() = "a:$pkg"
    }

    data class Proc(val name: String) : RowKey {
        override val code get() = "p:$name"
    }

    data object Kernel : RowKey {
        override val code get() = "k"
    }

    data object AndroidSystem : RowKey {
        override val code get() = "s"
    }

    companion object {
        fun decode(code: String): RowKey? = when {
            code == "k" -> Kernel
            code == "s" -> AndroidSystem
            code.startsWith("a:") -> App(code.substring(2))
            code.startsWith("p:") -> Proc(code.substring(2))
            else -> null
        }
    }
}

data class CpuRow(val key: RowKey, val percent: Double, val pids: List<Int>)

/**
 * Rows by process name, not by UID: in the car GMC runs as UID 1000 together with system_server and the ECARX apps,
 * so a UID would hide it.
 */
object CpuRows {
    private const val MIN_PERCENT = 0.05

    fun keyOf(name: String, packages: Set<String>): RowKey {
        if (name.startsWith("[")) return RowKey.Kernel
        if (name == "system_server") return RowKey.AndroidSystem
        val bare = if (name.startsWith("/")) name.substringAfterLast('/') else name
        val pkg = bare.substringBefore(':')
        return if (pkg in packages) RowKey.App(pkg) else RowKey.Proc(bare)
    }

    /** [names]: pid → process name; a pid without one is skipped (it vanished before `ps`). */
    fun group(loads: Map<Int, Double>, names: Map<Int, String>, packages: Set<String>): List<CpuRow> =
        loads.entries.mapNotNull { (pid, pct) -> names[pid]?.let { Triple(keyOf(it, packages), pid, pct) } }
            .groupBy { it.first }
            .map { (key, items) -> CpuRow(key, items.sumOf { it.third }, items.map { it.second }.sorted()) }
            .filter { it.percent >= MIN_PERCENT }
            .sortedByDescending { it.percent }
}
