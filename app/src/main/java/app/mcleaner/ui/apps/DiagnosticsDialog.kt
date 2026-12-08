package app.mcleaner.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.mcleaner.core.i18n.tr
import app.mcleaner.domain.DiagSummary
import app.mcleaner.ui.common.MinTouch
import app.mcleaner.ui.theme.Palette

/** Result of «Диагностика»: the findings in short; the full report is in the file. */
@Composable
fun DiagnosticsDialog(state: DiagState, onClose: () -> Unit) {
    val running = state.step != null
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = !running)) {
        Surface(
            modifier = Modifier.widthIn(max = 1100.dp).padding(horizontal = 32.dp),
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 8.dp)) {
                Text(tr("Диагностика: ${state.label}", "Diagnostics: ${state.label}"), style = MaterialTheme.typography.headlineSmall)
                Column(
                    Modifier.padding(top = 12.dp).heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when {
                        running -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            CircularProgressIndicator()
                            Column {
                                Text(tr("Собираю: ${state.step}", "Collecting: ${state.step}"))
                                Text(
                                    tr("Около 15 секунд: сеть проверяется 20 раз подряд, чтобы поймать короткие попытки подключения.", "About 15 seconds: the network is sampled 20 times to catch short connection attempts."),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        state.error != null -> Text(tr("Не удалось: ${state.error}", "Failed: ${state.error}"), color = Palette.Warn)
                        state.result != null -> Findings(state.result)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouch)) { Text(if (running) tr("Отменить", "Cancel") else tr("Закрыть", "Close")) }
                }
            }
        }
    }
}

@Composable
private fun Findings(r: DiagSummary) {
    Part(
        tr("Приложение", "App"),
        listOf(
            "${r.packageName} · ${r.version}" + (if (r.system) tr(" · системное", " · system") else ""),
            "uid ${r.uid}" + if (r.sharedUid) tr(" — общий с другими пакетами, сеть может быть чужой", " — shared with other packages, sockets may be theirs") else "",
        ),
    )
    Part(tr("Процессы", "Processes"), r.processes.ifEmpty { listOf(tr("сейчас не запущено", "not running now")) })
    if (r.threads.isNotEmpty()) Part(tr("Самые занятые потоки", "Busiest threads"), r.threads)
    Part(
        tr("Куда подключается (20 срезов)", "Where it connects (20 samples)"),
        r.connections.map { (k, n) -> "$k × $n" }.ifEmpty {
            listOf(tr("Соединений не видно. Если в журнале «не могу подключиться», адрес закрыт и отказ мгновенный — смотрите адреса в коде ниже.", "No connections seen. If the log says it cannot connect, the port is closed and refused instantly — see addresses in the code below."))
        } + if (r.listening.isNotEmpty()) listOf(tr("Слушает: ", "Listens: ") + r.listening.joinToString()) else emptyList(),
    )
    Part(
        tr("Журнал: ${r.logLines} строк за ${"%.1f".format(r.logSeconds)} с", "Log: ${r.logLines} lines in ${"%.1f".format(r.logSeconds)} s"),
        r.logTop.map { (m, n) -> "$m × $n" },
    )
    r.code?.let { h ->
        if (h.addresses.isNotEmpty()) Part(tr("Адреса в коде", "Addresses in code"), h.addresses.take(30))
        if (h.links.isNotEmpty()) Part(tr("Ссылки в коде", "Links in code"), h.links.take(20))
        if (h.network.isNotEmpty()) Part(tr("Сетевые тексты в коде", "Network texts in code"), h.network.take(15))
        if (h.packages.isNotEmpty()) Part(tr("Другие приложения в коде", "Other apps in code"), h.packages.take(30))
    }
    r.codeError?.let { Part(tr("Код", "Code"), listOf(tr("не прочитан: $it", "not read: $it"))) }
    Part(tr("Пользуется", "Uses"), r.uses.ifEmpty { listOf("—") })
    Part(tr("Его службы", "Its services"), r.services.ifEmpty { listOf("—") })
    Part(tr("От него зависят", "Depend on it"), r.clients.ifEmpty { listOf("—") })
    Text(
        r.file?.let { tr("Полный отчёт: $it", "Full report: $it") } ?: tr("Отчёт не сохранён: нет доступа к памяти", "Report not saved: no storage access"),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Part(title: String, lines: List<String>) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        lines.forEach { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
