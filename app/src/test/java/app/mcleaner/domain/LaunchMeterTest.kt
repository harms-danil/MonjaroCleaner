package app.mcleaner.domain

import app.mcleaner.core.model.ShellResult
import app.mcleaner.privileged.Privileged
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchMeterTest {
    /** An app that opens in [times] ms per start and closes only when `am kill` comes [killsNeeded] times. */
    private class FakeShell(private val times: List<Int>, private val killsNeeded: Int, running: Boolean = false) : Privileged {
        var running = running
        var starts = 0
        private var kills = 0
        val calls = mutableListOf<String>()
        override val isAvailable = true
        override suspend fun deleteCache(packageName: String, userId: Int) = false
        override suspend fun exec(command: String): ShellResult {
            calls += command
            return when {
                command.startsWith("ps -A") -> ShellResult(if (running) 0 else 1, if (running) "4338" else "")
                command.startsWith("am start -W") -> {
                    running = true
                    kills = 0
                    val t = times[starts++ % times.size]
                    ShellResult(0, "Status: ok\nActivity: a/.B\nThisTime: $t\nTotalTime: $t\nWaitTime: ${t + 20}\nComplete")
                }
                command.startsWith("am kill") -> {
                    if (++kills >= killsNeeded) running = false
                    ShellResult(0, "")
                }
                else -> ShellResult(0, "")
            }
        }
    }

    @Test
    fun `warm-up start is dropped, the median of the rest is kept`() = runTest {
        val shell = FakeShell(listOf(2000, 700, 500, 600), killsNeeded = 1)
        val r = LaunchMeter(shell) {}.measure("com.shihab.diplay", "com.shihab.diplay/.Main")
        assertEquals(LaunchResult.Measured(600), r)
        assertEquals(4, shell.starts)
        assertTrue("never force-stop", shell.calls.none { "force-stop" in it })
    }

    /** The first `am kill` may come while the app is still on screen: it must be sent again. */
    @Test
    fun `kill is repeated until the app is gone`() = runTest {
        val shell = FakeShell(listOf(800, 700, 650, 600), killsNeeded = 2)
        assertEquals(LaunchResult.Measured(650), LaunchMeter(shell) {}.measure("com.shihab.diplay", "com.shihab.diplay/.Main"))
    }

    @Test
    fun `an app running now is not touched`() = runTest {
        val shell = FakeShell(listOf(500), killsNeeded = 1, running = true)
        assertTrue(LaunchMeter(shell) {}.measure("ru.yandex.music", "ru.yandex.music/.Main") is LaunchResult.Skipped)
        assertEquals(0, shell.starts)
    }

    @Test
    fun `an app that never closes is given up on`() = runTest {
        val shell = FakeShell(listOf(500), killsNeeded = Int.MAX_VALUE)
        assertTrue(LaunchMeter(shell) {}.measure("x.y", "x.y/.Main") is LaunchResult.Skipped)
        assertEquals(1, shell.starts)
    }

    /** A messenger's push process alone still means the app is running: it is not started over it nor killed. */
    @Test
    fun `any process of the app counts as running`() {
        val pattern = Regex(LaunchMeter.processPattern("ru.yandex.music"))
        assertTrue(pattern.matches("ru.yandex.music"))
        assertTrue(pattern.matches("ru.yandex.music:push"))
        assertTrue(!pattern.matches("ru.yandex.musicx"))
        assertTrue(!pattern.matches("ruXyandex.music"))
    }
}
