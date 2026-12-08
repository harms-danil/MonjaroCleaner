package app.mcleaner.ui.apps

import app.mcleaner.domain.AppFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTextTest {
    private fun text(files: Int, kb: Long) = FolderText.contents(AppFolder("/sdcard/com.x", kb, files))

    @Test
    fun `a folder without files says so and shows no size`() {
        val t = text(0, 16)
        assertTrue(t, t.startsWith("файлов нет"))
        assertFalse(t, t.contains("КБ"))
    }

    @Test
    fun `file counts are declined in Russian`() {
        assertTrue(text(1, 4).startsWith("1 файл,"))
        assertTrue(text(2, 4).startsWith("2 файла,"))
        assertTrue(text(5, 4).startsWith("5 файлов,"))
        assertTrue(text(11, 4).startsWith("11 файлов,"))
        assertTrue(text(21, 4).startsWith("21 файл,"))
        assertTrue(text(112, 4).startsWith("112 файлов,"))
        assertTrue(text(1004, 4).startsWith("1004 файла,"))
    }

    @Test
    fun `size follows the count`() {
        assertEquals("2 файла, 16 КБ", text(2, 16))
    }
}
