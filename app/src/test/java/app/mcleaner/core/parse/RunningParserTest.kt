package app.mcleaner.core.parse

import org.junit.Assert.assertEquals
import org.junit.Test

class RunningParserTest {
    @Test
    fun `ps names become installed packages, sub-processes count for their app`() {
        val out = """
            NAME
            init
            [kthreadd]
            system_server
            com.android.systemui
            ru.yandex.yandexnavi
            ru.yandex.yandexnavi:metrica
            app.mcleaner:shell
            com.shihab.diplay
            /system/bin/surfaceflinger
        """.trimIndent()
        val installed = setOf("com.android.systemui", "ru.yandex.yandexnavi", "app.mcleaner", "com.shihab.diplay", "ru.yandex.music", "android")
        assertEquals(
            setOf("com.android.systemui", "ru.yandex.yandexnavi", "app.mcleaner", "com.shihab.diplay", "android"),
            RunningParser.packages(out, installed),
        )
    }

    @Test
    fun `empty or failed output gives nothing`() {
        assertEquals(emptySet<String>(), RunningParser.packages("", setOf("a.b")))
    }
}
