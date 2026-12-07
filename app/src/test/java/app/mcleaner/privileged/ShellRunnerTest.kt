package app.mcleaner.privileged

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellRunnerTest {
    @Test
    fun returnsExitCodeAndOutput() {
        assertEquals(3 to "hi\n", ShellRunner.run("echo hi; exit 3", timeoutMs = 5_000, maxChars = 1_000))
    }

    @Test
    fun hangingCommand_timesOut() {
        val start = System.currentTimeMillis()
        val (code, _) = ShellRunner.run("sleep 20", timeoutMs = 500, maxChars = 1_000)
        assertEquals(ShellRunner.TIMEOUT, code)
        assertTrue("took ${System.currentTimeMillis() - start} ms", System.currentTimeMillis() - start < 5_000)
    }

    @Test
    fun hugeOutput_rejectedNotTruncated() {
        val (code, out) = ShellRunner.run("yes x | head -c 50000", timeoutMs = 5_000, maxChars = 1_000)
        assertEquals(ShellRunner.TOO_LARGE, code)
        assertTrue(out.length < 1_000)
    }

    @Test
    fun timeout_killsChildProcessesToo() {
        val marker = "sleep 31.${100 + (System.nanoTime() % 800)}" // unique: an earlier run's leftover would not count
        val (code, _) = ShellRunner.run("$marker | cat", timeoutMs = 500, maxChars = 1_000)
        assertEquals(ShellRunner.TIMEOUT, code)
        Thread.sleep(300)
        val left = ProcessBuilder("pgrep", "-f", marker).start().inputStream.bufferedReader().readText().trim()
        assertEquals("", left)
    }

    @Test
    fun stdinIsClosed_soCommandsReadingItDoNotHang() {
        assertEquals(0 to "ok\n", ShellRunner.run("cat; echo ok", timeoutMs = 3_000, maxChars = 1_000))
    }

    @Test
    fun syntaxError_keepsItsFirstLine() {
        val (code, out) = ShellRunner.run("if then fi", timeoutMs = 3_000, maxChars = 1_000)
        assertTrue(code != 0)
        assertTrue("got: $out", out.contains("syntax", ignoreCase = true) || out.contains("unexpected", ignoreCase = true))
    }

    @Test
    fun timeout_afterHugeFirstChunk_stillKillsChildren() {
        val marker = "sleep 32.${100 + (System.nanoTime() % 800)}"
        val (code, _) = ShellRunner.run("yes x | head -c 20000; $marker | cat", timeoutMs = 700, maxChars = 1_000)
        assertEquals(ShellRunner.TIMEOUT, code)
        Thread.sleep(300)
        val left = ProcessBuilder("pgrep", "-f", marker).start().inputStream.bufferedReader().readText().trim()
        assertEquals("", left)
    }
}
