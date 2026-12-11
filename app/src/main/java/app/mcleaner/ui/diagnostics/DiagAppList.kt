package app.mcleaner.ui.diagnostics

import app.mcleaner.core.model.AppInfo

enum class DiagSort { NAME, CPU }

/** The list on the left of «Диагностика»: search by name or package, then the chosen order. */
object DiagAppList {
    fun shown(apps: List<AppInfo>, query: String, sort: DiagSort): List<AppInfo> {
        val q = query.trim()
        val order = when (sort) {
            DiagSort.NAME -> compareBy<AppInfo> { it.isSystem }.thenBy { it.label.lowercase() }
            DiagSort.CPU -> compareByDescending<AppInfo> { it.cpuPercent ?: -1.0 }.thenByDescending { it.pssKb ?: -1L }.thenBy { it.label.lowercase() }
        }
        return apps
            .filter { q.isEmpty() || it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
            .sortedWith(order)
    }
}
