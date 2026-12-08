package app.mcleaner.core.diag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTestTest {
    private val rec = FolderTestRecord("com.x", "/sdcard/com.x", "/sdcard/com.x.mcleaner-bak-20261208-214000", 1_000L)

    @Test
    fun `backup and new names carry the time, so a name is never reused`() {
        assertEquals("/sdcard/com.x.mcleaner-bak-20261208-214000", FolderTest.backupPath("/sdcard/com.x", "20261208-214000"))
        assertEquals("/sdcard/com.x.mcleaner-new-20261208-220000", FolderTest.newPath("/sdcard/com.x", "20261208-220000"))
    }

    @Test
    fun `record survives a round trip`() {
        assertEquals(rec, FolderTestRecord.decode(rec.encode()))
        val restored = rec.copy(fromBackup = true)
        assertEquals(restored, FolderTestRecord.decode(restored.encode()))
    }

    @Test
    fun `only folders on shared storage with a matching backup name are accepted`() {
        assertTrue(FolderTest.valid(rec))
        assertTrue(FolderTest.valid(rec.copy(original = "/sdcard/Android/data/com.x", backup = "/sdcard/Android/data/com.x.mcleaner-bak-20261208-214000")))
        assertFalse(FolderTest.valid(rec.copy(original = "/data/data/com.x", backup = "/data/data/com.x.mcleaner-bak-20261208-214000")))
        assertFalse(FolderTest.valid(rec.copy(backup = "/sdcard/other")))
        assertFalse(FolderTest.valid(rec.copy(original = "/sdcard/../system", backup = "/sdcard/../system.mcleaner-bak-20261208-214000")))
        assertFalse(FolderTest.valid(rec.copy(original = "/sdcard")))
        assertFalse(FolderTest.valid(rec.copy(original = "/sdcard/DCIM", backup = "/sdcard/DCIM.mcleaner-bak-20261208-214000")))
        assertTrue(FolderTest.valid(rec.copy(original = "/storage/emulated/0/com.x", backup = "/storage/emulated/0/com.x.mcleaner-bak-20261208-214000")))
        assertNull(FolderTestRecord.decode("garbage"))
    }

    @Test
    fun `outcome is read from the last line`() {
        assertEquals(FolderTest.Outcome.OK, FolderTest.outcome("moving\nOK\n"))
        assertEquals(FolderTest.Outcome.EXISTS, FolderTest.outcome("EXISTS"))
        assertEquals(FolderTest.Outcome.FAILED, FolderTest.outcome("mv: Permission denied"))
    }

}

class FolderTestNewFoldersTest {
    @Test
    fun `only this app's recreated folders may be deleted`() {
        assertTrue(FolderTest.isNewFolder("com.x", "/sdcard/com.x.mcleaner-new-20261208-220000"))
        assertTrue(FolderTest.isNewFolder("com.x", "/sdcard/Android/data/com.x.mcleaner-new-20261208-220000"))
        assertFalse(FolderTest.isNewFolder("com.x", "/sdcard/com.x.mcleaner-bak-20261208-220000"))
        assertFalse(FolderTest.isNewFolder("com.x", "/sdcard/com.x"))
        assertFalse(FolderTest.isNewFolder("com.x", "/sdcard/com.y.mcleaner-new-20261208-220000"))
        assertFalse(FolderTest.isNewFolder("com.x", "/sdcard/com.x.mcleaner-new-20261208-220000/../DCIM"))
    }

    @Test
    fun `leftovers are listed by pattern and parsed strictly`() {
        assertTrue("/sdcard/'com.x'.mcleaner-new-*" in FolderTest.leftoversScript("com.x"))
        assertEquals(
            listOf("/sdcard/com.x.mcleaner-new-20261208-220000"),
            FolderTest.parseLeftovers("com.x", "/sdcard/com.x.mcleaner-new-20261208-220000\n/sdcard/com.x.mcleaner-new-*\n/sdcard/evil\n"),
        )
    }
}
