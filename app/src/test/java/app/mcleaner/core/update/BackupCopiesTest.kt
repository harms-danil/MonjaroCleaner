package app.mcleaner.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupCopiesTest {
    @Test
    fun `a copy is named by its day`() {
        assertEquals("settings-20261208.json", BackupCopies.name("20261208"))
        assertEquals("20261208", BackupCopies.dayOf("settings-20261208.json"))
        assertNull(BackupCopies.dayOf("settings-2026120.json"))
        assertNull(BackupCopies.dayOf("settings.json"))
        assertNull(BackupCopies.dayOf("settings-20261208.json.tmp"))
    }

    @Test
    fun `days are shown as dd_MM_yyyy`() {
        assertEquals("08.12.2026", BackupCopies.label("20261208"))
    }

    @Test
    fun `only the ten newest copies are kept, other files are left alone`() {
        val names = (1..12).map { BackupCopies.name("202612%02d".format(it)) } + "notes.txt"
        assertEquals(listOf("settings-20261201.json", "settings-20261202.json"), BackupCopies.toPrune(names))
        assertEquals(emptyList<String>(), BackupCopies.toPrune(names.take(10)))
    }

    @Test
    fun `newest first`() {
        assertEquals(listOf("settings-20261208.json", "settings-20261101.json"), BackupCopies.newestFirst(listOf("settings-20261101.json", "x", "settings-20261208.json")))
    }

    @Test
    fun `no dated copy while the head unit clock is not set yet`() {
        assertEquals(false, BackupCopies.plausibleDay("19700101"))
        assertEquals(false, BackupCopies.plausibleDay("20160101"))
        assertEquals(true, BackupCopies.plausibleDay("20261208"))
    }
}
