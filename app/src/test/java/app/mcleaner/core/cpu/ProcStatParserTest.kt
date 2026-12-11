package app.mcleaner.core.cpu

import org.junit.Assert.assertEquals
import org.junit.Test

class ProcStatParserTest {
    private val sys = "1600 (system_server) S 1461 1461 0 0 -1 1077936448 13511 1878 689 0 39 15 0 5 18 -2 106 0 256 4680896512 57571 18446744073709551615 1 1 0 0 0 0 4612 1 1073775864 0 0 0 17 3 0 0 32 0 0 0 0 0 0 0 0 0 0"

    @Test
    fun `parses ticks start and core`() =
        assertEquals(listOf(ProcSample(1600, "system_server", 54, 256, 3)), ProcStatParser.parse(sys))

    @Test
    fun `name with spaces and parens`() =
        assertEquals("Signal (x) y", ProcStatParser.parse(sys.replace("(system_server)", "(Signal (x) y)")).single().comm)

    @Test
    fun `parse ignores truncated last line`() =
        assertEquals(1, ProcStatParser.parse(sys + "\n1601 (binder:1600_1) S 1461 1461 0").size)

    @Test
    fun `ps names keep full name`() = assertEquals(
        mapOf(1 to "init", 2 to "[kthreadd]", 4051 to "com.logstas.myregion:service"),
        PsNames.parse("  PID NAME\n    1 init\n    2 [kthreadd]\n 4051 com.logstas.myregion:service\n"),
    )

    @Test
    fun `max freq in MHz`() = assertEquals(listOf(1785, null, 2419), CpuFreq.parseMhz("1785600\n-\n2419200\n"))

    @Test
    fun `zero frequency means unknown`() = assertEquals(listOf(null), CpuFreq.parseMhz("0\n2\n").distinct())
}
