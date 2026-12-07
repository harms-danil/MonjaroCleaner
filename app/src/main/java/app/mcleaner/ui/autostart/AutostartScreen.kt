package app.mcleaner.ui.autostart

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mcleaner.core.autostart.AutostartApp
import app.mcleaner.core.autostart.AutostartState
import app.mcleaner.core.autostart.StartReason
import app.mcleaner.core.i18n.tr
import app.mcleaner.privileged.ShizukuState
import app.mcleaner.ui.common.Badge
import app.mcleaner.ui.common.BadgeKind
import app.mcleaner.ui.common.MinTouch
import app.mcleaner.ui.common.containerViewModel
import app.mcleaner.ui.theme.Palette

@Composable
fun AutostartScreen() {
    val vm = containerViewModel { AutostartViewModel(it) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle(null)
    val shizuku by vm.shizuku.collectAsStateWithLifecycle()
    val full = shizuku == ShizukuState.READY
    val off = settings?.noAutostart.orEmpty()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(ui.message) {
        ui.message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }
    LaunchedEffect(ui.allowed) {
        val app = ui.allowed ?: return@LaunchedEffect
        val r = snackbar.showSnackbar(
            tr("${app.label}: разрешено. Сейчас оно остановлено — откройте его один раз, и со следующего включения оно будет запускаться само.", "${app.label}: allowed. It is stopped now — open it once and it will start with the unit from the next boot."),
            actionLabel = tr("Открыть", "Open"),
            duration = SnackbarDuration.Long,
        )
        if (r == SnackbarResult.ActionPerformed) vm.open(app)
        vm.consumeAllowed()
    }
    LaunchedEffect(full) { vm.refresh() }

    val shown = ui.apps.filter { ui.showSystem || !it.isSystem }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card {
                Text(tr("Автозапуск", "Autostart"), style = MaterialTheme.typography.titleMedium)
                Text(
                    tr(
                        "Приложения, которые умеют запускаться сами при включении магнитолы. Если выключить «Запускать при включении», MCleaner остановит приложение: остановленным Android не присылает сигналов о старте. " +
                            "Откроете его сами — оно снова сможет запуститься, поэтому после каждого включения MCleaner останавливает его ещё раз. «Ускорить» и «Закрыть» тоже оставляют приложение остановленным до открытия.",
                        "Apps that can start on their own when the head unit turns on. Turning «Start with the unit» off makes MCleaner stop the app: Android sends no start signals to stopped apps. " +
                            "If you open it yourself it can start again, so MCleaner stops it again after every start. Boost and Close also leave an app stopped until it is opened.",
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    when (val t = ui.selfTrigger) {
                        null -> tr("MCleaner в это включение запустился, только когда его открыли.", "In this boot MCleaner started only when it was opened.")
                        "WIDGET" -> tr("MCleaner в это включение запустился сам — от виджета на рабочем столе.", "In this boot MCleaner started on its own — from the home-screen widget.")
                        else -> tr("MCleaner в это включение запустился сам (сигнал $t).", "In this boot MCleaner started on its own (signal $t).")
                    },
                    color = if (ui.selfTrigger == null) Palette.Warn else Palette.Good,
                )
                if (ui.selfTrigger == null) {
                    Text(
                        tr(
                            "Самый надёжный способ запускать MCleaner с магнитолой — поставить его виджет на рабочий стол: Android обновляет виджеты при включении, даже если прошивка остановила приложение.",
                            "The most reliable way to start MCleaner with the unit is its home-screen widget: Android updates widgets at boot even when the firmware has stopped the app.",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!full) Text(tr("Как запустились приложения и выключение автозапуска — в полном режиме (Shizuku).", "How apps started and turning autostart off need full mode (Shizuku)."), color = Palette.Warn)
                else if (!ui.loading && !ui.logCoversBoot) {
                    Text(
                        tr(
                            "Системный журнал уже не помнит момент включения — как запустились приложения, неизвестно. Точнее всего это видно в первые минуты после включения.",
                            "The system log no longer reaches back to the boot — how apps started is unknown. It is most accurate in the first minutes after the unit starts.",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(!ui.showSystem, { vm.setShowSystem(false) }, { Text(tr("Сторонние", "Third-party")) }, Modifier.heightIn(min = 48.dp))
                    FilterChip(ui.showSystem, { vm.setShowSystem(true) }, { Text(tr("Все, вместе с системными", "All, with system")) }, Modifier.heightIn(min = 48.dp))
                    TextButton(onClick = vm::refresh, enabled = !ui.loading, modifier = Modifier.heightIn(min = MinTouch)) { Text(if (ui.loading) tr("Обновляю…", "Refreshing…") else tr("Обновить", "Refresh")) }
                }
            }
            Card {
                if (ui.loading && shown.isEmpty()) Text(tr("Загрузка…", "Loading…"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!ui.loading && shown.isEmpty()) Text(tr("Приложений с автозапуском нет", "No apps with autostart"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                shown.forEachIndexed { i, app ->
                    if (i > 0) HorizontalDivider()
                    AppRow(app, ui, off, full, vm)
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun AppRow(app: AutostartApp, ui: AutostartUi, off: Set<String>, full: Boolean, vm: AutostartViewModel) {
    val wanted = app.packageName !in off
    val toggle = vm.canToggle(app)
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                when (app.state) {
                    AutostartState.WILL_START -> Badge(tr("запустится при включении", "starts with the unit"), BadgeKind.GOOD)
                    AutostartState.STOPPED -> Badge(tr("остановлено — не запустится", "stopped — will not start"), BadgeKind.INFO)
                    AutostartState.FROZEN -> Badge(tr("заморожено", "frozen"), BadgeKind.INFO)
                    AutostartState.RECEIVER_OFF -> Badge(tr("автозапуск выключен прошивкой", "autostart off by firmware"), BadgeKind.INFO)
                }
                if (app.isSystem) Badge(tr("системное", "system"), BadgeKind.WARN)
            }
            Text(
                app.packageName + (if (app.onlyLibrary) tr(" · только служебный запуск (фоновые задачи)", " · background-jobs start only") else ""),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
            )
            Text(reasonText(ui.reasons[app.packageName], ui.labels), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            if (toggle && wanted && app.state == AutostartState.STOPPED) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Остановлено (например, «Ускорить») — не запустится, пока его не откроют.", "Stopped (e.g. by Boost) — will not start until it is opened."), color = Palette.Warn, fontSize = 14.sp, modifier = Modifier.weight(1f, fill = false))
                    TextButton(onClick = { vm.open(app) }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Открыть", "Open")) }
                }
            }
        }
        if (toggle) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Switch(checked = wanted, onCheckedChange = { vm.setAutostart(app, it) }, enabled = full)
                Text(tr("Запускать\nпри включении", "Start with\nthe unit"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun reasonText(r: StartReason?, labels: Map<String, String>): String = when (r) {
    null, StartReason.Unknown -> tr("В это включение: нет данных", "This boot: no data")
    StartReason.Self -> tr("В это включение: запустилось само", "This boot: started on its own")
    StartReason.User -> tr("В это включение: открыто вручную", "This boot: opened by hand")
    StartReason.Service -> tr("В это включение: запущено службой по запросу другого приложения", "This boot: started for a service another app called")
    StartReason.NotStarted -> tr("В это включение: не запускалось", "This boot: did not start")
    is StartReason.OpenedBy -> r.by?.let { tr("В это включение: открыто приложением ${labels[it] ?: it}", "This boot: opened by ${labels[it] ?: it}") }
        ?: tr("В это включение: открыто другим приложением (кем — журнал уже не помнит)", "This boot: opened by another app (the log no longer says which)")
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}
