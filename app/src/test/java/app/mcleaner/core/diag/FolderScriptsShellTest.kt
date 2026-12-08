package app.mcleaner.core.diag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The folder-test scripts run in a real `sh` on temporary folders. Only two things are swapped for the host:
 * the storage root that STORAGE_CHECK looks at, and `stat -c` (GNU/toybox) for `stat -f` on macOS.
 */
class FolderScriptsShellTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var root: File
    private lateinit var o: File
    private lateinit var b: File
    private lateinit var n: File

    @Before
    fun setUp() {
        root = tmp.root
        File(root, "Android").mkdirs()
        o = File(root, "com.foo").apply { mkdirs() }
        File(o, "settings.txt").writeText("original")
        b = File(root, "com.foo.mcleaner-bak-20261208-214000")
        n = File(root, "com.foo.mcleaner-new-20261208-220000")
    }

    private val mac = System.getProperty("os.name").lowercase().contains("mac")

    private fun run(script: String): String {
        val s = script.replace("/sdcard/Android", File(root, "Android").path).let { if (mac) it.replace("stat -c %i", "stat -f %i") else it }
        val p = ProcessBuilder("sh", "-c", s).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        return out.trim()
    }

    private fun start() = run(FolderTest.startScript(o.path, b.path))
    private fun restore() = run(FolderTest.restoreScript(o.path, b.path, n.path))

    @Test
    fun `start then restore brings the very same folder back`() {
        assertEquals("OK", start())
        assertFalse(o.exists())
        assertEquals("original", File(b, "settings.txt").readText())
        assertEquals("OK", restore())
        assertEquals("original", File(o, "settings.txt").readText())
        assertFalse(b.exists())
    }

    @Test
    fun `a subfolder named like the package stays inside the original`() {
        File(o, "com.foo").mkdirs()
        File(o, "com.foo/key.dat").writeText("key")
        assertEquals("OK", start())
        assertEquals("key", File(b, "com.foo/key.dat").readText())
        assertFalse(o.exists())
        assertEquals("OK", restore())
        assertEquals("key", File(o, "com.foo/key.dat").readText())
        assertFalse(n.exists())
    }

    @Test
    fun `a folder the app recreated is moved aside, never over the original`() {
        start()
        o.mkdirs()
        File(o, "fresh.txt").writeText("new")
        assertEquals("OK", restore())
        assertEquals("original", File(o, "settings.txt").readText())
        assertEquals("new", File(n, "fresh.txt").readText())
    }

    @Test
    fun `restore without a copy changes nothing and says where the copy is`() {
        assertEquals("NOBACKUP", restore())
        assertTrue(File(o, "settings.txt").exists())
        // A copy that ended up inside the app folder (a failed move back) is reported, not ignored.
        File(o, b.name).mkdirs()
        assertEquals("NESTED", restore())
        assertTrue(File(o, b.name).exists())
    }

    @Test
    fun `start refuses an existing backup name and a missing folder`() {
        b.mkdirs()
        assertEquals("EXISTS", start())
        assertTrue(o.exists())
        b.delete()
        o.deleteRecursively()
        assertEquals("MISSING", start())
    }

    @Test
    fun `nothing happens while storage is not mounted`() {
        File(root, "Android").delete()
        assertEquals("NOSTORAGE", start())
        assertEquals("NOSTORAGE", restore())
        assertTrue(o.exists())
    }

    @Test
    fun `probe and the forget check tell the states apart`() {
        assertEquals("ABSENT", run(FolderTest.probeScript(o.path, b.path)))
        assertEquals("GONE", run(FolderTest.copyGoneScript(o.path, b.path)))
        start()
        assertEquals("PRESENT", run(FolderTest.probeScript(o.path, b.path)))
        assertEquals("FOUND", run(FolderTest.copyGoneScript(o.path, b.path)))
        assertEquals("PRESENT", run(FolderTest.whereIsCopyScript(o.path, b.path)))
        o.mkdirs()
        assertEquals("UNKNOWN", run(FolderTest.probeScript(o.path, b.path)))
        b.renameTo(File(o, b.name))
        assertEquals("NESTED", run(FolderTest.whereIsCopyScript(o.path, b.path)))
        assertTrue(File(o, b.name).deleteRecursively())
        assertEquals("GONE", run(FolderTest.whereIsCopyScript(o.path, b.path)))
    }

    @Test
    fun `a file at the backup path is not a copy, so the test can be forgotten`() {
        assertTrue(o.deleteRecursively())
        b.writeText("not a folder")
        assertEquals("NOBACKUP", restore())
        assertEquals("GONE", run(FolderTest.whereIsCopyScript(o.path, b.path)))
        assertEquals("GONE", run(FolderTest.copyGoneScript(o.path, b.path)))
        assertTrue(b.isFile)
    }

    /** Writes the scripts for /sdcard/com.foo into $DUMP_FOLDER_SCRIPTS, to run them on a device by hand. */
    @Test
    fun `dump scripts for a device run`() {
        val dir = System.getenv("DUMP_FOLDER_SCRIPTS") ?: return
        val o = "/sdcard/com.foo"
        val b = "/sdcard/com.foo.mcleaner-bak-20261208-214000"
        File(dir).mkdirs()
        File(dir, "start.sh").writeText(FolderTest.startScript(o, b))
        File(dir, "restore.sh").writeText(FolderTest.restoreScript(o, b, "/sdcard/com.foo.mcleaner-new-20261208-220000"))
        File(dir, "probe.sh").writeText(FolderTest.probeScript(o, b))
        File(dir, "gone.sh").writeText(FolderTest.copyGoneScript(o, b))
    }
}
