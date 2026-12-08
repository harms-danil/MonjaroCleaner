package app.mcleaner.core.maintenance

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageLogsTest {
    @Test
    fun `vold log lines become trim events`() {
        val out = """
            11-26 15:18:05.093 D/vold    ( 1306): Starting trim of /data
            11-26 15:18:05.094 W/vold    ( 1306): Trim failed on /data: Operation not supported on transport endpoint
            11-26 15:20:01.000 I/vold    ( 1306): Trimmed 1073741824 bytes on /data in 3456ms
            11-26 15:20:01.001 I/vold    ( 1306): Something else
        """.trimIndent()
        assertEquals(
            listOf(
                TrimEvent.Started("/data"),
                TrimEvent.Failed("/data", "Operation not supported on transport endpoint"),
                TrimEvent.Trimmed("/data", 1073741824L, 3456L),
            ),
            VoldTrimLog.parse(out),
        )
    }

    @Test
    fun `storaged dump gives read and write bytes per app, foreground and background summed`() {
        val out = """
            17,1795591487
            1010 5373952 0 0 0 0 0 0 0
            com.android.calendar 0 0 1081344 16384 0 0 0 0
            com.android.launcher3 385024 1552384 0 122880 0 0 0 0
            junk
        """.trimIndent()
        assertEquals(
            listOf(
                AppIo("com.android.launcher3", readBytes = 385024, writtenBytes = 1552384L + 122880),
                AppIo("com.android.calendar", readBytes = 1081344, writtenBytes = 16384),
            ),
            Storaged.parse(out),
        )
    }

    @Test
    fun `storaged records repeated per hour are summed per app`() {
        val out = "1\ncom.a 1 2 3 4 0 0 0 0\n2\ncom.a 10 20 30 40 1 1 1 1"
        assertEquals(listOf(AppIo("com.a", readBytes = 1 + 3 + 10 + 30 + 1 + 1, writtenBytes = 2 + 4 + 20 + 40 + 1 + 1)), Storaged.parse(out))
    }

    @Test
    fun `unsupported trim is recognised`() {
        assertEquals(true, VoldTrimLog.unsupported(TrimEvent.Failed("/data", "Operation not supported on transport endpoint")))
        assertEquals(false, VoldTrimLog.unsupported(TrimEvent.Failed("/data", "I/O error")))
    }

    @Test
    fun `ENOTTY means the partition does not take TRIM either`() {
        assertEquals(true, VoldTrimLog.unsupported(TrimEvent.Failed("/ota_download", "Not a typewriter")))
        assertEquals(true, VoldTrimLog.unsupported(TrimEvent.Failed("/x", "Inappropriate ioctl for device")))
    }

    @Test
    fun `nothing supports TRIM when every partition refused it as unsupported`() {
        val car = listOf(
            TrimEvent.Started("/data"), TrimEvent.Failed("/data", "Operation not supported on transport endpoint"),
            TrimEvent.Started("/ota_download"), TrimEvent.Failed("/ota_download", "Not a typewriter"),
            TrimEvent.Started("/ivres"), TrimEvent.Failed("/ivres", "Operation not supported on transport endpoint"),
        )
        assertEquals(true, VoldTrimLog.noneSupported(car))
        assertEquals(false, VoldTrimLog.noneSupported(car + TrimEvent.Trimmed("/cache", 10, 5)))
        assertEquals(false, VoldTrimLog.noneSupported(listOf(TrimEvent.Started("/data"))))
        assertEquals(false, VoldTrimLog.noneSupported(listOf(TrimEvent.Failed("/data", "I/O error"))))
    }

    @Test
    fun `vold lines are read from the moment the trim was asked, not by count`() {
        assertEquals("logcat -d -t '12-07 14:06:38.000' -s vold 2>/dev/null", VoldTrimLog.sinceCommand("12-07 14:06:38.000\n"))
        assertEquals(null, VoldTrimLog.sinceCommand("date: bad format"))
        assertEquals(null, VoldTrimLog.sinceCommand("12-07 14:06:38.000'; touch /x"))
    }

    @Test
    fun bootVoldLog_isFilteredByVoldPid() {
        // Reading the whole log took 25–60 s on the head unit; logd filters by pid itself.
        assertEquals("p=\$(pidof vold) && logcat -d -b main,system --pid=\$p -s vold 2>/dev/null | tail -n 400", VoldTrimLog.BOOT_COMMAND)
    }

    @Test
    fun unsupportedIsRememberedOnlyFromAFinishedTrim() {
        val started = listOf(TrimEvent.Started("/data"), TrimEvent.Started("/cache"))
        val bothRefused = started + listOf(TrimEvent.Failed("/data", "Not a typewriter"), TrimEvent.Failed("/cache", "Operation not supported on transport endpoint"))
        assertEquals(true, VoldTrimLog.finishedUnsupported(bothRefused))
        // /data still running (or its line rolled out of the log): not proven.
        assertEquals(false, VoldTrimLog.finishedUnsupported(started + TrimEvent.Failed("/cache", "Operation not supported on transport endpoint")))
        assertEquals(false, VoldTrimLog.finishedUnsupported(listOf(TrimEvent.Failed("/cache", "Operation not supported on transport endpoint"))))
        assertEquals(false, VoldTrimLog.finishedUnsupported(started + listOf(TrimEvent.Trimmed("/data", 1, 1), TrimEvent.Failed("/cache", "Not a typewriter"))))
    }
}
