package app.mcleaner.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mcleaner.core.i18n.tr
import app.mcleaner.core.log.L
import app.mcleaner.data.LogShareServer
import kotlinx.coroutines.delay

/** A file to a phone: a QR code with a link served by [server] in the local network while this is open. */
@Composable
fun ShareDialog(server: LogShareServer, title: String, lastStep: String, onClose: () -> Unit) {
    var session by remember { mutableStateOf<LogShareServer.Session?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var left by remember { mutableLongStateOf(LogShareServer.LIFETIME_MS) }
    DisposableEffect(Unit) {
        runCatching { session = server.start() }.onFailure {
            L.w("Share", "server start failed", it)
            error = it.message ?: it.javaClass.simpleName
        }
        onDispose { server.stop() }
    }
    LaunchedEffect(session) {
        val s = session ?: return@LaunchedEffect
        while (true) {
            left = s.stopsAtMs - System.currentTimeMillis()
            if (left <= 0) {
                onClose()
                break
            }
            delay(1_000)
        }
    }
    val url = session?.url
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouch)) { Text(tr("Остановить", "Stop")) } },
        title = { Text(title) },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                if (url != null) QrCode(url, 260.dp, contentDescription = url)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        error != null -> Text(tr("Не удалось запустить: $error", "Could not start: $error"))
                        session != null && url == null -> Text(
                            tr(
                                "Магнитола не подключена к Wi-Fi и не раздаёт его. Подключите её к точке доступа телефона или к той же сети и откройте окно снова.",
                                "The head unit is not on Wi-Fi and is not sharing it. Connect it to the phone's hotspot or the same network and open this again.",
                            ),
                        )
                        else -> {
                            Text(
                                tr(
                                    "1. Телефон — в той же сети, что магнитола (или магнитола подключена к точке доступа телефона).\n2. Наведите камеру на QR-код и откройте ссылку.\n",
                                    "1. The phone is on the same network as the head unit (or the head unit is on the phone's hotspot).\n2. Scan the QR code and open the link.\n",
                                ) + lastStep,
                            )
                            session?.let { s ->
                                if (s.fallback) {
                                    Text(
                                        tr("Магнитола не в Wi-Fi: адрес ниже может быть недоступен с телефона. Надёжнее подключить магнитолу к точке доступа телефона.", "The head unit is not on Wi-Fi: the address below may be unreachable from a phone. Connecting the head unit to the phone's hotspot is more reliable."),
                                        color = app.mcleaner.ui.theme.Palette.Warn,
                                    )
                                }
                                s.links.forEach { (kind, link) ->
                                    Text(
                                        when (kind) {
                                            app.mcleaner.core.log.NetKind.WIFI -> tr("Wi-Fi", "Wi-Fi")
                                            app.mcleaner.core.log.NetKind.HOTSPOT -> tr("Точка доступа магнитолы", "Head unit hotspot")
                                            app.mcleaner.core.log.NetKind.OTHER -> tr("Другая сеть", "Other network")
                                        },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(link, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                                }
                            }
                            Text(
                                tr("Ссылка работает ещё ${left / 60_000}:${"%02d".format(left / 1000 % 60)} и пока открыто это окно.", "The link works for ${left / 60_000}:${"%02d".format(left / 1000 % 60)} more and while this window is open."),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
    )
}
