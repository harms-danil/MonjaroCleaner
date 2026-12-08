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
}
