package app.mcleaner.core.maintenance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LaunchTimeTest {
    @Test
    fun `total time of a cold start`() {
        val out = """
            Starting: Intent { cmp=ru.yandex.music/.MainActivity }
            Status: ok
            Activity: ru.yandex.music/.MainActivity
            ThisTime: 812
            TotalTime: 845
            WaitTime: 870
            Complete
        """.trimIndent()
        assertEquals(845, LaunchTime.parse(out))
        assertEquals(845, LaunchTime.parse(out.replace("MainActivity", "ErrorReportActivity")))
    }

    /** Its process was closed, its task left in Recents: Android warns, yet starts the app anew and times it. */
    @Test
    fun `a closed app whose task stayed in Recents is a real start`() {
        val out = """
            Starting: Intent { act=android.intent.action.MAIN cat=[android.intent.category.LAUNCHER] flg=0x10200000 cmp=com.shihab.diplay/com.shilapi.xcertplay.DiPlayActivity }
            Warning: Activity not started, its current task has been brought to the front
            Status: ok
            Activity: com.shihab.diplay/com.shilapi.xcertplay.DiPlayActivity
            ThisTime: 603
            TotalTime: 603
            WaitTime: 623
            Complete
        """.trimIndent()
        assertEquals(603, LaunchTime.parse(out))
    }

    @Test
    fun `an app brought to the front with no time has nothing to measure`() {
        val out = """
            Starting: Intent { cmp=ru.yandex.music/.MainActivity }
            Warning: Activity not started, its current task has been brought to the front
            Status: ok
            Activity: ru.yandex.music/.MainActivity
            ThisTime: 0
            TotalTime: 0
            WaitTime: 12
            Complete
        """.trimIndent()
        assertNull(LaunchTime.parse(out))
    }

    @Test
    fun `errors and timeouts give no time`() {
        assertNull(LaunchTime.parse("Error: Activity class {a/.B} does not exist."))
        assertNull(LaunchTime.parse("Status: timeout\nTotalTime: 0\nComplete"))
        assertNull(LaunchTime.parse(""))
    }

    @Test
    fun `median of the runs`() {
        assertEquals(700, LaunchTime.median(listOf(900, 700, 650)))
        assertEquals(675, LaunchTime.median(listOf(700, 650)))
        assertNull(LaunchTime.median(emptyList()))
    }

    @Test
    fun `change in percent, faster is negative`() {
        assertEquals(-25, LaunchTime.changePercent(800, 600))
        assertEquals(10, LaunchTime.changePercent(500, 550))
        assertNull(LaunchTime.changePercent(0, 550))
    }
}
