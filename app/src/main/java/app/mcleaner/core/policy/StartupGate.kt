package app.mcleaner.core.policy

/**
 * Starting with the head unit. The ECARX firmware may never deliver BOOT_COMPLETED to MCleaner, so other
 * start-of-drive broadcasts (phone over Bluetooth, time set from GPS) also start it. Whichever arrives first
 * in a boot does the full start; the rest only make sure the background service runs.
 */
object StartupGate {
    enum class Action { FULL_START, KEEP_RUNNING }

    /** After this much uptime without any start signal, the firmware evidently did not deliver one. */
    const val MISSED_AFTER_MS = 3 * 60_000L

    /** [bootCount]: Settings.Global.BOOT_COUNT (null if unreadable); [lastStartedBoot]: the boot we last started in. */
    fun action(bootCount: Int?, lastStartedBoot: Int?): Action =
        if (bootCount != null && bootCount == lastStartedBoot) Action.KEEP_RUNNING else Action.FULL_START

    /**
     * The key of this boot: BOOT_COUNT, or, where the firmware hides it, a number made from the kernel's boot id
     * (`/proc/sys/kernel/random/boot_id`, new on every boot). Without either every signal would be a full start.
     */
    fun bootKey(bootCount: Int?, bootId: String?): Int? {
        if (bootCount != null) return bootCount
        val id = bootId?.trim().orEmpty()
        if (id.isEmpty()) return null
        return (id.hashCode() and Int.MAX_VALUE) or (1 shl 30) // far above any real BOOT_COUNT
    }

    /** A boot number for people; null for a boot_id key (a meaningless large number). */
    fun shownBoot(key: Int?): String? = key?.takeIf { it < (1 shl 30) }?.toString()

    /** Shown in Settings: the user opened MCleaner, the unit has been up a while, and nothing started it this boot. */
    fun missedStart(bootCount: Int?, lastStartedBoot: Int?, uptimeMs: Long, keepRunning: Boolean): Boolean =
        keepRunning && bootCount != null && bootCount != lastStartedBoot && uptimeMs >= MISSED_AFTER_MS
}
