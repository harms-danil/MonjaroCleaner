package app.mcleaner.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.mcleaner.core.i18n.tr
import app.mcleaner.core.update.UPDATE_REPO
import app.mcleaner.ui.common.InfoButton
import app.mcleaner.ui.common.InfoPart
import app.mcleaner.ui.common.LinkRow
import app.mcleaner.ui.common.QrCode
import app.mcleaner.ui.common.container
import app.mcleaner.ui.update.UpdateSection

private const val REPO_URL = "https://github.com/$UPDATE_REPO"

/** Tips for the author. Only shown as text and a QR code: MCleaner itself never goes there. */
internal const val TIP_URL = "https://pay.cloudtips.ru/p/611907cd"

/** «Что умеет» in About: one line per section of the app. */
private val FEATURES = listOf(
    "«Обзор» — память, накопитель, процессор и самые тяжёлые приложения; «Ускорить» останавливает фоновые приложения и чистит кэш, не трогая навигатор, музыку и белый список." to
        "Overview — memory, storage, CPU and the heaviest apps; Boost stops background apps and clears cache without touching the navigator, music and the whitelist.",
    "«Приложения» — память, процессор и кэш каждого приложения: остановить, очистить кэш, заморозить, добавить в белый список." to
        "Apps — memory, CPU and cache of each app: stop, clear cache, freeze, add to the whitelist.",
    "«Очистка» — кэш всех приложений и поиск мусора: старые APK, логи, временные файлы." to
        "Cleanup — cache of all apps and junk search: old APKs, logs, temporary files.",
    "«Обслуживание» — компиляция приложений для быстрого запуска, обслуживание и тест накопителя, ограничение фоновой работы." to
        "Maintenance — compiling apps for faster start, storage trim and test, background restriction.",
    "«Журнал» — что и когда делал MCleaner; выгрузка на телефон по QR-коду или в файл." to
        "Journal — what MCleaner did and when; export to a phone via QR code or to a file.",
    "Автоматика — запуск с магнитолой, автоускорение после включения и по расписанию, предупреждение о нехватке памяти, автозапуск Shizuku." to
        "Automation — start with the head unit, auto-boost after start and on a schedule, low-memory warning, Shizuku autostart.",
    "Заморозка — отключить ненужное приложение, не удаляя его: не запускается и не занимает память, данные сохраняются." to
        "Freezing — disable an unneeded app without uninstalling it: it does not start or use memory, its data is kept.",
)

@Composable
fun AboutScreen() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // One compact line instead of a big header: the update buttons below fit without scrolling on 720 px.
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.RocketLaunch, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text("MCleaner", style = MaterialTheme.typography.titleLarge)
                Text(
                    tr("Очистка памяти и кэша магнитолы Geely Monjaro", "Memory and cache cleaner for the Geely Monjaro head unit"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(tr("Что умеет", "What it does"), color = MaterialTheme.colorScheme.primary)
            InfoButton(
                tr("Что умеет MCleaner", "What MCleaner does"),
                FEATURES.map { (ru, en) -> InfoPart(null, tr(ru, en)) } + InfoPart(
                    tr("Полный режим", "Full mode"),
                    tr(
                        "Полный режим работает через root магнитолы, а если его нет — через Shizuku (права ADB). Без него доступны обзор, очистка мусора и мягкая выгрузка фоновых приложений.",
                        "The full mode works through the head unit's root or, if there is none, through Shizuku (ADB rights). Without it: overview, junk cleanup and a gentle unload of background apps.",
                    ),
                ),
            )
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { UpdateSection(container().updates) }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                tr(
                    "Без рекламы и аналитики. В интернет ходит только за обновлениями — на GitHub, каждое обновление проверяется по подписи и SHA-256.",
                    "No ads, no analytics. Goes online only for updates — to GitHub; every update is checked by signature and SHA-256.",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            LinkRow(REPO_URL)
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(tr("Поддержать разработчика", "Support the developer"), style = MaterialTheme.typography.titleMedium)
            Text(
                tr(
                    "Если MCleaner пригодился, можно угостить автора чаем. Наведите камеру телефона на код.",
                    "If MCleaner has been useful, you can buy the author a cup of tea. Point your phone camera at the code.",
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            QrCode(TIP_URL, 200.dp, contentDescription = tr("QR-код со ссылкой для поддержки разработчика", "QR code with the link to support the developer"))
            LinkRow(TIP_URL)
        }
    }
}
