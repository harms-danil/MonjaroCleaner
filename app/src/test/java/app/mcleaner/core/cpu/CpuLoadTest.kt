package app.mcleaner.core.cpu

import app.mcleaner.core.model.CpuTimes
import org.junit.Assert.assertEquals
import org.junit.Test

class CpuLoadTest {
    private fun snap(total: Long, vararg p: ProcSample) = CpuSnapshot(CpuTimes(idle = 0, total = total), emptyList(), p.toList(), emptyMap())

    @Test
    fun `share of whole cpu`() =
        assertEquals(mapOf(10 to 25.0), CpuLoad.perProcess(snap(1000, ProcSample(10, "a", 100, 5, 0)), snap(1400, ProcSample(10, "a", 200, 5, 0))))

    @Test
    fun `reused pid counts as new process`() =
        assertEquals(mapOf(10 to 7.5), CpuLoad.perProcess(snap(1000, ProcSample(10, "a", 900, 5, 0)), snap(1400, ProcSample(10, "b", 30, 77, 0))))

    @Test
    fun `no time passed gives nothing`() =
        assertEquals(emptyMap<Int, Double>(), CpuLoad.perProcess(snap(1000, ProcSample(10, "a", 1, 5, 0)), snap(1000, ProcSample(10, "a", 9, 5, 0))))

    @Test
    fun `per core busy percent`() = assertEquals(
        listOf(50.0, 0.0),
        CpuLoad.perCore(
            CpuSnapshot(CpuTimes(0, 0), listOf(CpuTimes(100, 200), CpuTimes(100, 200)), emptyList(), emptyMap()),
            CpuSnapshot(CpuTimes(0, 0), listOf(CpuTimes(150, 300), CpuTimes(200, 300)), emptyList(), emptyMap()),
        ),
    )
}
