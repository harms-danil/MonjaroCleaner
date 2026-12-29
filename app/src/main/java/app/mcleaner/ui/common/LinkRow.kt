package app.mcleaner.ui.common

import android.widget.Toast
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import app.mcleaner.core.i18n.tr

/** A link as text with a «Копировать» button: the head unit usually has no browser to open it. */
@Composable
fun LinkRow(url: String) {
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(url, color = MaterialTheme.colorScheme.primary)
        TextButton(
            onClick = {
                clipboard.setText(AnnotatedString(url))
                Toast.makeText(context, tr("Ссылка скопирована", "Link copied"), Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.heightIn(min = MinTouch),
        ) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(" " + tr("Копировать", "Copy"))
        }
    }
}
