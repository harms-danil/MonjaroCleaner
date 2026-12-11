package app.mcleaner.core.cpu

import org.junit.Assert.assertEquals
import org.junit.Test

class CpuRowsTest {
    private val pk = setOf("com.logstas.myregion", "ru.yandex.disk")

    @Test
    fun `subprocesses sum into package`() = assertEquals(
        listOf(CpuRow(RowKey.App("ru.yandex.disk"), 7.0, listOf(1, 2))),
        CpuRows.group(mapOf(1 to 4.0, 2 to 3.0), mapOf(1 to "ru.yandex.disk", 2 to "ru.yandex.disk:sync"), pk),
    )

    @Test
    fun `sorted and tiny rows dropped`() = assertEquals(
        listOf(RowKey.AndroidSystem, RowKey.Kernel),
        CpuRows.group(mapOf(1 to 1.0, 2 to 3.0, 3 to 0.01), mapOf(1 to "[kworker/0:1]", 2 to "system_server", 3 to "logd"), pk).map { it.key },
    )

    @Test
    fun `kernel system and native keys`() {
        assertEquals(RowKey.Kernel, CpuRows.keyOf("[kworker/0:1]", pk))
        assertEquals(RowKey.AndroidSystem, CpuRows.keyOf("system_server", pk))
        assertEquals(RowKey.Proc("surfaceflinger"), CpuRows.keyOf("/system/bin/surfaceflinger", pk))
        assertEquals(RowKey.App("com.logstas.myregion"), CpuRows.keyOf("com.logstas.myregion", pk))
        assertEquals(RowKey.Proc("com.unknown:x"), CpuRows.keyOf("com.unknown:x", pk))
    }

    @Test
    fun `codes round trip`() = listOf(RowKey.App("a.b"), RowKey.Proc("x:y"), RowKey.Kernel, RowKey.AndroidSystem)
        .forEach { assertEquals(it, RowKey.decode(it.code)) }
}
