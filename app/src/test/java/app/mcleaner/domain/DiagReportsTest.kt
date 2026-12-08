package app.mcleaner.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiagReportsTest {
    @Test
    fun `a report name gives the package and the time`() {
        val r = DiagReports.parse("com.android.settings-20261208-234602.txt")!!
        assertEquals("com.android.settings", r.packageName)
        assertEquals("08.12.2026 23:46", r.time)
        assertEquals("20261208-234602", r.stamp)
    }

    @Test
    fun `other files are not reports`() {
        assertNull(DiagReports.parse("notes.txt"))
        assertNull(DiagReports.parse("com.foo-20261208.txt"))
        assertNull(DiagReports.parse("com.foo-20261208-234602.log"))
        assertNull(DiagReports.parse("-20261208-234602.txt"))
    }

    @Test
    fun `newest reports come first, at most the limit`() {
        val names = listOf(
            "com.a-20261201-100000.txt", "com.b-20261208-090000.txt", "junk.txt", "com.c-20261205-120000.txt",
        )
        assertEquals(listOf("com.b", "com.c"), DiagReports.newest(names, 2).map { it.packageName })
    }

    private val many = listOf(
        "com.foo-20261201-100000.txt", "com.foo-20261202-100000.txt", "com.foo-20261203-100000.txt",
        "com.foo-20261204-100000.txt", "com.foo-20261205-100000.txt", "com.foo-20261206-100000.txt",
        "com.foo-20261207-100000.txt", "com.foo.bar-20261201-100000.txt", "notes.txt",
    )

    @Test
    fun `an app's reports are its own, newest first`() {
        assertEquals(
            listOf("com.foo-20261207-100000.txt", "com.foo-20261206-100000.txt"),
            DiagReports.forApp(many, "com.foo", 2).map { it.fileName },
        )
        assertEquals(listOf("com.foo.bar-20261201-100000.txt"), DiagReports.forApp(many, "com.foo.bar", 5).map { it.fileName })
    }

    @Test
    fun `only an app's reports beyond the newest five are pruned`() {
        assertEquals(
            listOf("com.foo-20261202-100000.txt", "com.foo-20261201-100000.txt"),
            DiagReports.toPrune(many, "com.foo"),
        )
        assertEquals(emptyList<String>(), DiagReports.toPrune(many, "com.foo.bar"))
        assertEquals(emptyList<String>(), DiagReports.toPrune(many, "notes"))
    }
    @Test
    fun `the report just written stays even when the clock went back`() {
        val written = "com.foo-20250101-000000.txt"
        val pruned = DiagReports.toPrune(many + written, "com.foo", keep = 5, written = written)
        assertEquals(false, written in pruned)
        assertEquals(3, pruned.size)
    }
}
