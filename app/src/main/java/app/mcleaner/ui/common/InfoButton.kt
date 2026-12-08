package app.mcleaner.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.mcleaner.core.i18n.tr

/** One titled paragraph inside an info popup. */
data class InfoPart(val title: String?, val text: String)

/** Round «i» button that opens a short explanation instead of long text on the screen. */
@Composable
fun InfoButton(title: String, parts: List<InfoPart>) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(MinTouch)) {
        Icon(Icons.Outlined.Info, contentDescription = tr("Подробнее", "More info"), tint = MaterialTheme.colorScheme.primary)
    }
    if (open) {
        Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(
                modifier = Modifier.widthIn(max = 900.dp).padding(horizontal = 48.dp),
                shape = AlertDialogDefaults.shape,
                color = AlertDialogDefaults.containerColor,
                tonalElevation = AlertDialogDefaults.TonalElevation,
            ) {
                Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall)
                    Column(
                        Modifier.padding(top = 16.dp).heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        parts.forEach { p ->
                            Column {
                                p.title?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                                Text(p.text, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { open = false }, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Понятно", "Got it")) }
                    }
                }
            }
        }
    }
}

/** Section title with an «i» button next to it. */
@Composable
fun TitleWithInfo(title: String, infoTitle: String, parts: List<InfoPart>) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        InfoButton(infoTitle, parts)
    }
}
