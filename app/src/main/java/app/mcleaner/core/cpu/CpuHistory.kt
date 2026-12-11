package app.mcleaner.core.cpu

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.roundToLong

/**
 * One background reading (about 5 minutes). Time is the unit's uptime and boot number, never the wall clock,
 * which is often wrong in the car. [loads]: [RowKey.code] → average % of the whole CPU; [cores]: busy % per core.
 */
data class CpuInterval(val boot: Int?, val endUptimeMs: Long, val durationMs: Long, val loads: Map<String, Double>, val cores: List<Double>)

enum class CpuPeriod { HOUR, SINCE_BOOT, DAY }

data class CpuSummaryRow(val code: String, val avgPercent: Double, val aboveMs: Long)

data class CoreSummary(val avg: Double, val max: Double)

object CpuHistory {
    /** «Долго грузит»: 5 % of the whole CPU ≈ 40 % of one of the 8 cores. */
    const val THRESHOLD = 5.0
    const val KEEP_MIN = 0.5

    /** 7 days of 5-minute intervals. */
    const val MAX_RECORDS = 2016
    private const val HOUR_MS = 3_600_000L

    fun interval(boot: Int?, endUptimeMs: Long, durationMs: Long, rows: List<CpuRow>, cores: List<Double>) = CpuInterval(
        boot, endUptimeMs, durationMs,
        rows.filter { it.percent > KEEP_MIN }.associate { it.key.code to round2(it.percent) },
        cores.map(::round2),
    )

    private fun round2(v: Double) = (v * 100).roundToLong() / 100.0

    fun encodeLine(i: CpuInterval): String = JSONObject().apply {
        i.boot?.let { put("b", it) }
        put("u", i.endUptimeMs)
        put("d", i.durationMs)
        put("l", JSONObject().apply { i.loads.forEach { (k, v) -> put(k, v) } })
        put("c", JSONArray().apply { i.cores.forEach { put(it) } })
    }.toString()

    /** Null for a line cut short by a power loss or otherwise unreadable. */
    fun decodeLine(line: String): CpuInterval? = try {
        val o = JSONObject(line)
        val l = o.getJSONObject("l")
        val c = o.getJSONArray("c")
        CpuInterval(
            boot = if (o.has("b")) o.getInt("b") else null,
            endUptimeMs = o.getLong("u"),
            durationMs = o.getLong("d"),
            loads = l.keys().asSequence().associateWith { l.getDouble(it) },
            cores = (0 until c.length()).map { c.getDouble(it) },
        )
    } catch (_: JSONException) {
        null
    }

    /** [list] oldest first, in arrival order. */
    fun window(list: List<CpuInterval>, period: CpuPeriod, currentBoot: Int?): List<CpuInterval> = when (period) {
        CpuPeriod.HOUR -> lastFor(list, HOUR_MS)
        CpuPeriod.DAY -> lastFor(list, 24 * HOUR_MS)
        CpuPeriod.SINCE_BOOT ->
            if (currentBoot != null) list.filter { it.boot == currentBoot } else {
                // Without a boot number: going back, uptime must keep falling; a rise means an earlier boot.
                var start = list.size - 1
                while (start > 0 && list[start - 1].endUptimeMs < list[start].endUptimeMs) start--
                if (list.isEmpty()) emptyList() else list.subList(start, list.size)
            }
    }

    private fun lastFor(list: List<CpuInterval>, spanMs: Long): List<CpuInterval> {
        var sum = 0L
        var start = list.size
        while (start > 0 && sum < spanMs) {
            start--
            sum += list[start].durationMs
        }
        return list.subList(start, list.size)
    }

    /** Average over the whole window (absent = 0) and time at or above [THRESHOLD]; busiest first. */
    fun summary(window: List<CpuInterval>): List<CpuSummaryRow> {
        val total = window.sumOf { it.durationMs }
        if (total <= 0) return emptyList()
        return window.flatMap { it.loads.keys }.toSet().map { code ->
            CpuSummaryRow(
                code,
                window.sumOf { (it.loads[code] ?: 0.0) * it.durationMs } / total,
                window.filter { (it.loads[code] ?: 0.0) >= THRESHOLD }.sumOf { it.durationMs },
            )
        }.sortedByDescending { it.avgPercent }
    }

    fun cores(window: List<CpuInterval>): List<CoreSummary> {
        val n = window.maxOfOrNull { it.cores.size } ?: return emptyList()
        val total = window.sumOf { it.durationMs }.takeIf { it > 0 } ?: return emptyList()
        return (0 until n).map { c ->
            CoreSummary(
                avg = window.sumOf { (it.cores.getOrNull(c) ?: 0.0) * it.durationMs } / total,
                max = window.maxOf { it.cores.getOrNull(c) ?: 0.0 },
            )
        }
    }

    /** «cpu-history.txt» of the log export: the last 24 h, one line per interval. [labelOf] gets a [RowKey.code]. */
    fun exportText(list: List<CpuInterval>, labelOf: (String) -> String): String = buildString {
        for (i in window(list, CpuPeriod.DAY, null)) {
            val upMin = i.endUptimeMs / 60_000
            append("boot=").append(i.boot ?: "?")
            append(" up=").append(upMin / 60).append('h').append(String.format(java.util.Locale.ROOT, "%02d", upMin % 60)).append('m')
            append(" dur=").append(i.durationMs / 60_000).append('m')
            append(" cores=").append(i.cores.joinToString(",") { it.toInt().toString() })
            append(" | ")
            append(i.loads.entries.sortedByDescending { it.value }.joinToString(", ") { "${labelOf(it.key)} ${String.format(java.util.Locale.ROOT, "%.1f", it.value)}" })
            append('\n')
        }
    }

    /** Hourly journal line of the background service: the three busiest rows of the last hour and the busiest core. */
    fun hourLogLine(list: List<CpuInterval>): String {
        val w = window(list, CpuPeriod.HOUR, null)
        val top = summary(w).take(3).joinToString(", ") { "${it.code} ${String.format(java.util.Locale.ROOT, "%.1f", it.avgPercent)}%" }
        val core = w.flatMap { it.cores }.maxOrNull()?.toInt() ?: 0
        return "hour: $top; busiest core max $core%"
    }
}
