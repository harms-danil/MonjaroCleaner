package app.mcleaner.core.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProcessNamesTest {
    @Test
    fun `known system processes get a plain name`() {
        assertEquals("Отрисовка экрана", ProcessNames.friendly("surfaceflinger"))
        assertEquals("Системный журнал", ProcessNames.friendly("logd"))
        assertEquals("Потоки ядра", ProcessNames.friendly("kworker"))
    }

    @Test
    fun `hardware services are named by what they drive`() {
        assertEquals("Звук (драйвер)", ProcessNames.friendly("android.hardware.audio@2.0-service"))
        assertEquals("Данные машины (драйвер)", ProcessNames.friendly("android.hardware.automotive.vehicle@2.0-service"))
    }

    @Test
    fun `unknown process has no plain name`() {
        assertNull(ProcessNames.friendly("ecarx_daemon"))
    }
}
