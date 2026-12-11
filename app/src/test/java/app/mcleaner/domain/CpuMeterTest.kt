package app.mcleaner.domain

import app.mcleaner.core.parse.CpuInfoParser
import app.mcleaner.core.cpu.RowKey
import app.mcleaner.core.model.ShellResult
import app.mcleaner.privileged.FakePrivileged
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CpuMeterTest {
    private fun stat(pid: Int, name: String, ticks: Long, start: Long = 100, core: Int = 0) =
        "$pid ($name) S 1 1 0 0 -1 0 0 0 0 0 $ticks 0 0 0 20 0 1 0 $start 0 0 0 1 1 0 0 0 0 0 0 0 0 0 0 17 $core 0 0 0"

    private fun out(total: Long, procs: List<String>, ps: String) =
        "cpu  ${total / 2} 0 0 ${total / 2} 0 0 0 0 0 0\ncpu0 1 0 0 1 0 0 0 0\n##ps\n  PID NAME\n$ps\n##proc\n${procs.joinToString("\n")}\n"

    private var t = 0L
    private val fake = FakePrivileged()
    private var packageLoads = 0
    private val meter = CpuMeter(fake, { packageLoads++; setOf("ru.yandex.disk", "com.logstas.myregion") }, { t })
    private val cmd = CpuMeter.command(emptyList())

    private fun answer(total: Long, ticks: Long, name: String = "ru.yandex.disk", pid: Int = 300) {
        fake.responses[cmd] = ShellResult(0, out(total, listOf(stat(pid, name.take(15), ticks)), "  $pid $name"))
    }

    @Test
    fun `first sample is null, second has rows`() = runTest {
        answer(1000, 10)
        assertNull(meter.sample())
        t = 4000
        answer(1400, 110)
        val s = meter.sample()!!
        assertEquals(RowKey.App("ru.yandex.disk"), s.rows.single().key)
        assertEquals(25.0, s.rows.single().percent, 0.001)
        assertEquals(4000L, s.durationMs)
    }

    @Test
    fun `zygote pid resolved once`() = runTest {
        fake.responses[CpuInfoParser.PIDS_COMMAND] = ShellResult(0, "  PID #4051: ProcessRecord{1 4051:com.logstas.myregion/1000}")
        repeat(3) { i ->
            answer(1000L + i * 400, 10L + i * 50, name = "zygote64", pid = 4051)
            val s = meter.sample()
            if (i > 0) assertEquals(RowKey.App("com.logstas.myregion"), s!!.rows.single().key)
        }
        assertEquals(1, fake.calls.count { it == CpuInfoParser.PIDS_COMMAND })
    }

    @Test
    fun `unavailable resets previous snapshot`() = runTest {
        answer(1000, 10)
        meter.sample()
        fake.available = false
        assertNull(meter.sample())
        fake.available = true
        answer(1400, 20)
        assertNull(meter.sample())
        answer(1800, 30)
        assertNotNull(meter.sample())
    }

    @Test
    fun `thread section only for chosen pids`() {
        assertTrue("/proc/5/task/*/stat /proc/6/task/*/stat" in CpuMeter.command(listOf(5, 6)))
        assertFalse("##threads" in CpuMeter.command(emptyList()))
    }

    @Test
    fun `process missing from ps uses its stat name`() = runTest {
        fake.responses[cmd] = ShellResult(0, out(1000, listOf(stat(77, "logd", 1)), ""))
        meter.sample()
        fake.responses[cmd] = ShellResult(0, out(1400, listOf(stat(77, "logd", 41)), ""))
        assertEquals(RowKey.Proc("logd"), meter.sample()!!.rows.single().key)
    }

    @Test
    fun `duration counts awake time, not sleep`() = runTest {
        answer(1000, 10)
        meter.sample()
        t = 10 * 3_600_000L // the unit slept for hours between readings
        answer(1400, 110) // 400 jiffies on 1 core at 100 Hz = 4 s awake
        assertEquals(4000L, meter.sample()!!.durationMs)
    }

    @Test
    fun `package list is reused across background readings`() = runTest {
        repeat(6) { i ->
            t = i * 300_000L // every 5 minutes, 25 minutes in all
            answer(1000L + i * 400, 10L + i * 10)
            meter.sample()
        }
        assertEquals(1, packageLoads)
    }

    @Test
    fun `failed readings are counted until one succeeds`() = runTest {
        fake.responses[cmd] = ShellResult(1, "output too large")
        repeat(3) { meter.sample() }
        assertEquals(3, meter.failures)
        answer(1000, 10)
        meter.sample()
        assertEquals(0, meter.failures)
    }

    @Test
    fun `zygote name is not inherited by a new process with the same pid`() = runTest {
        fake.responses[CpuInfoParser.PIDS_COMMAND] = ShellResult(0, "  PID #4051: ProcessRecord{1 4051:com.logstas.myregion/1000}")
        fun zyg(total: Long, ticks: Long, start: Long) {
            fake.responses[cmd] = ShellResult(0, out(total, listOf(stat(4051, "zygote64", ticks, start)), "  4051 zygote64"))
        }
        zyg(1000, 10, 100)
        meter.sample()
        zyg(1400, 60, 100)
        assertEquals(RowKey.App("com.logstas.myregion"), meter.sample()!!.rows.single().key)
        // GMC died, another unrenamed process got pid 4051; the activity manager no longer lists it.
        fake.responses[CpuInfoParser.PIDS_COMMAND] = ShellResult(0, "")
        zyg(1800, 20, 900)
        assertEquals(RowKey.Proc("zygote64"), meter.sample()!!.rows.single().key)
    }

    @Test
    fun `per-core bars wait for a full interval after picking an app`() = runTest {
        answer(1000, 10)
        meter.sample()
        val picked = listOf(300)
        fake.responses[CpuMeter.command(picked)] = fake.responses[cmd]!!
        t = 4000
        assertTrue(meter.sample(picked)!!.appCores.isEmpty()) // pids changed: nothing measured yet
        t = 8000
        assertEquals(1, meter.sample(picked)!!.appCores.size) // idle app: bars at 0, not «Измеряю…» forever
    }
}
