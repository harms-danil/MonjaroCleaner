package app.mcleaner.ui.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mcleaner.core.i18n.tr
import app.mcleaner.core.net.Traffic
import app.mcleaner.core.net.TrafficPeriod
import app.mcleaner.ui.apps.AppsViewModel
import app.mcleaner.ui.common.Formatters
import app.mcleaner.ui.common.MinTouch

@Composable
internal fun TrafficTab(tabs: DiagTabsViewModel, apps: AppsViewModel) {
    val st by tabs.traffic.collectAsStateWithLifecycle()
    val ui by apps.ui.collectAsStateWithLifecycle()
    val labelOf: (String) -> String? = { pkg -> ui.apps.firstOrNull { it.packageName == pkg }?.label }
    val rows = remember(st.totals, st.period) { st.totals?.let { Traffic.rows(it, st.period, tabs.packagesForUid) } }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        DiagCard(Modifier.weight(1.2f).fillMaxHeight()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                DiagChip(st.period == TrafficPeriod.TODAY, tr("Сегодня", "Today")) { tabs.setTrafficPeriod(TrafficPeriod.TODAY) }
                DiagChip(st.period == TrafficPeriod.WEEK, tr("7 дней", "7 days")) { tabs.setTrafficPeriod(TrafficPeriod.WEEK) }
                DiagChip(st.period == TrafficPeriod.MONTH, tr("30 дней", "30 days")) { tabs.setTrafficPeriod(TrafficPeriod.MONTH) }
                Spacer(Modifier.weight(1f))
                OutlinedButton(tabs::refreshTraffic, Modifier.heightIn(min = MinTouch), enabled = !st.loading) { Text(tr("Обновить", "Refresh")) }
            }
            when {
                rows == null && st.loading -> DiagHint(tr("Считаю…", "Counting…"))
                rows == null -> DiagHint(tr("Не удалось прочитать статистику Android.", "Could not read Android's statistics."))
                rows.isEmpty() -> DiagHint(tr("За этот период трафика нет.", "No traffic in this period."))
                else -> LazyColumn(Modifier.weight(1f)) {
                    items(rows, key = { it.uid }) { r ->
                        val single = r.packages.singleOrNull()?.takeIf { !r.shared }
                        DiagRow(
                            iconPkg = single,
                            title = DiagLabels.traffic(r, labelOf),
                            subtitle = single ?: "UID ${r.uid}",
                            valueText = trafficBytes(r.bytes),
                            selected = st.selectedUid == r.uid,
                            loadIcon = apps::icon,
                        ) { tabs.selectTraffic(r.uid) }
                    }
                }
            }
        }
        val sel = rows?.firstOrNull { it.uid == st.selectedUid }
        val pkg = sel?.packages?.singleOrNull()?.takeIf { !sel.shared }
        val app = pkg?.let { p -> ui.apps.firstOrNull { it.packageName == p } }
        DiagSidePane(
            title = sel?.let { DiagLabels.traffic(it, labelOf) } ?: tr("Выберите строку слева", "Pick a row on the left"),
            subtitle = sel?.let { trafficBytes(it.bytes) } ?: tr("Получено и отправлено вместе, по всем сетям.", "Received and sent together, all networks."),
            app = app,
            running = app?.isRunning == true,
            apps = apps,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
            if (sel != null && sel.shared && sel.packages.isEmpty()) {
                DiagHint(tr("Это служба Android, а не приложение.", "This is an Android service, not an app."))
            }
            if (sel != null && sel.shared && sel.packages.isNotEmpty()) {
                DiagHint(
                    tr(
                        "Android считает трафик по номеру пользователя (UID). Эти приложения делят один номер, разделить их нельзя.",
                        "Android counts traffic per user id (UID). These apps share one, so they cannot be split.",
                    ),
                )
                sel.packages.take(30).forEach { p -> DiagHint((labelOf(p)?.let { "$it · " } ?: "") + p) }
                if (sel.packages.size > 30) DiagHint(tr("и ещё ${sel.packages.size - 30}", "and ${sel.packages.size - 30} more"))
            }
        }
    }
}

/** КБ below a megabyte: «Сегодня» is often small. */
private fun trafficBytes(b: Long): String =
    if (b < 1024 * 1024) "${(b + 1023) / 1024} " + tr("КБ", "KB") else Formatters.bytes(b)
