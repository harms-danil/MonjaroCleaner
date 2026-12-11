package app.mcleaner.core.cpu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CpuHistoryTest {
    private val fiveMin = 300_000L
    private fun iv(up: Long, load: Double? = null, boot: Int? = 3, cores: List<Double> = emptyList()) =
        CpuInterval(boot, up, fiveMin, if (load == null) emptyMap() else mapOf("a:x" to load), cores)

    @Test
    fun `interval keeps loads above half percent`() = assertEquals(
        mapOf("a:x" to 6.0),
        CpuHistory.interval(3, 900_000, fiveMin, listOf(CpuRow(RowKey.App("x"), 6.0, listOf(1)), CpuRow(RowKey.Kernel, 0.4, listOf(2))), listOf(1.0)).loads,
    )

    @Test
    fun `line round trip`() {
        val a = iv(900_000, 6.5, cores = listOf(12.5, 99.0))
        assertEquals(a, CpuHistory.decodeLine(CpuHistory.encodeLine(a)))
        val b = iv(900_000, boot = null)
        assertEquals(b, CpuHistory.decodeLine(CpuHistory.encodeLine(b)))
    }

    @Test
    fun `broken line is skipped`() = assertNull(CpuHistory.decodeLine("{\"b\":3,\"u\""))

    @Test
    fun `hour window ignores wall clock`() {
        val list = (1..15).map { iv(it * fiveMin) }
        assertEquals(list.takeLast(12), CpuHistory.window(list, CpuPeriod.HOUR, 3))
    }

    @Test
    fun `since boot by boot count`() {
        val list = listOf(iv(900_000, boot = 2), iv(300_000, boot = 3), iv(600_000, boot = 3))
        assertEquals(list.takeLast(2), CpuHistory.window(list, CpuPeriod.SINCE_BOOT, 3))
    }

    @Test
    fun `since boot without boot count follows uptime`() {
        val list = listOf(900_000L, 1_200_000L, 300_000L, 600_000L).map { iv(it, boot = null) }
        assertEquals(list.takeLast(2), CpuHistory.window(list, CpuPeriod.SINCE_BOOT, null))
    }

    @Test
    fun `summary average and time above threshold`() =
        assertEquals(listOf(CpuSummaryRow("a:x", 5.0, fiveMin)), CpuHistory.summary(listOf(iv(1, 10.0), iv(2))))

    @Test
    fun `cores average and max`() = assertEquals(
        listOf(CoreSummary(avg = 30.0, max = 50.0), CoreSummary(avg = 0.0, max = 0.0)),
        CpuHistory.cores(listOf(iv(1, cores = listOf(10.0, 0.0)), iv(2, cores = listOf(50.0, 0.0)))),
    )

    @Test
    fun `export text has one line per interval with labels`() {
        val list = listOf(CpuInterval(3, 3_900_000, fiveMin, mapOf("a:x" to 6.1, "k" to 0.7), listOf(12.0, 40.5)))
        assertEquals(
            "boot=3 up=1h05m dur=5m cores=12,40 | X 6.1, Ядро 0.7\n",
            CpuHistory.exportText(list) { if (it == "a:x") "X" else "Ядро" },
        )
    }

    @Test
    fun `hour log line covers the last hour`() {
        val list = (1..12).map { CpuInterval(3, it * fiveMin, fiveMin, if (it <= 6) mapOf("a:x" to 10.0) else mapOf("k" to 1.0), listOf(20.0 + it)) }
        assertEquals("hour: a:x 5.0%, k 0.5%; busiest core max 32%", CpuHistory.hourLogLine(list))
    }
}
