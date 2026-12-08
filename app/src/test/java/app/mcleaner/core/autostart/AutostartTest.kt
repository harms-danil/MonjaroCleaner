package app.mcleaner.core.autostart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutostartLogTest {
    private val events = """
        12-07 12:05:00.100  1462  1462 I boot_progress_start: 1912
        12-07 12:05:23.685  1599  1616 I am_proc_start: [0,2433,10073,com.shihab.diplay,broadcast,com.shihab.diplay/com.shilapi.xcertplay.BootReceiver]
        12-07 12:05:24.058  1599  1616 I am_proc_start: [0,2477,10077,app.mcleaner,broadcast,app.mcleaner/.auto.BoostWidget]
        12-07 12:05:30.000  1599  1616 I am_proc_start: [0,2500,10090,ru.stellar.mspeed,activity,ru.stellar.mspeed/.MainActivity]
        12-07 12:05:31.000  1599  1616 I am_proc_start: [0,2501,10091,ru.yandex.music,activity,ru.yandex.music/.Main]
        12-07 12:05:32.000  1599  1616 I am_proc_start: [0,2502,10092,ru.yandex.yandexnavi:metrica,service,ru.yandex.yandexnavi/.Metrica]
        12-07 12:05:40.000  1599  1616 I am_proc_start: [0,2600,10073,com.shihab.diplay,activity,com.shihab.diplay/.Main]
    """.trimIndent()

    private val system = """
        12-07 12:05:29.900  1599  1671 I ActivityManager: START u0 {flg=0x10000000 cmp=ru.stellar.mspeed/.MainActivity} from uid 10050
        12-07 12:05:30.900  1599  1671 I ActivityManager: START u0 {act=android.intent.action.MAIN cat=[android.intent.category.LAUNCHER] flg=0x10200000 cmp=ru.yandex.music/.Main bnds=[1,2][3,4]} from uid 10022
    """.trimIndent()

    @Test
    fun `first process start of each app this boot, sub-processes count for their app`() {
        val starts = AutostartLog.firstStarts(events)
        assertEquals(ProcStart("broadcast", "com.shihab.diplay/com.shilapi.xcertplay.BootReceiver"), starts["com.shihab.diplay"])
        assertEquals(ProcStart("service", "ru.yandex.yandexnavi/.Metrica"), starts["ru.yandex.yandexnavi"])
        assertEquals(5, starts.size)
    }

    @Test
    fun `log reaches back to the boot only when boot markers are present`() {
        assertTrue(AutostartLog.coversBoot(events))
        assertFalse(AutostartLog.coversBoot(events.lines().drop(1).joinToString("\n")))
    }

    @Test
    fun `who opened an activity comes from START lines`() {
        assertEquals(mapOf("ru.stellar.mspeed" to 10050, "ru.yandex.music" to 10022), AutostartLog.activityCallers(system))
    }

    @Test
    fun `reasons for this boot`() {
        val starts = AutostartLog.firstStarts(events)
        val callers = AutostartLog.activityCallers(system)
        val names = mapOf(10050 to "plus.monjaro", 10022 to "ecarx.launcher3")
        val home = setOf("ecarx.launcher3")
        fun r(pkg: String) = AutostartLog.reason(pkg, starts, callers, names::get, home, coversBoot = true)
        assertEquals(StartReason.Self, r("com.shihab.diplay"))
        assertEquals(StartReason.OpenedBy("plus.monjaro"), r("ru.stellar.mspeed"))
        assertEquals(StartReason.User, r("ru.yandex.music"))
        assertEquals(StartReason.Service, r("ru.yandex.yandexnavi"))
        assertEquals(StartReason.NotStarted, r("com.example.none"))
        assertEquals(StartReason.Unknown, AutostartLog.reason("com.example.none", starts, callers, names::get, home, coversBoot = false))
    }

    @Test
    fun `an activity start with no START line left in the log has an unknown opener`() {
        val starts = mapOf("a.b" to ProcStart("activity", "a.b/.Main"))
        assertEquals(StartReason.OpenedBy(null), AutostartLog.reason("a.b", starts, emptyMap(), { null }, emptySet(), coversBoot = true))
    }
}

class AutostartStateTest {
    private fun app(stopped: Boolean = false, frozen: Boolean = false, receivers: List<BootReceiver> = listOf(BootReceiver("a.b.Boot", enabled = true, library = false))) =
        AutostartApp("a.b", "A", isSystem = false, stopped = stopped, frozen = frozen, receivers = receivers)

    @Test
    fun `an app starts with the unit unless stopped, frozen or its receivers are off`() {
        assertEquals(AutostartState.WILL_START, app().state)
        assertEquals(AutostartState.STOPPED, app(stopped = true).state)
        assertEquals(AutostartState.FROZEN, app(frozen = true).state)
        assertEquals(AutostartState.RECEIVER_OFF, app(receivers = listOf(BootReceiver("a.b.Boot", enabled = false, library = false))).state)
    }

    @Test
    fun `library receivers (WorkManager, Firebase) are service-only autostart`() {
        assertTrue(BootReceiver.isLibrary("androidx.work.impl.background.systemalarm.RescheduleReceiver"))
        assertTrue(BootReceiver.isLibrary("com.google.firebase.iid.FirebaseInstanceIdReceiver"))
        assertFalse(BootReceiver.isLibrary("com.shilapi.xcertplay.BootReceiver"))
        assertTrue(app(receivers = listOf(BootReceiver("androidx.work.X", enabled = true, library = true))).onlyLibrary)
        assertFalse(app().onlyLibrary)
    }

    @Test
    fun `only user apps other than MCleaner and Shizuku can have autostart turned off`() {
        assertTrue(AutostartPolicy.canToggle(app(), "app.mcleaner"))
        assertFalse(AutostartPolicy.canToggle(app().copy(isSystem = true), "app.mcleaner"))
        assertFalse(AutostartPolicy.canToggle(app().copy(packageName = "app.mcleaner"), "app.mcleaner"))
        assertFalse(AutostartPolicy.canToggle(app().copy(packageName = "moe.shizuku.privileged.api"), "app.mcleaner"))
        assertFalse(AutostartPolicy.canToggle(app().copy(packageName = "com.ecarx.radio"), "app.mcleaner"))
    }

    @Test
    fun `apps the car depends on are never kept stopped, even if listed`() {
        val protected = setOf("com.example.a11y", "com.third.launcher")
        assertTrue(AutostartPolicy.mayKeepStopped(app(), "app.mcleaner", protected))
        assertFalse(AutostartPolicy.mayKeepStopped(app().copy(packageName = "com.example.a11y"), "app.mcleaner", protected))
        assertFalse(AutostartPolicy.mayKeepStopped(app().copy(packageName = "com.third.launcher"), "app.mcleaner", protected))
        assertFalse(AutostartPolicy.mayKeepStopped(app().copy(isSystem = true), "app.mcleaner", protected))
        assertFalse(AutostartPolicy.mayKeepStopped(app().copy(packageName = "com.ecarx.radio"), "app.mcleaner", protected))
    }

    @Test
    fun `activity starts are read only from system_server's own log lines`() {
        // The whole system,main log took 45–60 s on the head unit and starved dumpsys meminfo.
        assertEquals(
            "p=\$(pidof system_server) && logcat -d -b system,main --pid=\$p 2>/dev/null | grep 'ActivityManager: START u' | tail -c 190000",
            AutostartLog.ACTIVITY_STARTS_COMMAND,
        )
    }
}
