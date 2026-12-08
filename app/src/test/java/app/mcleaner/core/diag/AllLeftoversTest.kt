package app.mcleaner.core.diag

import org.junit.Assert.assertEquals
import org.junit.Test

class AllLeftoversTest {
    @Test
    fun `leftovers of every app are found with their package`() {
        val out = """
            /sdcard/com.foo.mcleaner-new-20261208-220000
            /sdcard/Android/data/com.bar.baz.mcleaner-new-20261207-101010
        """.trimIndent()
        assertEquals(
            listOf(
                FolderTest.Leftover("com.bar.baz", "/sdcard/Android/data/com.bar.baz.mcleaner-new-20261207-101010"),
                FolderTest.Leftover("com.foo", "/sdcard/com.foo.mcleaner-new-20261208-220000"),
            ),
            FolderTest.parseAllLeftovers(out),
        )
    }

    @Test
    fun `anything that is not a moved-aside app folder is ignored`() {
        val out = """
            /sdcard/*.mcleaner-new-*
            /sdcard/Android/data/*.mcleaner-new-*
            /sdcard/com.foo.mcleaner-bak-20261208-220000
            /sdcard/com.foo.mcleaner-new-2026
            /sdcard/Music/com.foo.mcleaner-new-20261208-220000
            /sdcard/../com.foo.mcleaner-new-20261208-220000
            /sdcard/nodots.mcleaner-new-20261208-220000
            /sdcard/com.foo.mcleaner-new-20261208-220000/x
        """.trimIndent()
        assertEquals(emptyList<FolderTest.Leftover>(), FolderTest.parseAllLeftovers(out))
    }

    @Test
    fun `the script looks only in the two places tests use`() {
        val s = FolderTest.allLeftoversScript()
        assertEquals(true, s.contains("/sdcard/*.mcleaner-new-*") && s.contains("/sdcard/Android/data/*.mcleaner-new-*"))
    }
}
