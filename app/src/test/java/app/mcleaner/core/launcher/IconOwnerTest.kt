package app.mcleaner.core.launcher

import app.mcleaner.core.launcher.IconOwner.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

class IconOwnerTest {
    private val installed = setOf("ru.yandex.music", "com.huawei.hwid")
    private fun kind(component: String?, inBase: Boolean, baseRead: Boolean, launchable: Boolean) =
        IconOwner.kind(component, inBase, baseRead, launchable) { it in installed }

    @Test
    fun `a launchable app is an app, whatever the base says`() {
        assertEquals(Kind.APP, kind("ru.yandex.music/ru.yandex.music.main.MainScreenActivity", true, true, true))
        // Installed after the window's last start: no row yet, found by its label.
        assertEquals(Kind.APP, kind(null, inBase = false, baseRead = true, launchable = true))
    }

    @Test
    fun `the base names an installed package without a launchable activity - kept with the package's icon`() {
        assertEquals(Kind.PACKAGE, kind("com.huawei.hwid/com.huawei.hwid.Main", true, true, false))
    }

    @Test
    fun `the base names a package that is gone - a leftover`() {
        assertEquals(Kind.LEFTOVER, kind("moe.shizuku.privileged.api/moe.shizuku.manager.MainActivity", true, true, false))
    }

    @Test
    fun `no row in the base and no launchable app - a leftover (Spotify, YouTube on the car 2026-12-26)`() {
        assertEquals(Kind.LEFTOVER, kind(null, inBase = false, baseRead = true, launchable = false))
    }

    @Test
    fun `without a base a title nothing knows is kept`() {
        assertEquals(Kind.UNKNOWN, kind(null, inBase = false, baseRead = false, launchable = false))
    }

    @Test
    fun `a row whose intent names no component is kept`() {
        assertEquals(Kind.UNKNOWN, kind(null, inBase = true, baseRead = true, launchable = false))
    }
}
