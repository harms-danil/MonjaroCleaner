package app.mcleaner.ui.diagnostics

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mcleaner.core.diag.FolderTest
import app.mcleaner.core.i18n.tr
import app.mcleaner.core.model.AppInfo
import app.mcleaner.privileged.ShizukuState
import app.mcleaner.ui.apps.AppsViewModel
import app.mcleaner.ui.apps.DiagDialogs
import app.mcleaner.ui.apps.RunningFolderTests
import app.mcleaner.ui.common.MinTouch
import app.mcleaner.ui.common.SearchField
import app.mcleaner.ui.common.containerViewModel

/**
 * «Диагностика» as its own section: pick an app to diagnose, see running «Проверка без папки» tests, folders left
 * by them and the newest saved reports. Shares [AppsViewModel] (and so its state) with the apps screen.
 */
@Composable
fun DiagnosticsScreen() {
    val vm = containerViewModel { AppsViewModel(it) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val shizuku by vm.shizuku.collectAsStateWithLifecycle()
    val full = shizuku == ShizukuState.READY
    val leftovers by vm.allLeftovers.collectAsStateWithLifecycle()
    val reports by vm.reports.collectAsStateWithLifecycle()
    val tests by vm.folderTests.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var query by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<FolderTest.Leftover?>(null) }

    LaunchedEffect(ui.message) {
        ui.message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }
    LaunchedEffect(full) {
        vm.onMode(full)
        vm.refreshDiagScreen()
    }
    DisposableEffect(Unit) {
        vm.diagScreenShown(true)
        onDispose { vm.diagScreenShown(false) }
    }
    val labelOf: (String) -> String = { pkg -> ui.apps.firstOrNull { it.packageName == pkg }?.label ?: pkg }

    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Left: the app to diagnose.
            Card(Modifier.weight(1f).fillMaxHeight()) {
                Title(tr("Проверить приложение", "Check an app"))
                SearchField(query, { query = it }, Modifier.fillMaxWidth())
                val shown = remember(ui.apps, query) {
                    val q = query.trim()
                    ui.apps
                        .filter { q.isBlank() || it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
                        .sortedWith(compareBy<AppInfo> { it.isSystem }.thenBy { it.label.lowercase() })
                }
                when {
                    !full -> Hint(tr("Диагностике нужен Shizuku.", "Diagnostics needs Shizuku."))
                    ui.loading && ui.apps.isEmpty() -> Hint(tr("Загружаю список приложений…", "Loading apps…"))
                    shown.isEmpty() -> Hint(tr("Ничего не найдено", "Nothing found"))
                    else -> LazyColumn(Modifier.weight(1f)) {
                        items(shown, key = { it.packageName }) { app -> AppPick(app, vm::icon) { vm.diagnose(app) } }
                    }
                }
            }
            // Right: what is going on and what was found before.
            Card(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                Title(tr("Проверки без папки", "Tests without the folder"))
                if (tests.isEmpty()) Hint(tr("Сейчас не идёт ни одной. Запустить можно из диагностики приложения.", "None running. Start one from an app's diagnostics."))
                RunningFolderTests(vm, labelOf)

                Title(tr("Оставленные папки", "Folders left behind"))
                if (leftovers.isEmpty()) {
                    Hint(tr("Нет. Сюда попадают новые папки (…mcleaner-new-…), которые приложение создало во время проверки.", "None. New folders (…mcleaner-new-…) an app made during a test show up here."))
                }
                leftovers.forEach { l ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(labelOf(l.packageName), fontSize = 16.sp)
                            Text(l.path, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { deleting = l }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Удалить…", "Delete…")) }
                    }
                }

                Title(tr("Недавние отчёты", "Recent reports"))
                if (reports.isEmpty()) Hint(tr("Пока нет. Отчёт сохраняется в /sdcard/MCleaner/diag после каждой диагностики.", "None yet. A report goes to /sdcard/MCleaner/diag after each diagnosis."))
                reports.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { vm.openReport(r) }.heightIn(min = MinTouch).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(labelOf(r.packageName), Modifier.weight(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.time, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    deleting?.let { l ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr("Удалить папку?", "Delete the folder?")) },
            text = { Text(tr("${l.path} будет удалена со всем содержимым. Это папка, которую ${labelOf(l.packageName)} создало во время проверки; исходная папка приложения не затрагивается.", "${l.path} is deleted with everything in it. It is the folder ${labelOf(l.packageName)} made during a test; the app's own folder is not touched.")) },
            confirmButton = { Button(onClick = { deleting = null; vm.deleteLeftoverOf(l) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Удалить", "Delete")) } },
            dismissButton = { TextButton(onClick = { deleting = null }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Отмена", "Cancel")) } },
        )
    }
    val open by vm.openReport.collectAsStateWithLifecycle()
    open?.let { o ->
        AlertDialog(
            onDismissRequest = vm::closeReport,
            modifier = Modifier.fillMaxWidth(0.85f),
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            title = { Text(tr("Отчёт: ${labelOf(o.report.packageName)}, ${o.report.time}", "Report: ${labelOf(o.report.packageName)}, ${o.report.time}")) },
            text = {
                Box(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    SelectionContainer {
                        Text(o.text ?: tr("Не удалось прочитать файл: нет доступа к памяти?", "Could not read the file: no storage access?"), fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            },
            confirmButton = { TextButton(onClick = vm::closeReport, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Закрыть", "Close")) } },
        )
    }
    DiagDialogs(vm)
}

@Composable
private fun Card(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))

@Composable
private fun Hint(text: String) = Text(text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun AppPick(app: AppInfo, loadIcon: suspend (String) -> ImageBitmap?, onClick: () -> Unit) {
    val icon by produceState<ImageBitmap?>(null, app.packageName) { value = loadIcon(app.packageName) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            val bmp = icon
            if (bmp != null) Image(bmp, contentDescription = null, Modifier.size(36.dp)) else Icon(Icons.Outlined.Android, contentDescription = null)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app.packageName, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
