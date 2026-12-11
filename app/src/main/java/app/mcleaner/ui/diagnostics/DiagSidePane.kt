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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mcleaner.core.i18n.tr
import app.mcleaner.core.model.AppInfo
import app.mcleaner.ui.apps.AppsViewModel
import app.mcleaner.ui.common.MinTouch

/** Card used by every «Диагностика» tab. */
@Composable
internal fun DiagCard(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
internal fun DiagTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))

@Composable
internal fun DiagHint(text: String) = Text(text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun DiagChip(selected: Boolean, label: String, onClick: () -> Unit) =
    FilterChip(selected, onClick, { Text(label) }, Modifier.heightIn(min = 48.dp))

/** A list row: icon (app icon when [iconPkg] is an app), title, second line, value on the right. */
@Composable
internal fun DiagRow(
    iconPkg: String?,
    title: String,
    subtitle: String?,
    valueText: String,
    selected: Boolean,
    loadIcon: suspend (String) -> ImageBitmap?,
    valueAlert: Boolean = false,
    onClick: () -> Unit,
) {
    val icon by produceState<ImageBitmap?>(null, iconPkg) { value = iconPkg?.let { loadIcon(it) } }
    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(bg).clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            val bmp = icon
            if (bmp != null) Image(bmp, contentDescription = null, Modifier.size(36.dp)) else Icon(Icons.Outlined.Android, contentDescription = null)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            valueText,
            Modifier.padding(start = 8.dp),
            fontSize = 15.sp,
            color = if (valueAlert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Vertical bars, one per core (or per value), with a caption under each. */
@Composable
internal fun CoreBars(values: List<Double>, captions: List<String>, modifier: Modifier = Modifier, height: Int = 56) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEachIndexed { i, v ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    val f = (v / 100.0).coerceIn(0.0, 1.0).toFloat()
                    val color = if (v >= 90) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    if (f > 0f) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(f).background(color))
                }
                Text(captions.getOrElse(i) { "" }, fontSize = 12.sp, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Right side of the CPU / traffic / crashes tabs: what is selected, its details, then «Отчёт» and «Остановить»
 * (the same actions as on the apps screen).
 */
@Composable
internal fun DiagSidePane(
    title: String,
    subtitle: String?,
    app: AppInfo?,
    running: Boolean,
    apps: AppsViewModel,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val whitelist by apps.whitelist.collectAsStateWithLifecycle()
    val self = LocalContext.current.packageName
    var confirm by remember { mutableStateOf(false) }
    DiagCard(modifier) {
        DiagTitle(title)
        if (subtitle != null) DiagHint(subtitle)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
        val stop = DiagActions.stopButton(app, running, self, whitelist)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (app != null) OutlinedButton({ apps.diagnose(app) }, Modifier.heightIn(min = MinTouch)) { Text(tr("Отчёт", "Report")) }
            when (stop) {
                is StopButton.Hidden -> stop.note?.let { DiagHint(it) }
                StopButton.NotRunning -> Button({}, Modifier.heightIn(min = MinTouch), enabled = false) { Text(tr("Не запущено", "Not running")) }
                StopButton.Confirm -> Button({ confirm = true }, Modifier.heightIn(min = MinTouch)) { Text(tr("Остановить", "Stop")) }
                StopButton.Ready -> Button({ app?.let(apps::stop) }, Modifier.heightIn(min = MinTouch)) { Text(tr("Остановить", "Stop")) }
            }
        }
    }
    if (confirm && app != null) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(tr("${app.label} в белом списке. Остановить всё равно?", "${app.label} is whitelisted. Stop it anyway?")) },
            confirmButton = { TextButton({ confirm = false; apps.stop(app) }) { Text(tr("Остановить", "Stop")) } },
            dismissButton = { TextButton({ confirm = false }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

/** «2 ч 10 мин», «35 мин». */
internal fun durationText(ms: Long): String {
    val min = ms / 60_000
    val h = min / 60
    val m = min % 60
    return when {
        h > 0 && m > 0 -> tr("$h ч $m мин", "$h h $m min")
        h > 0 -> tr("$h ч", "$h h")
        else -> tr("$m мин", "$m min")
    }
}
