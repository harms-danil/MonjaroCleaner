package app.mcleaner.core.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DurableFileTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `replaces the file whole and leaves no temp file`() {
        val f = File(tmp.root, "sub/history.json")
        assertTrue(DurableFile.write(f, "[1]"))
        assertTrue(DurableFile.write(f, "[1,2]"))
        assertEquals("[1,2]", f.readText())
        assertFalse(File(f.path + ".tmp").exists())
    }
}
