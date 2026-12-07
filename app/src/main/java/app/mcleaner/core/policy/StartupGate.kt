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

    /** Shown in Settings: the user opened MCleaner, the unit has been up a while, and nothing started it this boot. */
    fun missedStart(bootCount: Int?, lastStartedBoot: Int?, uptimeMs: Long, keepRunning: Boolean): Boolean =
        keepRunning && bootCount != null && bootCount != lastStartedBoot && uptimeMs >= MISSED_AFTER_MS
}
