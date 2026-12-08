package app.mcleaner.core.parse

import org.junit.Assert.assertEquals
import org.junit.Test

class CpuInfoParserTest {
    private val out = """
        Load: 0.01 / 0.04 / 0.02
        CPU usage from 101708ms to 11649ms ago (2026-11-25 22:39:17.401 to 2026-11-25 22:40:47.460):
          2.6% 1459/surfaceflinger: 0.3% user + 2.2% kernel / faults: 51 minor
          1.8% 1600/system_server: 1% user + 0.8% kernel / faults: 32089 minor
          12% 2200/ru.yandex.yandexnavi: 10% user + 2% kernel
          3.5% 2201/ru.yandex.yandexnavi:service: 3% user + 0.5% kernel
          0.4% 1749/com.android.systemui: 0.2% user + 0.1% kernel / faults: 2913 minor
          0% 2136/com.android.launcher3: 0% user + 0% kernel / faults: 727 minor
        29% TOTAL: 10% user + 19% kernel
    """.trimIndent()

    @Test
    fun `cpu per installed package, sub-processes summed`() {
        val installed = setOf("ru.yandex.yandexnavi", "com.android.systemui", "com.android.launcher3", "android")
        assertEquals(
            mapOf("ru.yandex.yandexnavi" to 15.5, "android" to 1.8, "com.android.systemui" to 0.4, "com.android.launcher3" to 0.0),
            CpuInfoParser.perPackage(out, installed),
        )
    }

    @Test
    fun `garbage gives nothing`() {
        assertEquals(emptyMap<String, Double>(), CpuInfoParser.perPackage("Permission Denial", setOf("a.b")))
    }

    @Test
    fun `new and gone processes are marked with plus and minus and still counted`() {
        val marked = """
              +12% 4321/com.example.game: 10% user + 2% kernel
              -3% 4322/com.example.old: 3% user + 0% kernel
        """.trimIndent()
        assertEquals(mapOf("com.example.game" to 12.0, "com.example.old" to 3.0), CpuInfoParser.perPackage(marked, setOf("com.example.game", "com.example.old")))
    }

    @Test
    fun `per-core percent is turned into a share of the whole processor`() {
        // dumpsys counts 100% per core: on the 8-core head unit the list summed to far more than 100.
        val pct = CpuInfoParser.perPackage(out, setOf("ru.yandex.yandexnavi", "android"), cores = 8)
        assertEquals(mapOf("ru.yandex.yandexnavi" to 1.9, "android" to 0.2), pct)
    }

    @Test
    fun `core count from the kernel's cpu range list`() {
        assertEquals(8, CpuInfoParser.coreCount("0-7\n", fallback = 2))
        assertEquals(5, CpuInfoParser.coreCount("0-3,6", fallback = 2))
        assertEquals(1, CpuInfoParser.coreCount("0", fallback = 2))
        assertEquals(2, CpuInfoParser.coreCount(null, fallback = 2))
        assertEquals(2, CpuInfoParser.coreCount("garbage", fallback = 2))
    }

    private val unit = """
        Load: 6.1 / 6.3 / 6.2
        CPU usage from 30123ms to 10456ms ago (2026-12-08 18:10:01.000 to 2026-12-08 18:10:20.667):
          120% 412/logd: 40% user + 80% kernel
          58% 3001/com.ecarx.gmc: 50% user + 8% kernel
          35% 3002/dd.monjaro.screensaver: 30% user + 5% kernel
          16% 3003/dd.monjaro.screensaver:render: 15% user + 1% kernel
          20% 1600/system_server: 12% user + 8% kernel
          9% 120/kworker/u16:2: 0% user + 9% kernel
          7% 121/kworker/u16:5: 0% user + 7% kernel
          4% 88/irq/123-qcom-dma: 0% user + 4% kernel
        41% TOTAL: 18% user + 20% kernel + 1.5% iowait + 0.8% irq + 0.7% softirq
    """.trimIndent()

    @Test
    fun `top processes include native daemons and kernel threads, apps grouped by package`() {
        val top = CpuInfoParser.topProcesses(unit, setOf("com.ecarx.gmc", "dd.monjaro.screensaver", "android"), cores = 8, limit = 5)
        assertEquals(
            listOf(
                ProcessCpu("logd", null, 15.0),
                ProcessCpu("com.ecarx.gmc", "com.ecarx.gmc", 7.3),
                ProcessCpu("dd.monjaro.screensaver", "dd.monjaro.screensaver", 6.4),
                ProcessCpu("android", "android", 2.5),
                ProcessCpu("kworker", null, 2.0),
            ),
            top,
        )
    }

    @Test
    fun `total line split into user and kernel`() {
        assertEquals(CpuTotal(total = 41.0, user = 18.0, kernel = 20.0, iowait = 1.5), CpuInfoParser.total(unit))
        assertEquals(null, CpuInfoParser.total("Permission Denial"))
    }

    private val unnamed = """
        Load: 25.0 / 24.0 / 23.0
          76% 4051/zygote64: 44% user + 32% kernel / faults: 79412 minor
          43% 600/surfaceflinger: 20% user + 23% kernel
          8% 5000/zygote: 4% user + 4% kernel
        91% TOTAL: 53% user + 32% kernel + 1% iowait
    """.trimIndent()

    @Test
    fun `pids of processes that kept the zygote name`() {
        assertEquals(setOf(4051, 5000), CpuInfoParser.unnamedPids(unnamed))
    }

    @Test
    fun `an app process still called zygote64 is shown as its package`() {
        val top = CpuInfoParser.topProcesses(
            unnamed, setOf("com.logstas.myregion"), cores = 8, limit = 5,
            pidNames = mapOf(4051 to "com.logstas.myregion"),
        )
        assertEquals(ProcessCpu("com.logstas.myregion", "com.logstas.myregion", 9.5, listedAs = "zygote64"), top[0])
        assertEquals(ProcessCpu("surfaceflinger", null, 5.4), top[1])
        assertEquals(ProcessCpu("zygote", null, 1.0), top[2])
    }

    @Test
    fun `pid mappings of the activity manager give the process name of each pid`() {
        val lru = """
                PID #1605: ProcessRecord{35b7325 1605:system/1000}
                PID #4051: ProcessRecord{8ba9b0b 4051:com.logstas.myregion/1000}
                PID #1781: ProcessRecord{c4be580 1781:com.android.systemui/u0a24}
                PID #7001: ProcessRecord{3b70e69 7001:ru.yandex.music:player/u0a88}
        """.trimIndent()
        assertEquals(
            mapOf(1605 to "system", 4051 to "com.logstas.myregion", 1781 to "com.android.systemui", 7001 to "ru.yandex.music:player"),
            CpuInfoParser.pidMappings(lru),
        )
    }

    @Test
    fun `the real zygote daemon stays as it is`() {
        val top = CpuInfoParser.topProcesses(unnamed, emptySet(), cores = 8, limit = 5, pidNames = mapOf(4051 to "com.logstas.myregion"))
        assertEquals(ProcessCpu("zygote", null, 1.0), top.first { it.name == "zygote" })
    }

    @Test
    fun `an unnamed helper process is summed with its app without the note`() {
        val out = """
              40% 100/com.x: 40% user
              8% 5000/zygote: 8% user
        """.trimIndent()
        val top = CpuInfoParser.topProcesses(out, setOf("com.x"), cores = 8, limit = 5, pidNames = mapOf(5000 to "com.x:svc"))
        assertEquals(listOf(ProcessCpu("com.x", "com.x", 6.0)), top)
    }

    @Test
    fun `per package counts an unnamed app process`() {
        val pct = CpuInfoParser.perPackage(unnamed, setOf("com.logstas.myregion"), cores = 8, pidNames = mapOf(4051 to "com.logstas.myregion"))
        assertEquals(mapOf("com.logstas.myregion" to 9.5), pct)
    }

    @Test
    fun `pid mappings ignore the surrounding dump`() {
        val dump = """
            ACTIVITY MANAGER RUNNING PROCESSES (dumpsys activity processes)
              *APP* UID 1000 ProcessRecord{35b7325 1605:system/1000}
                user #0 uid=1000 gids={1000}
              PID mappings:
                PID #4051: ProcessRecord{8ba9b0b 4051:com.logstas.myregion/1000}
        """.trimIndent().lines().filter { "PID #" in it }.joinToString("\n")
        assertEquals(mapOf(4051 to "com.logstas.myregion"), CpuInfoParser.pidMappings(dump))
    }
}
