package app.mcleaner.ui.overview

import app.mcleaner.core.model.AppInfo
import app.mcleaner.core.parse.ProcessCpu

enum class OverviewSort { CPU, MEMORY, CACHE }

/**
 * One line of the overview table: an app (all its processes together) or a system process without an app.
 * [key] is the package name, or the process name for a system process.
 */
data class OverviewRow(
    val key: String,
    val packageName: String?,
    val processName: String?,
    val listedAs: String?,
    val cpu: Double?,
    val memKb: Long?,
    val cacheBytes: Long?,
)

object OverviewRows {
    /** [cpu]: the processor picture (shares of all cores); null until loaded or without full mode. */
    fun build(apps: List<AppInfo>, cpu: List<ProcessCpu>?, sort: OverviewSort, limit: Int): List<OverviewRow> {
        val byPkg = apps.associateBy { it.packageName }
        val cpuByPkg = cpu.orEmpty().filter { it.packageName != null }.groupBy { it.packageName!! }
        val appRows = (byPkg.keys + cpuByPkg.keys).map { pkg ->
            val a = byPkg[pkg]
            val procs = cpuByPkg[pkg]
            OverviewRow(
                key = pkg,
                packageName = pkg,
                processName = procs?.maxByOrNull { it.percent }?.name,
                listedAs = procs?.firstNotNullOfOrNull { it.listedAs },
                cpu = procs?.sumOf { it.percent } ?: a?.cpuPercent,
                memKb = a?.pssKb,
                cacheBytes = a?.cacheBytes,
            )
        }
        val systemRows = cpu.orEmpty().filter { it.packageName == null }.map {
            OverviewRow(it.name, null, it.name, null, it.percent, null, null)
        }
        val rows = appRows + systemRows
        return when (sort) {
            OverviewSort.CPU -> rows.filter { (it.cpu ?: 0.0) > 0 || it.memKb != null }
                .sortedWith(compareByDescending<OverviewRow> { it.cpu ?: -1.0 }.thenByDescending { it.memKb ?: -1L })
            OverviewSort.MEMORY -> rows.filter { it.memKb != null }.sortedByDescending { it.memKb }
            OverviewSort.CACHE -> rows.filter { (it.cacheBytes ?: 0) > 0 }.sortedByDescending { it.cacheBytes }
        }.take(limit)
    }
}
