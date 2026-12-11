package app.mcleaner.core.maintenance

import org.junit.Assert.assertEquals
import org.junit.Test

class CompileFailuresTest {
    @Test
    fun `encode and decode keep package and install time`() {
        val m = mapOf("com.tencent.mm" to 1700000000000L, "a.b" to 5L)
        assertEquals(m, CompileFailures.decode(CompileFailures.encode(m)))
    }

    @Test
    fun `broken entries are ignored`() {
        assertEquals(mapOf("a.b" to 5L), CompileFailures.decode(setOf("a.b|5", "junk", "c.d|x", "|7")))
    }

    @Test
    fun `a failure is skipped only while the app is not updated`() {
        val failures = mapOf("com.tencent.mm" to 100L, "gone.app" to 1L, "updated.app" to 2L)
        val installed = mapOf("com.tencent.mm" to 100L, "updated.app" to 3L)
        assertEquals(setOf("com.tencent.mm"), CompileFailures.skipped(failures, installed::get))
    }

    @Test
    fun `failed runs are remembered, successful ones forgotten`() {
        val before = mapOf("ok.now" to 1L, "other" to 9L)
        val installed = mapOf("ok.now" to 1L, "com.tencent.mm" to 100L, "other" to 9L)
        val after = CompileFailures.update(before, mapOf("ok.now" to true, "com.tencent.mm" to false), installed::get)
        assertEquals(mapOf("com.tencent.mm" to 100L, "other" to 9L), after)
    }

    @Test
    fun `entries of updated or removed apps are dropped`() {
        val before = mapOf("updated.app" to 2L, "gone.app" to 1L)
        val installed = mapOf("updated.app" to 3L)
        assertEquals(emptyMap<String, Long>(), CompileFailures.update(before, emptyMap(), installed::get))
    }

    /** Only Android's own refusal is remembered: a dead Shizuku or a timeout must not hide apps from the plan. */
    @Test
    fun `only a real refusal counts`() {
        assertEquals(true, CompileFailures.isRefusal(1, "Failure: package com.tencent.mm could not be compiled\n"))
        assertEquals(false, CompileFailures.isRefusal(-1, "Shizuku недоступен"))
        assertEquals(false, CompileFailures.isRefusal(124, "timeout"))
        assertEquals(false, CompileFailures.isRefusal(0, "Success"))
    }
}
