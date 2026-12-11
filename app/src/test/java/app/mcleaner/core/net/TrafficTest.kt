package app.mcleaner.core.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class TrafficTest {
    // Output of Traffic.command on the emulator (uid today week month).
    private val out = "2000 0 0 84\n1000 8819 22893 31313\n10077 0 5522489 9023134\n-4 0 0 12990502\nbroken\n"

    @Test
    fun `parses awk totals`() {
        val t = Traffic.parse(out)
        assertEquals(4, t.size)
        assertEquals(TrafficTotals(1000, 8819, 22893, 31313), t[1])
    }

    @Test
    fun `rows for period drop zeros and sort`() = assertEquals(
        listOf(10077, 1000),
        Traffic.rows(Traffic.parse(out), TrafficPeriod.WEEK) { listOf("p$it") }.map { it.uid },
    )

    @Test
    fun `special uids get no packages and count as shared`() {
        val rows = Traffic.rows(Traffic.parse(out), TrafficPeriod.MONTH) { if (it == 10077) listOf("org.mozilla") else emptyList() }
        val removed = rows.first { it.uid == Traffic.UID_REMOVED }
        assertEquals(emptyList<String>(), removed.packages)
        assertTrue(removed.shared)
        assertEquals(listOf("org.mozilla"), rows.first { it.uid == 10077 }.packages)
    }

    @Test
    fun `since today is local midnight`() {
        val msk = TimeZone.getTimeZone("Europe/Moscow")
        val now = 1_796_990_400_000L // 2026-12-11 15:00 MSK
        val (today, week, month) = Traffic.sinceSec(now, msk)
        assertEquals(1_796_936_400L, today) // 2026-12-11 00:00 MSK
        assertEquals(now / 1000 - 7 * 86_400, week)
        assertEquals(now / 1000 - 30 * 86_400, month)
    }

    @Test
    fun `clock before buckets gives zeros`() =
        assertEquals(emptyList<TrafficRow>(), Traffic.rows(Traffic.parse("1000 0 0 0\n"), TrafficPeriod.TODAY) { emptyList() })

    @Test
    fun `command avoids next and match`() {
        val c = Traffic.command(1, 2, 3, 4)
        assertTrue("-v D=1 -v W=2 -v M=3 -v N=4" in c)
        // Android 9 awk crashes on `next` and on match() over netstats lines (checked on the emulator).
        assertTrue("next" !in c && "match(" !in c)
    }

    @Test
    fun `buckets after now are ignored`() =
        // Clock reset to the past: 2026 buckets are «in the future» and must not fill «Сегодня».
        assertTrue("v[\"st\"] <= N" in Traffic.command(1, 2, 3, 4))

    @Test
    fun `raw export keeps the UID stats section`() =
        assertTrue("sed -n '/^UID stats:/,/^UID tag stats:/p'" in Traffic.RAW_COMMAND && "head -c 190000" in Traffic.RAW_COMMAND)
}
