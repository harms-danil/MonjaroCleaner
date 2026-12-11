package app.mcleaner.core.net

import java.util.Calendar
import java.util.TimeZone

enum class TrafficPeriod { TODAY, WEEK, MONTH }

/** Bytes received + sent by one UID, all networks together. */
data class TrafficTotals(val uid: Int, val today: Long, val week: Long, val month: Long)

data class TrafficRow(val uid: Int, val packages: List<String>, val bytes: Long) {
    /** Android counts traffic per UID: system UIDs and shared UIDs cannot be split into apps. */
    val shared: Boolean get() = uid < 10000 || packages.size > 1
}

/**
 * Traffic per app from `dumpsys netstats --full --uid` («UID stats», 2-hour buckets kept up to 90 days).
 * Summed on the unit: 30 days of raw buckets would not fit in one shell output.
 */
object Traffic {
    const val UID_REMOVED = -4
    const val UID_TETHERING = -5
    private const val DAY_S = 86_400L

    /** Raw source for the log export: only the «UID stats» section the tab sums, cut to fit the shell limit. */
    const val RAW_COMMAND = "dumpsys netstats --full --uid 2>&1 | sed -n '/^UID stats:/,/^UID tag stats:/p' | head -c 190000"

    /** Start of today on the unit's clock, 7 and 30 days back; seconds. */
    fun sinceSec(nowMs: Long, zone: TimeZone): Triple<Long, Long, Long> {
        val cal = Calendar.getInstance(zone).apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = nowMs / 1000
        return Triple(cal.timeInMillis / 1000, now - 7 * DAY_S, now - 30 * DAY_S)
    }

    /**
     * `--poll` first: Android writes its counters only every half hour. A bucket counts when it ends after the start
     * of the period and starts no later than now (after a clock reset to the past, newer buckets would
     * otherwise land in every period). The unit's awk (Android 9) crashes on `next` and on `match()` here, hence the plain if/else and split.
     */
    fun command(todaySec: Long, weekSec: Long, monthSec: Long, nowSec: Long): String =
        "dumpsys netstats --poll >/dev/null 2>&1; dumpsys netstats --full --uid | awk -v D=$todaySec -v W=$weekSec -v M=$monthSec -v N=$nowSec '" +
            "{ if (\$0 ~ /^UID stats:/) f = 1; " +
            "else if (\$0 ~ /^[A-Za-z]/) f = 0; " +
            "else if (f && \$0 ~ / uid=/) { split(\$0, p, \" uid=\"); split(p[2], q, \" \"); u = q[1] } " +
            "else if (f && \$0 ~ /bucketDuration=/) { split(\$0, p, \"bucketDuration=\"); b = p[2] + 0 } " +
            "else if (f && \$0 ~ /st=/) { for (i = 1; i <= NF; i++) { split(\$i, kv, \"=\"); v[kv[1]] = kv[2] }; " +
            "e = v[\"st\"] + b; n = v[\"rb\"] + v[\"tb\"]; if (v[\"st\"] <= N) { if (e > D) T[u] += n; if (e > W) K[u] += n; if (e > M) S[u] += n } } } " +
            "END { for (u in S) printf \"%s %.0f %.0f %.0f\\n\", u, T[u], K[u], S[u] }'"

    fun parse(out: String): List<TrafficTotals> = out.lineSequence().mapNotNull { line ->
        val f = line.trim().split(' ')
        if (f.size != 4) return@mapNotNull null
        val n = f.map { it.toLongOrNull() ?: return@mapNotNull null }
        TrafficTotals(n[0].toInt(), n[1], n[2], n[3])
    }.toList()

    /** Non-zero rows for [period], biggest first. */
    fun rows(totals: List<TrafficTotals>, period: TrafficPeriod, packagesForUid: (Int) -> List<String>): List<TrafficRow> =
        totals.mapNotNull { t ->
            val bytes = when (period) {
                TrafficPeriod.TODAY -> t.today
                TrafficPeriod.WEEK -> t.week
                TrafficPeriod.MONTH -> t.month
            }
            if (bytes <= 0) null else TrafficRow(t.uid, if (t.uid < 0) emptyList() else packagesForUid(t.uid), bytes)
        }.sortedByDescending { it.bytes }
}
