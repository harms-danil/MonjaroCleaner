package app.mcleaner.core.update

import app.mcleaner.core.diag.FolderTestRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsBackupExtrasTest {
    private val base = BackupData(whitelist = setOf("a.b"), frozen = emptySet(), autoBoost = false, stopGoogle = false)
    private val rec = FolderTestRecord("com.x", "/sdcard/com.x", "/sdcard/com.x.mcleaner-bak-20261208-214000", 1_000L)

    @Test
    fun `language, theme and folder tests survive a round trip`() {
        val d = base.copy(language = "EN", theme = "DARK", folderTests = listOf(rec))
        assertEquals(d, SettingsBackup.decode(SettingsBackup.encode(d)))
    }

    @Test
    fun `older files read without language, theme and folder tests`() {
        val d = SettingsBackup.decode("""{"format":1,"whitelist":["a.b"]}""")!!
        assertNull(d.language)
        assertNull(d.theme)
        assertEquals(emptyList<FolderTestRecord>(), d.folderTests)
    }

    @Test
    fun `unknown language or theme and foreign folder paths are dropped`() {
        val text = """{"format":1,"whitelist":[],"language":"XX","theme":"PINK",
            "folderTests":[{"package":"com.x","original":"/data/data/com.x","backup":"/data/data/com.x.mcleaner-bak-20261208-214000","startedAt":1},
                           {"package":"com.x","original":"/sdcard/com.x","backup":"/sdcard/com.x.mcleaner-bak-20261208-214000","startedAt":1000}]}"""
        val d = SettingsBackup.decode(text)!!
        assertNull(d.language)
        assertNull(d.theme)
        assertEquals(listOf(rec), d.folderTests)
    }
}
