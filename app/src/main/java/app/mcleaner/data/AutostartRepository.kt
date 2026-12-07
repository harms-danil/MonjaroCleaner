package app.mcleaner.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import app.mcleaner.core.autostart.AutostartApp
import app.mcleaner.core.autostart.AutostartLog
import app.mcleaner.core.autostart.AutostartPolicy
import app.mcleaner.core.autostart.BootReceiver
import app.mcleaner.core.autostart.StartReason
import app.mcleaner.core.log.L
import app.mcleaner.privileged.Privileged
import app.mcleaner.privileged.shellQuote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

/** Which apps start with the head unit, how each one started in this boot, and keeping chosen ones from starting. */
class AutostartRepository(
    private val context: Context,
    private val privileged: Privileged,
    private val apps: AppsRepository,
    private val startup: StartupStore,
) {
    private val pm = context.packageManager
    private val historyFile = java.io.File(context.filesDir, "autostart-history.json")
    private val historyLock = kotlinx.coroutines.sync.Mutex()

    suspend fun history(): List<app.mcleaner.core.autostart.BootRecord> = withContext(Dispatchers.IO) {
        runCatching { app.mcleaner.core.autostart.AutostartHistory.decode(historyFile.readText()) }.getOrDefault(emptyList())
    }

    /**
     * Saves how apps started in this boot to MCleaner's own file (the system log is overwritten within minutes on
     * the head unit) and writes a summary to the journal. A later snapshot that no longer sees the boot in the
     * system log keeps the earlier one. Returns the stored record of this boot.
     */
    suspend fun recordBoot(snap: Snapshot? = null): app.mcleaner.core.autostart.BootRecord? = withContext(Dispatchers.IO) {
        if (!privileged.isAvailable) return@withContext null
        val s = snap ?: snapshot()
        val boot = startup.bootCount()
        val self = startup.lastTrigger.takeIf { startup.lastStartedBoot != null && startup.lastStartedBoot == boot }
        val record = app.mcleaner.core.autostart.BootRecord(
            boot = boot,
            uptimeMs = android.os.SystemClock.elapsedRealtime(),
            wallMs = System.currentTimeMillis(),
            selfTrigger = self,
            coversBoot = s.logCoversBoot,
            reasons = s.reasons,
        )
        historyLock.withLock {
            val before = history()
            val after = app.mcleaner.core.autostart.AutostartHistory.put(before, record)
            if (after != before) {
                app.mcleaner.core.io.DurableFile.write(historyFile, app.mcleaner.core.autostart.AutostartHistory.encode(after))
                val thirdParty = s.apps.filter { !it.isSystem }.joinToString("\n") { a ->
                    "${a.packageName}: ${app.mcleaner.core.autostart.AutostartHistory.key(s.reasons[a.packageName] ?: app.mcleaner.core.autostart.StartReason.Unknown)}, ${a.state}"
                }
                L.i(
                    "Autostart",
                    "boot $boot (MCleaner via ${self ?: "user"}), log covers boot ${s.logCoversBoot}: " +
                        "${app.mcleaner.core.autostart.AutostartHistory.counts(record)}\n$thirdParty",
                )
            }
            app.mcleaner.core.autostart.AutostartHistory.forBoot(after, boot)
        }
    }

    data class Snapshot(val apps: List<AutostartApp>, val reasons: Map<String, StartReason>, val logCoversBoot: Boolean)

    /** Apps with a BOOT_COMPLETED receiver (enabled or not), with their stopped/frozen state. */
    suspend fun apps(): List<AutostartApp> = withContext(Dispatchers.IO) {
        @Suppress("DEPRECATION")
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE
        val receivers = BOOT_ACTIONS.flatMap { action ->
            runCatching { pm.queryBroadcastReceivers(Intent(action), flags) }.getOrDefault(emptyList())
        }.mapNotNull { it.activityInfo }.distinctBy { it.packageName + "/" + it.name }
        receivers.groupBy { it.packageName }.mapNotNull { (pkg, list) ->
            val ai = runCatching { pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS) }.getOrNull() ?: return@mapNotNull null
            AutostartApp(
                packageName = pkg,
                label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pkg),
                isSystem = ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0,
                stopped = ai.flags and ApplicationInfo.FLAG_STOPPED != 0,
                frozen = !ai.enabled,
                receivers = list.map { r ->
                    val setting = runCatching { pm.getComponentEnabledSetting(android.content.ComponentName(pkg, r.name)) }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                    val enabled = when (setting) {
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> r.enabled
                        else -> false
                    }
                    BootReceiver(r.name, enabled, BootReceiver.isLibrary(r.name))
                },
            )
        }.sortedBy { it.label.lowercase() }
    }

    /** [apps] plus how each started in this boot, read from the system log (needs Shizuku). */
    suspend fun snapshot(): Snapshot {
        val list = apps()
        if (!privileged.isAvailable) return Snapshot(list, emptyMap(), logCoversBoot = false)
        val events = privileged.exec("logcat -d -b events -s am_proc_start:I boot_progress_start:I 2>/dev/null | tail -c 190000").out
        val system = privileged.exec("logcat -d -b system,main 2>/dev/null | grep 'ActivityManager: START u' | tail -c 190000").out
        val covers = AutostartLog.coversBoot(events)
        val starts = AutostartLog.firstStarts(events)
        val callers = AutostartLog.activityCallers(system)
        val home = apps.homePackages()
        val nameOf = { uid: Int -> runCatching { pm.getPackagesForUid(uid)?.firstOrNull() }.getOrNull() ?: if (uid == 2000) "shell" else null }
        val reasons = list.associate { it.packageName to AutostartLog.reason(it.packageName, starts, callers, nameOf, home, covers) }
        L.i("Autostart", "snapshot: ${list.size} apps, log covers boot $covers, ${starts.size} process starts")
        return Snapshot(list, reasons, covers)
    }

    /**
     * Keeps [pkg] from starting with the unit: force-stop marks the app stopped, and a stopped app gets no start
     * signals (boot, Bluetooth, time) until it is opened. Not while it is in use: it would cut music or a route.
     * Returns false when it was left running for now.
     */
    suspend fun keepFromStarting(app: AutostartApp): Boolean {
        if (!privileged.isAvailable) return false
        val pkg = app.packageName
        // Checked here, not only on the screen: the list may come from an imported or shared-storage backup.
        val protected = apps.carUsabilityPackages() + apps.freezeProtectedPackages()
        if (!AutostartPolicy.mayKeepStopped(app, context.packageName, protected)) {
            L.w("Autostart", "$pkg is a system, car or protected app: not stopped")
            return false
        }
        val busy = apps.busyPackages()
        if (!busy.known || pkg in busy.packages) {
            L.i("Autostart", "$pkg is in use now (or the check failed): not stopped yet")
            return false
        }
        val ok = privileged.exec("am force-stop ${shellQuote(pkg)}").ok
        if (ok) privileged.removeTasks(listOf(pkg), apps.currentUser())
        apps.invalidateMemory()
        L.i("Autostart", "$pkg force-stopped to keep it from starting: $ok")
        return ok
    }

    private companion object {
        val BOOT_ACTIONS = listOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.LOCKED_BOOT_COMPLETED",
            "android.intent.action.QUICKBOOT_POWERON",
        )
    }
}
