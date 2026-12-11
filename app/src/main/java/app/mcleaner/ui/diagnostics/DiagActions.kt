package app.mcleaner.ui.diagnostics

import app.mcleaner.core.cpu.RowKey
import app.mcleaner.core.i18n.tr
import app.mcleaner.core.model.AppInfo
import app.mcleaner.core.net.Traffic
import app.mcleaner.core.net.TrafficRow
import app.mcleaner.core.parse.ProcessNames
import app.mcleaner.core.policy.BoostPolicy

/** What «Остановить» looks like for a row of the CPU / traffic / crashes tabs. */
sealed interface StopButton {
    /** No button; [note] explains why when it matters. */
    data class Hidden(val note: String?) : StopButton

    data object NotRunning : StopButton

    /** In the whitelist: ask before stopping. */
    data object Confirm : StopButton

    data object Ready : StopButton
}

object DiagActions {
    /** GMC: stopping it turns off the steering-wheel buttons. */
    const val GMC = "com.logstas.myregion"

    fun stopButton(app: AppInfo?, running: Boolean, selfPackage: String, whitelist: Set<String>): StopButton = when {
        app == null -> StopButton.Hidden(null)
        app.packageName == GMC -> StopButton.Hidden(tr("Остановка отключает кнопки на руле", "Stopping it disables the steering-wheel buttons"))
        !BoostPolicy.canStopManually(app, selfPackage) -> StopButton.Hidden(null)
        !running -> StopButton.NotRunning
        app.packageName in whitelist -> StopButton.Confirm
        else -> StopButton.Ready
    }
}

object DiagLabels {
    fun row(key: RowKey, labelOf: (String) -> String?): String = when (key) {
        RowKey.Kernel -> tr("Ядро системы", "System kernel")
        RowKey.AndroidSystem -> tr("Система Android", "Android system")
        is RowKey.Proc -> ProcessNames.friendly(key.name) ?: key.name
        is RowKey.App -> labelOf(key.pkg) ?: key.pkg
    }

    fun traffic(row: TrafficRow, labelOf: (String) -> String?): String = when {
        row.uid == Traffic.UID_REMOVED -> tr("Удалённые приложения", "Removed apps")
        row.uid == Traffic.UID_TETHERING -> tr("Раздача интернета", "Tethering")
        row.uid in 0 until 10000 -> tr("Система Android и приложения машины", "Android system and car apps")
        row.packages.isEmpty() -> "UID ${row.uid}"
        else -> {
            val first = labelOf(row.packages.first()) ?: row.packages.first()
            if (row.packages.size > 1) first + tr(" и ещё ${row.packages.size - 1}", " and ${row.packages.size - 1} more") else first
        }
    }
}
