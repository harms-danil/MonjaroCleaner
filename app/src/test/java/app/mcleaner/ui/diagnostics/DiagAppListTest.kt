package app.mcleaner.ui.diagnostics

import app.mcleaner.core.model.AppInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class DiagAppListTest {
    private fun app(pkg: String, label: String, cpu: Double?, system: Boolean = false, pss: Long? = null) =
        AppInfo(pkg, label, isSystem = system, isRunning = cpu != null, pssKb = pss, cacheBytes = null, isFrozen = false, cpuPercent = cpu)

    private val apps = listOf(
        app("ru.yandex.music", "Яндекс Музыка", 1.5),
        app("com.logstas.myregion", "GMC", 7.2, system = true),
        app("a.idle", "Б-приложение", null),
        app("ecarx.gallery", "Галерея", 0.0, system = true, pss = 900),
        app("b.zero", "А-приложение", 0.0, pss = 100),
    )

    @Test
    fun `by CPU, busiest first, then memory, not running last`() {
        assertEquals(
            listOf("com.logstas.myregion", "ru.yandex.music", "ecarx.gallery", "b.zero", "a.idle"),
            DiagAppList.shown(apps, "", DiagSort.CPU).map { it.packageName },
        )
    }

    @Test
    fun `by name, own apps first`() {
        assertEquals(
            listOf("b.zero", "a.idle", "ru.yandex.music", "com.logstas.myregion", "ecarx.gallery"),
            DiagAppList.shown(apps, "", DiagSort.NAME).map { it.packageName },
        )
    }

    @Test
    fun `search by name or package`() {
        assertEquals(listOf("com.logstas.myregion"), DiagAppList.shown(apps, " logstas ", DiagSort.CPU).map { it.packageName })
        assertEquals(listOf("ru.yandex.music"), DiagAppList.shown(apps, "музыка", DiagSort.NAME).map { it.packageName })
    }
}
