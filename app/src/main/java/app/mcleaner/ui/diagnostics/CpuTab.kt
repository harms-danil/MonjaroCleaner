package app.mcleaner.ui.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mcleaner.core.cpu.CpuHistory
import app.mcleaner.core.cpu.RowKey
import app.mcleaner.core.i18n.tr
import app.mcleaner.ui.apps.AppsViewModel
import app.mcleaner.ui.common.Formatters

/** One line of the left list, live or from history. */
private data class CpuLine(val key: RowKey, val value: Double, val aboveMs: Long?)

@Composable
internal fun CpuTab(tabs: DiagTabsViewModel, apps: AppsViewModel) {
    val st by tabs.cpu.collectAsStateWithLifecycle()
    val ui by apps.ui.collectAsStateWithLifecycle()
    val labelOf: (String) -> String? = { pkg -> ui.apps.firstOrNull { it.packageName == pkg }?.label }
    val live = st.mode == CpuMode.LIVE
    val lines = if (live) st.rows.map { CpuLine(it.key, it.percent, null) }
    else st.history.mapNotNull { r -> RowKey.decode(r.code)?.let { CpuLine(it, r.avgPercent, r.aboveMs) } }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        DiagCard(Modifier.weight(1.2f).fillMaxHeight()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiagChip(st.mode == CpuMode.LIVE, tr("Сейчас", "Now")) { tabs.setCpuMode(CpuMode.LIVE) }
                DiagChip(st.mode == CpuMode.HOUR, tr("1 ч", "1 h")) { tabs.setCpuMode(CpuMode.HOUR) }
                DiagChip(st.mode == CpuMode.SINCE_BOOT, tr("С включения", "Since start")) { tabs.setCpuMode(CpuMode.SINCE_BOOT) }
                DiagChip(st.mode == CpuMode.DAY, tr("24 ч", "24 h")) { tabs.setCpuMode(CpuMode.DAY) }
            }
            Cores(st, live)
            when {
                live && st.failed -> DiagHint(tr("Не удалось прочитать счётчики процессора. Подробности — в журнале.", "Could not read the CPU counters. Details are in the journal."))
                st.waiting -> DiagHint(if (live) tr("Измеряю…", "Measuring…") else tr("Загружаю…", "Loading…"))
                !live && st.historyOff && lines.isEmpty() ->
                    DiagHint(tr("История копится, только когда MCleaner работает в фоне.", "History is collected only while MCleaner runs in the background."))
                lines.isEmpty() -> DiagHint(tr("Пока нет данных. История пишется раз в 5 минут.", "No data yet. History is written every 5 minutes."))
                else -> {
                    if (!live) {
                        val note = if (st.historyOff) tr(" Сейчас не копится: MCleaner не работает в фоне.", " Not collecting now: MCleaner is not running in the background.") else ""
                        DiagHint(tr("Есть данные за ", "Data for ") + durationText(st.historyMinutes * 60_000) + "." + note)
                    }
                    LazyColumn(Modifier.weight(1f)) {
                        items(lines, key = { it.key.code }) { l ->
                            val pkg = (l.key as? RowKey.App)?.pkg
                            val sub = when {
                                l.aboveMs != null && l.aboveMs > 0 -> tr("выше 5 %: ", "above 5%: ") + durationText(l.aboveMs)
                                pkg != null -> pkg
                                l.key is RowKey.Proc -> (l.key as RowKey.Proc).name
                                else -> null
                            }
                            DiagRow(
                                iconPkg = pkg,
                                title = DiagLabels.row(l.key, labelOf),
                                subtitle = sub,
                                valueText = (if (live) "" else tr("ср. ", "avg ")) + Formatters.percent(l.value),
                                selected = st.selected == l.key,
                                loadIcon = apps::icon,
                                valueAlert = l.value >= CpuHistory.THRESHOLD,
                            ) { tabs.selectCpu(l.key) }
                        }
                    }
                }
            }
        }
        val sel = st.selected
        val selApp = (sel as? RowKey.App)?.let { k -> ui.apps.firstOrNull { it.packageName == k.pkg } }
        val running = DiagActions.cpuRunning(inRows = live && st.rows.any { it.key == sel }, app = selApp)
        DiagSidePane(
            title = sel?.let { DiagLabels.row(it, labelOf) } ?: tr("Выберите строку слева", "Pick a row on the left"),
            subtitle = when (sel) {
                is RowKey.App -> sel.pkg
                is RowKey.Proc -> sel.name
                null -> tr("Процент — доля всего процессора (всех ядер). «Долго грузит» — выше 5 %.", "Percent of the whole processor (all cores). «Heavy» means above 5%.")
                else -> null
            },
            app = selApp,
            running = running,
            apps = apps,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
            if (live && sel is RowKey.App) {
                Text(tr("По ядрам (примерно)", "Per core (approximate)"), fontSize = 14.sp)
                if (st.appCores.isEmpty()) DiagHint(tr("Измеряю…", "Measuring…"))
                else CoreBars(st.appCores, st.appCores.mapIndexed { i, v -> "$i: ${Formatters.percent(v)}" }, height = 40)
                if (st.threads.isNotEmpty()) {
                    Text(tr("Самые занятые потоки", "Busiest threads"), fontSize = 14.sp)
                    st.threads.take(5).forEach { t ->
                        DiagHint("${t.name} · ${Formatters.percent(t.percent)} · " + tr("ядро ${t.core}", "core ${t.core}"))
                    }
                }
            } else if (!live && sel != null) {
                st.history.firstOrNull { it.code == sel.code }?.let { r ->
                    DiagHint(tr("В среднем ", "Average ") + Formatters.percent(r.avgPercent) + tr(" всего процессора", " of the whole CPU"))
                    DiagHint(tr("Выше 5 %: ", "Above 5%: ") + durationText(r.aboveMs))
                }
            }
        }
    }
}

@Composable
private fun Cores(st: CpuTabState, live: Boolean) {
    if (live) {
        if (st.cores.isEmpty()) return
        CoreBars(st.cores, st.cores.mapIndexed { i, v ->
            val mhz = st.freqsMhz.getOrNull(i)?.let { "\n$it " + tr("МГц", "MHz") } ?: ""
            "$i: ${Formatters.percent(v)}$mhz"
        })
    } else {
        if (st.coreSummary.isEmpty()) return
        CoreBars(st.coreSummary.map { it.avg }, st.coreSummary.mapIndexed { i, c ->
            "$i: ${Formatters.percent(c.avg)}\n" + tr("макс ", "max ") + Formatters.percent(c.max)
        })
    }
}
