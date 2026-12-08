package app.mcleaner.domain

import app.mcleaner.core.diag.FolderTestRecord
import app.mcleaner.core.model.ShellResult
import app.mcleaner.privileged.Privileged
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTestsTest {
    /** Answers each command by the first matching marker; records every command. */
    private class FakeShell(val answers: List<Pair<String, ShellResult>>) : Privileged {
        val commands = mutableListOf<String>()
        override val isAvailable = true
        override suspend fun exec(command: String): ShellResult {
            commands += command
            return answers.firstOrNull { it.first in command }?.second ?: ShellResult(-1, "")
        }
        override suspend fun deleteCache(packageName: String, userId: Int) = false
    }

    private val records = mutableListOf<FolderTestRecord>()
    private fun tests(shell: Privileged) = FolderTests(shell, { records.toList() }, { records += it }, { r -> records.removeAll { it.backup == r.backup } })

    private val rec = FolderTestRecord("com.x", "/sdcard/com.x", "/sdcard/com.x.mcleaner-bak-20261208-214000", 1L)

    @Test
    fun `a start that failed because Shizuku died keeps the record`() = runBlocking {
        // Both the move and the probe fail at the binder: nothing proves the folder was left in place.
        val r = tests(FakeShell(emptyList())).start("com.x", "/sdcard/com.x")
        assertFalse(r.ok)
        assertEquals(1, records.size)
    }

    @Test
    fun `a start whose probe proves the folder untouched drops the record`() = runBlocking {
        val shell = FakeShell(listOf("echo PRESENT" to ShellResult(0, "ABSENT"), "mv --" to ShellResult(5, "FAILED")))
        val r = tests(shell).start("com.x", "/sdcard/com.x")
        assertFalse(r.ok)
        assertTrue(records.isEmpty())
    }

    @Test
    fun `a start whose probe finds the copy counts as done`() = runBlocking {
        val shell = FakeShell(listOf("echo PRESENT" to ShellResult(0, "PRESENT"), "mv --" to ShellResult(-1, "")))
        assertTrue(tests(shell).start("com.x", "/sdcard/com.x").ok)
        assertEquals(1, records.size)
    }

    @Test
    fun `a missing copy on restore keeps the record until the user forgets it`() = runBlocking {
        records += rec
        val t = tests(FakeShell(listOf("NOBACKUP" to ShellResult(4, "NOBACKUP"), "echo GONE" to ShellResult(0, "GONE"))))
        val r = t.restore(rec)
        assertTrue(r.copyMissing)
        assertEquals(listOf(rec), records)
        assertTrue(t.forget(rec).ok)
        assertTrue(records.isEmpty())
    }

    @Test
    fun `restore keeps the record when storage is not mounted or the folder raced`() = runBlocking {
        records += rec
        assertFalse(tests(FakeShell(listOf("NOBACKUP" to ShellResult(7, "NOSTORAGE")))).restore(rec).ok)
        assertFalse(tests(FakeShell(listOf("NOBACKUP" to ShellResult(6, "RACE")))).restore(rec).ok)
        assertEquals(listOf(rec), records)
    }

    @Test
    fun `a finished restore drops the record`() = runBlocking {
        records += rec
        assertTrue(tests(FakeShell(listOf("NOBACKUP" to ShellResult(0, "OK")))).restore(rec).ok)
        assertTrue(records.isEmpty())
    }

    @Test
    fun `folder lookup tells no folder from a failed shell`() = runBlocking {
        val none = tests(FakeShell(listOf("FOUND" to ShellResult(0, "NONE")))).find("com.x")
        assertEquals(FolderTests.Lookup.None, none)
        assertEquals(FolderTests.Lookup.Failed, tests(FakeShell(emptyList())).find("com.x"))
        val found = tests(FakeShell(listOf("FOUND" to ShellResult(0, "16\n2\nFOUND")))).find("com.x")
        assertEquals(FolderTests.Lookup.Found(AppFolder("/sdcard/com.x", 16, 2)), found)
    }

    @Test
    fun `deleting refuses anything but this app's new folder`() = runBlocking {
        val shell = FakeShell(listOf("rm -r" to ShellResult(0, "DELETED")))
        assertFalse(tests(shell).deleteNew("com.x", "/sdcard/com.x.mcleaner-bak-20261208-214000").ok)
        assertTrue(shell.commands.isEmpty())
        assertTrue(tests(shell).deleteNew("com.x", "/sdcard/com.x.mcleaner-new-20261208-214000").ok)
        assertTrue(shell.commands.single().contains("rm -r -- '/sdcard/com.x.mcleaner-new-20261208-214000'"))
    }

    @Test
    fun `forget refuses while the copy is found again or the answer is unclear`() = runBlocking {
        records += rec
        assertFalse(tests(FakeShell(listOf("echo GONE" to ShellResult(0, "FOUND")))).forget(rec).ok)
        assertFalse(tests(FakeShell(emptyList())).forget(rec).ok)
        assertEquals(listOf(rec), records)
    }

    @Test
    fun `a start that raced and put the folder back drops the record`() = runBlocking {
        val r = tests(FakeShell(listOf("echo FAILED" to ShellResult(6, "RACE")))).start("com.x", "/sdcard/com.x")
        assertFalse(r.ok)
        assertTrue(records.isEmpty())
    }

    @Test
    fun `a copy nested in the app folder is reported and kept`() = runBlocking {
        records += rec
        val r = tests(FakeShell(listOf("NOBACKUP" to ShellResult(4, "NESTED")))).restore(rec)
        assertFalse(r.ok)
        assertFalse(r.copyMissing)
        assertTrue(r.message.contains("${rec.original}/com.x.mcleaner-bak-20261208-214000"))
        assertEquals(listOf(rec), records)
    }

    @Test
    fun `an exception in storage becomes a failed result, not a crash`() = runBlocking {
        val broken = FolderTests(FakeShell(emptyList()), { throw java.io.IOException("disk") }, {}, {})
        val r = broken.start("com.x", "/sdcard/com.x")
        assertFalse(r.ok)
        assertTrue(r.message.contains("disk"))
    }

    @Test
    fun `an unclear restore says where the copy really is`() = runBlocking {
        records += rec
        suspend fun after(state: String) = tests(FakeShell(listOf("NOBACKUP" to ShellResult(-1, ""), "echo GONE" to ShellResult(0, state)))).restore(rec)
        assertTrue(after("PRESENT").message.contains("Копия на месте"))
        assertTrue(after("NESTED").message.contains("внутри папки приложения"))
        assertTrue(after("GONE").message.contains("уже возвращена"))
        assertEquals(listOf(rec), records)
    }
}
