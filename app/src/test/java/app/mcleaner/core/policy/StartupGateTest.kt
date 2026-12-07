package app.mcleaner.core.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupGateTest {
    @Test
    fun `the first signal of a boot does the full start, later ones only keep the service`() {
        assertEquals(StartupGate.Action.FULL_START, StartupGate.action(bootCount = 42, lastStartedBoot = 41))
        assertEquals(StartupGate.Action.FULL_START, StartupGate.action(bootCount = 42, lastStartedBoot = null))
        assertEquals(StartupGate.Action.KEEP_RUNNING, StartupGate.action(bootCount = 42, lastStartedBoot = 42))
    }

    @Test
    fun `unknown boot count always does the full start (gates downstream keep it safe)`() {
        assertEquals(StartupGate.Action.FULL_START, StartupGate.action(bootCount = null, lastStartedBoot = 42))
    }

    @Test
    fun `missed start is reported when the user opens MCleaner minutes after boot and nothing started it`() {
        assertTrue(StartupGate.missedStart(bootCount = 42, lastStartedBoot = 41, uptimeMs = 4 * 60_000L, keepRunning = true))
        // Started on its own this boot.
        assertFalse(StartupGate.missedStart(bootCount = 42, lastStartedBoot = 42, uptimeMs = 4 * 60_000L, keepRunning = true))
        // Too early to judge: the boot broadcast may still be on its way.
        assertFalse(StartupGate.missedStart(bootCount = 42, lastStartedBoot = 41, uptimeMs = 60_000L, keepRunning = true))
        // The user does not want it to start with the unit.
        assertFalse(StartupGate.missedStart(bootCount = 42, lastStartedBoot = 41, uptimeMs = 4 * 60_000L, keepRunning = false))
        assertFalse(StartupGate.missedStart(bootCount = null, lastStartedBoot = 41, uptimeMs = 4 * 60_000L, keepRunning = true))
    }

    @Test
    fun `without BOOT_COUNT the kernel boot id tells boots apart`() {
        assertEquals(42, StartupGate.bootKey(42, "0f8fad5b-d9cb-469f-a165-70867728950e"))
        val a = StartupGate.bootKey(null, "0f8fad5b-d9cb-469f-a165-70867728950e\n")
        val b = StartupGate.bootKey(null, "7c9e6679-7425-40de-944b-e07fc1f90ae7")
        org.junit.Assert.assertNotNull(a)
        org.junit.Assert.assertTrue(a!! >= 0)
        org.junit.Assert.assertNotEquals(a, b)
        assertEquals(a, StartupGate.bootKey(null, "0f8fad5b-d9cb-469f-a165-70867728950e"))
        assertEquals(null, StartupGate.bootKey(null, ""))
        assertEquals(null, StartupGate.bootKey(null, null))
    }

    @Test
    fun `boot id keys are not shown as a boot number`() {
        assertEquals("12", StartupGate.shownBoot(12))
        assertEquals(null, StartupGate.shownBoot(StartupGate.bootKey(null, "0f8fad5b-d9cb-469f-a165-70867728950e")))
        assertEquals(null, StartupGate.shownBoot(null))
    }
}
