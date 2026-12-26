package app.mcleaner.core.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmapsRollupParserTest {
    // Shape of the car's output 2026-12-26 (kernel 4.14): ps first, then grep -H over every process.
    private val out = """
        1 init
        394 logd
        3857 com.logstas.myregion
        17193 app.mcleaner
        17420 app.mcleaner:root
        5000 com.google.android.gms.persistent
        2 kthreadd
        ##rollup
        /proc/1/smaps_rollup:Pss:                2211 kB
        /proc/1/smaps_rollup:SwapPss:            1172 kB
        /proc/3857/smaps_rollup:Pss:              177748 kB
        /proc/3857/smaps_rollup:SwapPss:           71222 kB
        /proc/17193/smaps_rollup:Pss:              38946 kB
        /proc/17193/smaps_rollup:SwapPss:             10 kB
        /proc/17420/smaps_rollup:Pss:              12458 kB
        /proc/17420/smaps_rollup:SwapPss:              0 kB
        /proc/5000/smaps_rollup:Pss:               20000 kB
        /proc/5000/smaps_rollup:SwapPss:             500 kB
        /proc/9999/smaps_rollup:Pss:                 100 kB
        end
    """.trimIndent()

    private val known = setOf("com.logstas.myregion", "app.mcleaner", "com.google.android.gms")

    @Test
    fun `Pss and SwapPss of every process are added up by package`() {
        val m = SmapsRollupParser.parse(out, known)!!
        // dumpsys meminfo said 248,827K TOTAL for GMC at that moment.
        assertEquals(248_970L, m["com.logstas.myregion"])
        // The app's own processes count together, as dumpsys meminfo's per-package figures do.
        assertEquals(38_946L + 10 + 12_458, m["app.mcleaner"])
        assertEquals(20_500L, m["com.google.android.gms"])
        // A pid that ended between ps and grep has no name: left out.
        assertEquals(setOf("init", "com.logstas.myregion", "app.mcleaner", "com.google.android.gms"), m.keys)
    }

    @Test
    fun `no smaps_rollup in the kernel, or no root to read it - null, so dumpsys meminfo is asked`() {
        assertNull(SmapsRollupParser.parse("1 init\n##rollup\nend"))
    }

    @Test
    fun `cut short - null`() {
        assertNull(SmapsRollupParser.parse(out.removeSuffix("end")))
        assertNull(SmapsRollupParser.parse("1 init\n394 logd"))
        assertNull(SmapsRollupParser.parse(""))
    }
}
