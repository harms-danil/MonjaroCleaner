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
}
