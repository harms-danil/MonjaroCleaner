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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.mcleaner.core.diag.FolderTestRecord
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
import app.mcleaner.domain.FolderTests
import app.mcleaner.ui.common.MinTouch
import app.mcleaner.ui.theme.Palette

/** Result of «Диагностика»: the findings in short; the full report is in the file. */
@Composable
fun DiagnosticsDialog(
    state: DiagState,
    tests: List<FolderTestRecord>,
    onClose: () -> Unit,
    folderActions: FolderActions,
    reportActions: ReportActions,
) {
    val running = state.step != null
    var ask by remember { mutableStateOf<String?>(null) }
    val test = tests.firstOrNull { it.packageName == state.packageName }
    val canStartFolderTest = test == null && state.lookup is FolderTests.Lookup.Found
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = !running)) {
        Surface(
            modifier = Modifier.widthIn(max = 1100.dp).padding(horizontal = 32.dp),
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 8.dp)) {
                Text(tr("Диагностика: ${state.label}", "Diagnostics: ${state.label}"), style = MaterialTheme.typography.headlineSmall)
                Text(state.packageName, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                Column(
                    Modifier.padding(top = 12.dp).heightIn(max = 430.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!running) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Button(onClick = reportActions.run, enabled = !state.folderBusy, modifier = Modifier.heightIn(min = MinTouch)) {
                                Text(if (state.result != null || state.error != null) tr("Запустить снова", "Run again") else tr("Запустить диагностику", "Run diagnostics"))
                            }
                            if (canStartFolderTest) {
                                OutlinedButton(onClick = { ask = "start" }, enabled = !state.folderBusy, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Проверить без папки…", "Test without the folder…")) }
                            }
                            Text(
                                tr("Около 15 секунд. Отчёт сохранится в /sdcard/MCleaner/diag; для приложения хранятся последние ${app.mcleaner.domain.DiagReports.KEEP_PER_APP}.", "About 15 seconds. The report goes to /sdcard/MCleaner/diag; the last ${app.mcleaner.domain.DiagReports.KEEP_PER_APP} per app are kept."),
                                fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                            )
                        }
                    }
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
                    if (!running) {
                        ReportsPart(state.reports, reportActions)
                        FolderTestPart(state, test, folderActions, ask) { ask = it }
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

/** The app card's reports: run a new one, read, send to a phone or save a saved one. */
class ReportActions(
    val run: () -> Unit,
    val open: (app.mcleaner.domain.DiagReports.Report) -> Unit,
    val share: (app.mcleaner.domain.DiagReports.Report) -> Unit,
    val save: (app.mcleaner.domain.DiagReports.Report) -> Unit,
)

@Composable
private fun ReportsPart(reports: List<app.mcleaner.domain.DiagReports.Report>, act: ReportActions) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(tr("Отчёты", "Reports"), style = MaterialTheme.typography.titleSmall)
        if (reports.isEmpty()) {
            Text(tr("Отчётов по этому приложению пока нет.", "No reports for this app yet."), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        reports.forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(r.time, Modifier.weight(1f))
                TextButton(onClick = { act.open(r) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Открыть", "Open")) }
                TextButton(onClick = { act.share(r) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("На телефон", "To phone")) }
                TextButton(onClick = { act.save(r) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Сохранить…", "Save…")) }
            }
        }
    }
}

/** What the «Проверка без папки» part can do; all go through [AppsViewModel]. */
class FolderActions(
    val start: () -> Unit,
    val restore: (FolderTestRecord) -> Unit,
    val forget: (FolderTestRecord) -> Unit,
    val deleteLeftover: (String) -> Unit,
    val reboot: () -> Unit,
    /** Backups whose last restore found no copy. */
    val copyMissing: Set<String> = emptySet(),
)

/** Asked before «Забыть проверку»: from the dialog and from the banner on the apps screen. */
@Composable
fun ForgetTestDialog(test: FolderTestRecord, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(tr("Забыть проверку?", "Forget the test?")) },
        text = { Text(tr("Копии ${test.backup} нет на месте. MCleaner перестанет напоминать о проверке; на диске ничего не меняется.", "The copy ${test.backup} is not there. MCleaner stops reminding about the test; nothing on disk changes.")) },
        confirmButton = { Button(onClick = onConfirm, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Забыть", "Forget")) } },
        dismissButton = { TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Отмена", "Cancel")) } },
    )
}

/** «Проверка без папки»: rename the app's folder, look how the app behaves, put it back. */
@Composable
private fun FolderTestPart(state: DiagState, test: FolderTestRecord?, act: FolderActions, ask: String?, setAsk: (String?) -> Unit) {
    var deleting by remember { mutableStateOf<String?>(null) }
    val found = (state.lookup as? FolderTests.Lookup.Found)?.folder
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    val free = !state.folderBusy
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr("Проверка без папки", "Test without the folder"), style = MaterialTheme.typography.titleSmall)
        if (state.folderBusy) Text(tr("Выполняю…", "Working…"), fontSize = 14.sp, color = hint)
        state.folderMessage?.let { Text(it, fontSize = 14.sp) }
        when {
            test != null -> {
                val time = java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(test.startedAt))
                Text(
                    tr(
                        "Идёт с $time. Папка ${test.original} сейчас называется ${test.backup}. Перезагрузите магнитолу и проверьте приложение и кнопки на руле, затем верните папку.",
                        "Running since $time. The folder ${test.original} is now ${test.backup}. Restart the head unit, check the app and the steering-wheel buttons, then put the folder back.",
                    ),
                    fontSize = 14.sp, color = hint,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { act.restore(test) }, enabled = free, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Вернуть папку", "Put the folder back")) }
                    OutlinedButton(onClick = { setAsk("reboot") }, enabled = free, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Перезагрузить магнитолу", "Restart the head unit")) }
                    if (test.backup in act.copyMissing) TextButton(onClick = { setAsk("forget") }, enabled = free, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Забыть проверку…", "Forget the test…")) }
                }
            }
            state.lookup == null -> Text(tr("Ищу папку приложения…", "Looking for the app folder…"), fontSize = 14.sp, color = hint)
            state.lookup is FolderTests.Lookup.Failed -> Text(tr("Не удалось проверить папку приложения: Shizuku не ответил.", "Could not check the app folder: Shizuku did not answer."), fontSize = 14.sp, color = Palette.Warn)
            found == null -> Text(
                tr("Своей папки в общей памяти у приложения нет — это обычное дело: данные лежат во внутренней памяти, и проверка без папки ему не нужна.", "The app has no folder of its own on shared storage — that is usual: its data is in internal storage, and it needs no test without the folder."),
                fontSize = 14.sp, color = hint,
            )
            else -> {
                Text(
                    tr(
                        "${found.path}: ${FolderText.contents(found)}. Папка будет переименована (не удалена), приложение не останавливается. Вернуть можно в любой момент здесь или в «Приложениях».",
                        "${found.path}: ${FolderText.contents(found)}. The folder is renamed (not deleted), the app is not stopped. Put it back any time here or in Apps.",
                    ),
                    fontSize = 14.sp, color = hint,
                )
            }
        }
        if (state.leftovers.isNotEmpty()) {
            Text(
                tr(
                    "Папки, которые приложение создало, пока исходной не было, — MCleaner отодвинул их при возврате. Исходная папка и копия …mcleaner-bak-… сюда не попадают.",
                    "Folders the app created while the original was away — MCleaner moved them aside on restore. The original folder and the …mcleaner-bak-… copy are never listed here.",
                ),
                fontSize = 14.sp, color = hint,
            )
            state.leftovers.forEach { path ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(path, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { deleting = path }, enabled = free, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Удалить…", "Delete…")) }
                }
            }
        }
    }
    deleting?.let { path ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr("Удалить новую папку?", "Delete the new folder?")) },
            text = {
                Text(
                    tr(
                        "$path будет удалена насовсем. Это папка, которую приложение создало, пока исходной не было; исходная папка и её копии не затрагиваются.",
                        "$path will be deleted for good. It is the folder the app created while the original was away; the original folder and its copies are not touched.",
                    ),
                )
            },
            confirmButton = { Button(onClick = { deleting = null; act.deleteLeftover(path) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Удалить", "Delete")) } },
            dismissButton = { TextButton(onClick = { deleting = null }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Отмена", "Cancel")) } },
        )
    }
    when (ask) {
        "start" -> AlertDialog(
            onDismissRequest = { setAsk(null) },
            title = { Text(tr("Проверить без папки?", "Test without the folder?")) },
            text = {
                Text(
                    tr(
                        "Папка ${found?.path} будет переименована. Если приложение создаст новую, при возврате она не перезапишет исходную: новая сохранится рядом под именем …mcleaner-new-…, её можно будет удалить здесь же.\n\nДальше: перезагрузите магнитолу и проверьте, как работает приложение.",
                        "The folder ${found?.path} will be renamed. If the app creates a new one, it will not overwrite the original on restore: the new one is kept next to it as …mcleaner-new-…, and can be deleted here.\n\nThen restart the head unit and check how the app works.",
                    ),
                )
            },
            confirmButton = { Button(onClick = { setAsk(null); act.start() }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Переименовать", "Rename")) } },
            dismissButton = { TextButton(onClick = { setAsk(null) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Отмена", "Cancel")) } },
        )
        "reboot" -> AlertDialog(
            onDismissRequest = { setAsk(null) },
            title = { Text(tr("Перезагрузить магнитолу?", "Restart the head unit?")) },
            text = { Text(tr("Магнитола выключится и включится, как при обычном запуске. MCleaner запомнил проверку — после включения её можно завершить.", "The head unit restarts as on a normal start. MCleaner keeps the test — you can finish it after the restart.")) },
            confirmButton = { Button(onClick = { setAsk(null); act.reboot() }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Перезагрузить", "Restart")) } },
            dismissButton = { TextButton(onClick = { setAsk(null) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Отмена", "Cancel")) } },
        )
        "forget" -> test?.let { t -> ForgetTestDialog(t, onConfirm = { setAsk(null); act.forget(t) }, onCancel = { setAsk(null) }) }
    }
}

@Composable
private fun Part(title: String, lines: List<String>) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        lines.forEach { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
