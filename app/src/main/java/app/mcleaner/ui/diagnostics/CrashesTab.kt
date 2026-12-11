package app.mcleaner.ui.diagnostics

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mcleaner.core.diag.CrashEntry
import app.mcleaner.core.diag.CrashGroup
import app.mcleaner.core.diag.CrashKind
import app.mcleaner.core.i18n.count
import app.mcleaner.core.i18n.tr
import app.mcleaner.core.parse.ProcessNames
import app.mcleaner.ui.apps.AppsViewModel
import app.mcleaner.ui.common.MinTouch

@Composable
internal fun CrashesTab(tabs: DiagTabsViewModel, apps: AppsViewModel) {
    val st by tabs.crashes.collectAsStateWithLifecycle()
    val ui by apps.ui.collectAsStateWithLifecycle()
    val labelOf: (String) -> String? = { pkg -> ui.apps.firstOrNull { it.packageName == pkg }?.label }
    fun title(g: CrashGroup): String {
        val bare = g.name.substringAfterLast('/')
        return labelOf(g.name) ?: ProcessNames.friendly(bare) ?: bare
    }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        DiagCard(Modifier.weight(1.2f).fillMaxHeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DiagHint(tr("Время по часам магнитолы", "Times by the head unit's clock"))
                Spacer(Modifier.weight(1f))
                OutlinedButton(tabs::refreshCrashes, Modifier.heightIn(min = MinTouch), enabled = !st.loading) { Text(tr("Обновить", "Refresh")) }
            }
            val groups = st.groups
            when {
                groups == null && st.loading -> DiagHint(tr("Читаю…", "Reading…"))
                groups == null -> DiagHint(tr("Не удалось прочитать журнал сбоев Android.", "Could not read Android's crash log."))
                groups.isEmpty() -> DiagHint(tr("За последние дни сбоев нет.", "No crashes in the last few days."))
                else -> LazyColumn(Modifier.weight(1f)) {
                    items(groups, key = { it.name + it.kind }) { g ->
                        DiagRow(
                            iconPkg = g.name.takeIf { labelOf(it) != null },
                            title = title(g),
                            subtitle = kindText(g.kind) + " · " + count(g.count, "раз", "раза", "раз", "time", "times"),
                            valueText = shortStamp(g.last),
                            selected = st.selected?.let { it.name == g.name && it.kind == g.kind } == true,
                            loadIcon = apps::icon,
                        ) { tabs.selectCrash(g) }
                    }
                }
            }
        }
        val sel = st.selected
        val app = sel?.let { g -> ui.apps.firstOrNull { it.packageName == g.name } }
        DiagSidePane(
            title = sel?.let { title(it) } ?: tr("Выберите сбой слева", "Pick a crash on the left"),
            subtitle = sel?.let { kindText(it.kind) + " · " + tr("последний ", "last ") + it.last.stamp },
            app = app,
            running = app?.isRunning == true,
            apps = apps,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
            when {
                sel == null -> Unit
                st.text == null -> DiagHint(tr("Загружаю текст…", "Loading the text…"))
                st.text!!.isBlank() -> DiagHint(tr("Текст сбоя не найден — Android мог его уже удалить.", "Crash text not found — Android may have removed it."))
                else -> Text(
                    st.text!!,
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    softWrap = false,
                )
            }
        }
    }
}

private fun kindText(k: CrashKind) = when (k) {
    CrashKind.CRASH -> tr("Падение", "Crash")
    CrashKind.ANR -> tr("Зависание", "Not responding")
    CrashKind.NATIVE -> tr("Падение (нативное)", "Native crash")
}

/** «23:14 11.12». */
private fun shortStamp(e: CrashEntry) = e.time.take(5) + " " + e.date.substring(8, 10) + "." + e.date.substring(5, 7)
