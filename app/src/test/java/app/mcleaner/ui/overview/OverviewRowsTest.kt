package app.mcleaner.ui.overview

import app.mcleaner.core.model.AppInfo
import app.mcleaner.core.parse.ProcessCpu
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OverviewRowsTest {
    private fun app(pkg: String, kb: Long?, cache: Long?, cpu: Double? = null) =
        AppInfo(pkg, pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }, false, true, kb, cache, false, cpu)

    private val apps = listOf(
        app("com.gmc", 196_000, 1_000, cpu = 1.0),
        app("com.navi", 300_000, 50_000_000),
        app("com.music", 80_000, 5_000_000),
    )
    private val cpu = listOf(
        ProcessCpu("surfaceflinger", null, 9.0),
        ProcessCpu("zygote64", "com.gmc", 20.0, listedAs = "zygote64"),
        ProcessCpu("com.gmc:remote", "com.gmc", 5.0),
    )

    @Test
    fun `by processor, an app's processes add up and system processes have no memory or cache`() {
        val rows = OverviewRows.build(apps, cpu, OverviewSort.CPU, limit = 8)
        assertEquals(listOf("com.gmc", "surfaceflinger", "com.navi", "com.music"), rows.map { it.key })
        assertEquals(25.0, rows[0].cpu!!, 0.001)
        assertEquals(196_000L, rows[0].memKb)
        assertEquals("zygote64", rows[0].listedAs)
        assertNull(rows[1].memKb)
        assertNull(rows[1].cacheBytes)
    }

    @Test
    fun `by memory and by cache, the processor column still shows a value`() {
        val byMem = OverviewRows.build(apps, cpu, OverviewSort.MEMORY, limit = 2)
        assertEquals(listOf("com.navi", "com.gmc"), byMem.map { it.key })
        assertEquals(25.0, byMem[1].cpu!!, 0.001)
        assertEquals(listOf("com.navi", "com.music"), OverviewRows.build(apps, cpu, OverviewSort.CACHE, limit = 2).map { it.key })
    }

    @Test
    fun `without processor data the apps fall back to their own average`() {
        val rows = OverviewRows.build(apps, null, OverviewSort.CPU, limit = 8)
        assertEquals("com.gmc", rows.first().key)
        assertEquals(1.0, rows.first().cpu!!, 0.001)
    }
}
