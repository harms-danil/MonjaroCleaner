package app.mcleaner.core.autostart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutostartHistoryTest {
    private fun rec(boot: Int?, uptime: Long = 120_000, reasons: Map<String, StartReason> = mapOf("a.b" to StartReason.Self)) =
        BootRecord(boot = boot, uptimeMs = uptime, wallMs = 1_000L, selfTrigger = "BOOT_COMPLETED", coversBoot = true, reasons = reasons)

    @Test
    fun `round trip keeps every kind of reason`() {
        val reasons = mapOf(
            "a" to StartReason.Self, "b" to StartReason.User, "c" to StartReason.Service, "d" to StartReason.NotStarted,
            "e" to StartReason.Unknown, "f" to StartReason.OpenedBy("plus.monjaro"), "g" to StartReason.OpenedBy(null),
        )
        val list = listOf(rec(9, reasons = reasons), rec(null).copy(selfTrigger = null, coversBoot = false))
        assertEquals(list, AutostartHistory.decode(AutostartHistory.encode(list)))
        assertEquals(emptyList<BootRecord>(), AutostartHistory.decode("junk"))
    }

    @Test
    fun `a newer snapshot of the same boot replaces the older one, newest boot first, ten kept`() {
        var list = emptyList<BootRecord>()
        for (b in 1..12) list = AutostartHistory.put(list, rec(b))
        assertEquals((12 downTo 3).toList(), list.map { it.boot })
        list = AutostartHistory.put(list, rec(12, uptime = 300_000))
        assertEquals(10, list.size)
        assertEquals(300_000L, list.first().uptimeMs)
    }

    @Test
    fun `a snapshot that no longer covers the boot does not overwrite one that did`() {
        val good = rec(5)
        val late = rec(5, uptime = 900_000).copy(coversBoot = false, reasons = mapOf("a.b" to StartReason.Unknown))
        assertEquals(listOf(good), AutostartHistory.put(listOf(good), late))
    }

    @Test
    fun `record of the current boot`() {
        val list = listOf(rec(7), rec(6))
        assertEquals(7, AutostartHistory.forBoot(list, 7)?.boot)
        assertNull(AutostartHistory.forBoot(list, 8))
        assertNull(AutostartHistory.forBoot(list, null))
    }

    @Test
    fun `summary counts how apps started`() {
        val r = rec(3, reasons = mapOf("a" to StartReason.Self, "b" to StartReason.Self, "c" to StartReason.OpenedBy("plus.monjaro"), "d" to StartReason.NotStarted))
        assertEquals(mapOf("self" to 2, "opened:plus.monjaro" to 1, "not started" to 1), AutostartHistory.counts(r))
    }

    @Test
    fun `one broken record does not lose the others`() {
        val good = AutostartHistory.encode(listOf(rec(7)))
        val mixed = good.removeSuffix("]") + """,{"boot":8}]"""
        assertEquals(listOf(rec(7)), AutostartHistory.decode(mixed))
    }

    @Test
    fun `without a boot number, a later snapshot of the same boot replaces it, a new boot is kept apart`() {
        val a = rec(null, uptime = 100_000)
        // Same boot: wall clock moved on by exactly the uptime that passed.
        val later = rec(null, uptime = 200_000).copy(wallMs = 101_000L)
        assertEquals(listOf(later), AutostartHistory.put(listOf(a), later))
        // Uptime went down: the unit was restarted, so this is another boot.
        val next = rec(null, uptime = 50_000).copy(wallMs = 9_000L)
        assertEquals(listOf(next, a), AutostartHistory.put(listOf(a), next))
    }

    @Test
    fun `without a boot number, a next boot snapshotted a bit later is still another boot`() {
        val a = rec(null, uptime = 120_000).copy(wallMs = 1_000_000L)
        // An hour later, the next boot's snapshot came at 125 s uptime: more uptime, but a different start time.
        val next = rec(null, uptime = 125_000).copy(wallMs = 4_600_000L)
        assertEquals(listOf(next, a), AutostartHistory.put(listOf(a), next))
    }
}
