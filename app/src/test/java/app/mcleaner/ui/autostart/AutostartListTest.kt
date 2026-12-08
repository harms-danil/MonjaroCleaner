package app.mcleaner.ui.autostart

import app.mcleaner.core.autostart.AutostartApp
import app.mcleaner.core.autostart.BootReceiver
import app.mcleaner.core.autostart.StartReason
import org.junit.Assert.assertEquals
import org.junit.Test

class AutostartListTest {
    private fun app(pkg: String, label: String, stopped: Boolean = false, system: Boolean = false) =
        AutostartApp(pkg, label, system, stopped, frozen = false, receivers = listOf(BootReceiver("$pkg.Boot", true, false)))

    private val apps = listOf(
        app("ru.yandex.yandexnavi", "Яндекс Навигатор"),
        app("com.shihab.diplay", "DiPlay", stopped = true),
        app("ru.stellar.mspeed", "Mspeed"),
        app("com.android.settings", "Settings", system = true),
    )
    private val reasons = mapOf(
        "ru.yandex.yandexnavi" to StartReason.User,
        "com.shihab.diplay" to StartReason.NotStarted,
        "ru.stellar.mspeed" to StartReason.OpenedBy("plus.monjaro"),
        "com.android.settings" to StartReason.Self,
    )

    private fun labels(sort: AutostartSort, query: String = "", system: Boolean = false) =
        AutostartList.visible(apps, reasons, sort, query, system).map { it.label }

    @Test
    fun `by name, system apps hidden unless asked`() {
        assertEquals(listOf("DiPlay", "Mspeed", "Яндекс Навигатор"), labels(AutostartSort.NAME))
        assertEquals(listOf("DiPlay", "Mspeed", "Settings", "Яндекс Навигатор"), labels(AutostartSort.NAME, system = true))
    }

    @Test
    fun `by state - will start first, then stopped`() {
        assertEquals(listOf("Mspeed", "Яндекс Навигатор", "DiPlay"), labels(AutostartSort.STATE))
    }

    @Test
    fun `by how it started - on its own, opened by an app, by hand, not started`() {
        assertEquals(listOf("Settings", "Mspeed", "Яндекс Навигатор", "DiPlay"), labels(AutostartSort.REASON, system = true))
    }

    @Test
    fun `search by name or package`() {
        assertEquals(listOf("Яндекс Навигатор"), labels(AutostartSort.NAME, query = "навиг"))
        assertEquals(listOf("DiPlay"), labels(AutostartSort.NAME, query = "SHIHAB"))
        assertEquals(listOf("Settings"), labels(AutostartSort.NAME, query = "settings", system = true))
    }

    @Test
    fun `with a switch first, then by name`() {
        val switchable = setOf("ru.stellar.mspeed", "com.shihab.diplay")
        assertEquals(
            listOf("DiPlay", "Mspeed", "Яндекс Навигатор"),
            AutostartList.visible(apps, reasons, AutostartSort.TOGGLE, "", false) { it.packageName in switchable }.map { it.label },
        )
    }
}
