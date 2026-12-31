package app.mcleaner.domain

import app.mcleaner.core.model.AppInfo
import app.mcleaner.core.model.ShellResult
import app.mcleaner.core.policy.BoostContext
import app.mcleaner.core.policy.StuckCaptures
import app.mcleaner.privileged.FakePrivileged
import app.mcleaner.privileged.Privileged
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoostUseCaseTest {
    private fun app(pkg: String, running: Boolean = true, system: Boolean = false) =
        AppInfo(pkg, pkg, isSystem = system, isRunning = running, pssKb = 100, cacheBytes = 10, isFrozen = false)

    private val ctx = BoostContext(
        whitelist = setOf("ru.yandex.yandexnavi"),
        stopGoogle = false,
        foregroundPackage = null,
        launcherPackage = null,
        imePackage = null,
        selfPackage = "app.mcleaner",
        busyPackages = emptySet(),
    )

    /**
     * Root with running captures. [stubborn] leave only when forced, [immortal] never.
     * [afterKill] changes the process list after each kill; null: the list can no longer be read.
     */
    private class CapturesRoot(
        ps: String,
        private val stubborn: Set<Int> = emptySet(),
        private val immortal: Set<Int> = emptySet(),
        private val fake: FakePrivileged = FakePrivileged(),
        private val afterKill: (List<String>) -> List<String>? = { it },
    ) : Privileged by fake {
        private var lines: List<String>? = ps.lines()
        val kills = mutableListOf<String>()

        override suspend fun exec(command: String): ShellResult {
            if (command == StuckCaptures.LIST_COMMAND) {
                return ShellResult(0, lines?.let { (listOf("1 0 99:00 init") + it).joinToString("\n") } ?: "")
            }
            if (!command.startsWith("kill ")) return fake.exec(command)
            kills += command
            val forced = command.startsWith("kill -9 ")
            val pids = command.removePrefix("kill -9 ").removePrefix("kill ").substringBefore(" 2>").split(' ').map { it.toInt() }
            lines = lines?.filter { l ->
                val pid = l.trim().substringBefore(' ').toInt()
                pid !in pids || pid in immortal || (!forced && pid in stubborn)
            }?.let(afterKill)
            return ShellResult(0, "")
        }
    }

    private fun capture(pid: Int, age: String, parent: Int = 900) = "$pid $parent $age tcpdump -i eth0 -w - udp"

    private val captures = listOf(capture(11, "01:00"), capture(12, "02:00"), capture(13, "03:00"), capture(14, "04:00")).joinToString("\n")

    private suspend fun removed(root: Privileged) = useCase(root, emptyList()).run().stuckCaptures

    @Test
    fun stuckCaptures_askedFirst_onlyStubbornForced() = runTest {
        val root = CapturesRoot(captures, stubborn = setOf(13))
        assertEquals(3, removed(root))
        assertEquals(listOf("kill 12 13 14 2>/dev/null; true", "kill -9 13 2>/dev/null; true"), root.kills)
    }

    /** As on the car: the capture leaves and its shell hangs. */
    @Test
    fun stuckCaptures_shellLeftBehind_isForced() = runTest {
        val ps = capture(11, "01:00") + "\n20 900 05:00 tmp-mksh -c /system/xbin/tcpdump -i eth0 -w - udp\n" + capture(21, "05:00", parent = 20)
        val root = CapturesRoot(ps, stubborn = setOf(20))
        assertEquals(1, removed(root))
        assertEquals(listOf("kill 21 20 2>/dev/null; true", "kill -9 20 2>/dev/null; true"), root.kills)
    }

    @Test
    fun stuckCaptures_leftoverSeenOnlyLater_isNotForced() = runTest {
        val root = CapturesRoot(captures, afterKill = { it + capture(30, "09:00") })
        assertEquals(3, removed(root))
        assertEquals(1, root.kills.size)
    }

    @Test
    fun stuckCaptures_survivorsAreNotCounted() = runTest {
        assertEquals(2, removed(CapturesRoot(captures, immortal = setOf(13))))
    }

    /** The one in use left meanwhile: the next one takes its place, stays and is not reported as removed. */
    @Test
    fun stuckCaptures_newestLeaves_nextOneStays() = runTest {
        val root = CapturesRoot(captures, stubborn = setOf(12), afterKill = { l -> l.filterNot { it.startsWith("11 ") } })
        assertEquals(2, removed(root))
        assertEquals(1, root.kills.size)
    }

    @Test
    fun stuckCaptures_rootLostMidway_nothingIsClaimed() = runTest {
        val root = CapturesRoot(captures, stubborn = setOf(13), afterKill = { null })
        assertEquals(0, removed(root))
        assertEquals(1, root.kills.size)
    }

    @Test
    fun oneCapture_nothingIsStopped() = runTest {
        val root = CapturesRoot(capture(14, "04:00"))
        assertEquals(0, removed(root))
        assertTrue(root.kills.isEmpty())
    }

    private fun useCase(
        fake: Privileged,
        apps: List<AppInfo>,
        freeRam: List<Long> = listOf(1000, 3000),
        cache: List<Long> = listOf(500, 100),
        killed: MutableList<String> = mutableListOf(),
        context: BoostContext = ctx,
        onKill: () -> Unit = {},
    ): BoostUseCase {
        val ram = ArrayDeque(freeRam)
        val caches = ArrayDeque(cache)
        return BoostUseCase(
            privileged = fake,
            loadApps = { apps },
            buildContext = { context },
            readFreeRamKb = { ram.removeFirstOrNull() ?: 0 },
            totalCacheBytes = { caches.removeFirstOrNull() ?: 0 },
            killBackground = { onKill(); killed += it },
            cacheCleaner = CacheCleaner(fake),
            currentUser = { 0 },
            delayMs = {},
        )
    }

    @Test
    fun fullMode_forceStopsCandidatesAndClearsCache() = runTest {
        val fake = FakePrivileged()
        val report = useCase(fake, listOf(app("ru.yandex.yandexnavi"), app("com.example.game"))).run()

        assertTrue("am force-stop 'com.example.game'" in fake.calls)
        assertTrue(fake.calls.none { "yandexnavi" in it })
        assertEquals(listOf("com.example.game" to 0), fake.deleteCacheCalls)
        assertEquals(BoostReport(fullMode = true, stopped = 1, failed = emptyList(), freedRamKb = 2000, freedCacheBytes = 400, protectionUnavailable = false, stoppedPackages = listOf("com.example.game")), report)
    }

    @Test
    fun fullMode_removesStoppedAppsFromRecents() = runTest {
        val fake = FakePrivileged()
        useCase(fake, listOf(app("ru.yandex.yandexnavi"), app("com.example.game"))).run()
        assertEquals(listOf("com.example.game"), fake.removedTasks)
    }

    @Test
    fun fullMode_gentlyTrimsKeptApps() {
        kotlinx.coroutines.test.runTest {
            val fake = FakePrivileged()
            val report = useCase(fake, listOf(app("ru.yandex.yandexnavi"), app("com.example.game")), context = ctx.copy(gentleTrim = true)).run()
            assertTrue("am send-trim-memory 'ru.yandex.yandexnavi' MODERATE" in fake.calls)
            assertTrue(fake.calls.none { "send-trim-memory 'com.example.game'" in it })
            assertEquals(1, report.trimmed)
        }
    }

    @Test
    fun shizukuDiesMidway_reportsFailures() = runTest {
        val fake = FakePrivileged(dieAfterCalls = 1)
        val apps = listOf(app("com.a"), app("com.b"), app("com.c"))
        val report = useCase(fake, apps).run()

        assertEquals(1, report.stopped)
        assertEquals(listOf("com.b", "com.c"), report.failed)
    }

    @Test
    fun basicMode_killsBlindCandidates_noShellCalls() = runTest {
        val fake = FakePrivileged(available = false)
        val killed = mutableListOf<String>()
        val apps = listOf(app("com.example.game", running = false), app("ru.yandex.yandexnavi", running = false), app("com.android.settings", system = true))
        val report = useCase(fake, apps, killed = killed).run()

        assertEquals(listOf("com.example.game"), killed)
        assertTrue(fake.calls.isEmpty())
        assertTrue(fake.deleteCacheCalls.isEmpty())
        assertFalse(report.fullMode)
        assertEquals(1, report.stopped)
    }

    @Test
    fun perPackageCacheUnsupported_noTrimAll() = runTest {
        val fake = FakePrivileged(deleteCacheResult = { false })
        val apps = (1..5).map { app("com.x$it", running = false) }
        useCase(fake, apps).run()

        assertTrue(fake.calls.none { it.startsWith("pm trim-caches") })
    }

    @Test
    fun busyProbeFailed_noForceStop_noCacheCleared() = runTest {
        val fake = FakePrivileged()
        val uc = BoostUseCase(
            privileged = fake,
            loadApps = { listOf(app("com.example.navitel"), app("com.example.game")) },
            buildContext = { ctx.copy(busyKnown = false) },
            readFreeRamKb = { 0 },
            totalCacheBytes = { 0 },
            killBackground = {},
            cacheCleaner = CacheCleaner(fake),
            currentUser = { 0 },
            delayMs = {},
        )
        val report = uc.run()

        assertTrue(fake.calls.none { it.startsWith("am force-stop") })
        // Unknown busy apps: a navigator in use could lose its map cache, so no cache is touched either.
        assertTrue(fake.deleteCacheCalls.isEmpty())
        assertTrue(fake.calls.none { "find " in it })
        assertEquals(0, report.stopped)
        assertTrue(report.protectionUnavailable)
    }

    @Test
    fun negativeDeltas_clampedToZero() = runTest {
        val report = useCase(FakePrivileged(), listOf(app("com.example.game")), freeRam = listOf(3000, 1000), cache = listOf(100, 500)).run()
        assertEquals(0L, report.freedRamKb)
        assertEquals(0L, report.freedCacheBytes)
    }

    @Test
    fun busyPackages_cacheNotCleared() = runTest {
        val fake = FakePrivileged()
        val apps = listOf(app("ru.paused.player", running = false), app("com.example.game", running = false))
        useCase(fake, apps, context = ctx.copy(busyPackages = setOf("ru.paused.player"))).run()

        assertEquals(listOf("com.example.game" to 0), fake.deleteCacheCalls)
    }

    @Test
    fun clearCacheFalse_noCacheTouched() = runTest {
        val fake = FakePrivileged(deleteCacheResult = { false })
        val apps = (1..5).map { app("com.x$it") }
        val report = useCase(fake, apps).run(clearCache = false)

        assertTrue(fake.deleteCacheCalls.isEmpty())
        assertTrue(fake.calls.all { it.startsWith("am force-stop ") || it == StuckCaptures.LIST_COMMAND })
        assertEquals(5, report.stopped)
    }

    @Test
    fun basicMode_killLoopOffCallerThread() = runTest {
        val caller = Thread.currentThread()
        val threads = mutableListOf<Thread>()
        useCase(FakePrivileged(available = false), listOf(app("com.example.game")), onKill = { threads += Thread.currentThread() }).run()

        assertEquals(1, threads.size)
        assertTrue(threads.single() !== caller)
    }
}
