package app.mcleaner.core.autostart

import org.json.JSONArray
import org.json.JSONObject

/**
 * How apps started in one boot, saved by MCleaner itself: the head unit's system log is overwritten within
 * minutes, MCleaner's file is not. [boot] = Settings.Global.BOOT_COUNT; [uptimeMs]: when the snapshot was taken.
 */
data class BootRecord(
    val boot: Int?,
    val uptimeMs: Long,
    val wallMs: Long,
    /** How MCleaner itself started in that boot (null: only when opened by hand). */
    val selfTrigger: String?,
    val coversBoot: Boolean,
    val reasons: Map<String, StartReason>,
)

object AutostartHistory {
    /** Clock adjustments (NTP, GPS time) move the computed switch-on moment a little within one boot. */
    private const val SAME_BOOT_SLACK_MS = 60_000L

    const val KEEP = 10

    fun key(r: StartReason): String = when (r) {
        StartReason.Self -> "self"
        StartReason.User -> "user"
        StartReason.Service -> "service"
        StartReason.NotStarted -> "not started"
        StartReason.Unknown -> "unknown"
        is StartReason.OpenedBy -> "opened:" + (r.by ?: "")
    }

    private fun reasonOf(key: String): StartReason = when {
        key == "self" -> StartReason.Self
        key == "user" -> StartReason.User
        key == "service" -> StartReason.Service
        key == "not started" -> StartReason.NotStarted
        key.startsWith("opened:") -> StartReason.OpenedBy(key.removePrefix("opened:").ifEmpty { null })
        else -> StartReason.Unknown
    }

    /**
     * Newest boot first, [KEEP] boots. A later snapshot of the same boot replaces the earlier one, unless the
     * earlier one still saw the boot in the system log and the later one no longer does.
     */
    fun put(list: List<BootRecord>, r: BootRecord): List<BootRecord> {
        // Unknown boot number: the newest unnumbered record is the same boot when uptime only grew since and
        // both put the moment of switching on (wall clock minus uptime) within a minute of each other.
        val old = if (r.boot == null) list.firstOrNull()?.takeIf {
            it.boot == null && it.uptimeMs <= r.uptimeMs &&
                kotlin.math.abs((it.wallMs - it.uptimeMs) - (r.wallMs - r.uptimeMs)) <= SAME_BOOT_SLACK_MS
        }
        else list.firstOrNull { it.boot == r.boot }
        if (r.boot == null) {
            if (old != null && old.coversBoot && !r.coversBoot) return list
            return (listOf(r) + list.filter { it !== old }).take(KEEP)
        }
        if (old != null && old.coversBoot && !r.coversBoot) return list
        return (listOf(r) + list.filter { it.boot != r.boot }).take(KEEP)
    }

    fun forBoot(list: List<BootRecord>, boot: Int?): BootRecord? = boot?.let { b -> list.firstOrNull { it.boot == b } }

    /** «self» → 5, «opened:plus.monjaro» → 3, … for the summary line. */
    fun counts(r: BootRecord): Map<String, Int> = r.reasons.values.groupingBy { key(it) }.eachCount()

    fun encode(list: List<BootRecord>): String = JSONArray(
        list.map { r ->
            JSONObject().put("boot", r.boot ?: -1).put("up", r.uptimeMs).put("wall", r.wallMs)
                .put("self", r.selfTrigger ?: "").put("covers", r.coversBoot)
                .put("r", JSONObject().also { o -> r.reasons.forEach { (pkg, reason) -> o.put(pkg, key(reason)) } })
        },
    ).toString()

    /** A broken record is skipped; the others are kept. */
    fun decode(text: String): List<BootRecord> {
        val a = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            runCatching {
                val o = a.getJSONObject(i)
                val rs = o.getJSONObject("r")
                BootRecord(
                    boot = o.getInt("boot").takeIf { it >= 0 },
                    uptimeMs = o.getLong("up"),
                    wallMs = o.getLong("wall"),
                    selfTrigger = o.optString("self").ifEmpty { null },
                    coversBoot = o.getBoolean("covers"),
                    reasons = rs.keys().asSequence().associateWith { reasonOf(rs.getString(it)) },
                )
            }.getOrNull()
        }
    }
}
