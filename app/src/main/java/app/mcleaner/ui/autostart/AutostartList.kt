package app.mcleaner.ui.autostart

import app.mcleaner.core.autostart.AutostartApp
import app.mcleaner.core.autostart.AutostartState
import app.mcleaner.core.autostart.StartReason

enum class AutostartSort { NAME, STATE, REASON }

/** What the «Автозапуск» list shows: system apps only on request, search by name or package, three orders. */
object AutostartList {
    private fun stateRank(s: AutostartState) = when (s) {
        AutostartState.WILL_START -> 0
        AutostartState.STOPPED -> 1
        AutostartState.FROZEN -> 2
        AutostartState.RECEIVER_OFF -> 3
    }

    private fun reasonRank(r: StartReason?) = when (r) {
        StartReason.Self -> 0
        is StartReason.OpenedBy -> 1
        StartReason.User -> 2
        StartReason.Service -> 3
        StartReason.NotStarted -> 4
        StartReason.Unknown, null -> 5
    }

    fun visible(apps: List<AutostartApp>, reasons: Map<String, StartReason>, sort: AutostartSort, query: String, showSystem: Boolean): List<AutostartApp> {
        val q = query.trim()
        val byName = compareBy<AutostartApp> { it.label.lowercase() }.thenBy { it.packageName }
        return apps
            .filter { showSystem || !it.isSystem }
            .filter { q.isEmpty() || it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
            .sortedWith(
                when (sort) {
                    AutostartSort.NAME -> byName
                    AutostartSort.STATE -> compareBy<AutostartApp> { stateRank(it.state) }.then(byName)
                    AutostartSort.REASON -> compareBy<AutostartApp> { reasonRank(reasons[it.packageName]) }.then(byName)
                },
            )
    }
}
