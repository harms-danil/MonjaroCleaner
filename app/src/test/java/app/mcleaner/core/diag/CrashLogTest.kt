package app.mcleaner.core.diag

import app.mcleaner.core.parse.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogTest {
    private val list = """
        2026-12-11 23:05:58 system_app_crash (text, 701 bytes)
        Process: com.android.calendar
        Package: com.android.calendar v28 (9)
        2026-12-11 23:14:36 system_app_crash (text, 701 bytes)
        Process: com.android.calendar
        Package: com.android.calendar v28 (9)
        2026-12-11 23:20:01 data_app_anr (text, 3000 bytes)
        Process: ru.yandex.disk:sync
        2026-12-11 23:21:00 SYSTEM_TOMBSTONE (text, 9000 bytes)
        pid: 812, tid: 830, name: Binder:812_2  >>> /vendor/bin/hw/android.hardware.bluetooth@1.0-service <<<
    """.trimIndent()

    private val calendar = CrashEntry("2026-12-11", "23:14:36", "system_app_crash", "com.android.calendar", "com.android.calendar")

    @Test
    fun `groups by app and kind newest first`() {
        val g = CrashLog.group(CrashLog.parseList(list))
        assertEquals(listOf("/vendor/bin/hw/android.hardware.bluetooth@1.0-service", "ru.yandex.disk", "com.android.calendar"), g.map { it.name })
        assertEquals(2, g.last().entries.size)
        assertEquals("2026-12-11 23:14:36", g.last().entries.first().stamp)
        assertEquals(CrashKind.ANR, g[1].kind)
        assertEquals(CrashKind.NATIVE, g[0].kind)
    }

    @Test
    fun `text command selects one entry`() = assertEquals(
        "dumpsys dropbox --print 2026-12-11 23:14:36 system_app_crash | head -c 60000",
        CrashLog.textCommand(calendar),
    )

    @Test
    fun `pickText keeps stack, drops header`() {
        val text = CrashLog.pickText(Fixtures.read("dropbox_print_crash.txt"), calendar)
        assertTrue(text.startsWith("Process: com.android.calendar"))
        assertTrue("RemoteServiceException" in text)
        assertFalse("Drop box contents" in text || "Searching for" in text || "=====" in text)
    }

    @Test
    fun `truncated list is tolerated`() {
        val cut = list + "\n2026-12-11 23:30:00 data_app_crash (text, 10 bytes)"
        assertEquals(4, CrashLog.parseList(cut).size)
    }

    @Test
    fun `kinds by tag`() {
        assertEquals(CrashKind.CRASH, CrashLog.kind("data_app_crash"))
        assertEquals(CrashKind.ANR, CrashLog.kind("system_app_anr"))
        assertEquals(CrashKind.NATIVE, CrashLog.kind("data_app_native_crash"))
    }

    @Test
    fun `app native crash is not counted twice`() {
        val twice = """
            2026-12-11 10:00:00 data_app_native_crash (text, 500 bytes)
            Process: com.foo
            Package: com.foo v1 (1)
            2026-12-11 10:00:01 SYSTEM_TOMBSTONE (text, 9000 bytes)
            pid: 900, tid: 900, name: com.foo  >>> com.foo <<<
        """.trimIndent()
        assertEquals(listOf(1), CrashLog.group(CrashLog.parseList(twice)).map { it.count })
    }

    @Test
    fun `crash of a shared process goes to its first package`() {
        val out = """
            2026-12-11 10:00:00 system_app_crash (text, 500 bytes)
            Process: com.android.phone
            Package: com.android.phone v28 (9)
            Package: com.android.server.telecom v28 (9)
        """.trimIndent()
        assertEquals("com.android.phone", CrashLog.parseList(out).single().pkg)
    }
}
