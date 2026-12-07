package app.mcleaner.auto

import app.mcleaner.core.log.L
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.mcleaner.MCleanerApp
import app.mcleaner.core.policy.AutoBoostGate
import app.mcleaner.core.policy.StartupGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Start with the head unit. BOOT_COMPLETED may never arrive on the ECARX firmware, so the phone connecting
 * over Bluetooth and the clock being set (GPS/network at the start of a drive) start MCleaner too; these are
 * the broadcasts Android still delivers to apps' manifests. The first one in a boot does the full start.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in START_ACTIONS) return
        val pending = goAsync()
        val app = context.applicationContext as MCleanerApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val startup = app.container.startup
                val boot = startup.bootCount()
                val what = StartupGate.action(boot, startup.lastStartedBoot)
                L.i("Boot", "${action.substringAfterLast('.')}: boot $boot, last started in ${startup.lastStartedBoot} -> $what")
                app.container.syncBackgroundWork()
                if (what == StartupGate.Action.FULL_START) {
                    startup.markStarted(boot, action.substringAfterLast('.'))
                    val s = app.container.settings.current()
                    if (s.autoBoost) AutoBoostScheduler.schedule(context, AutoBoostGate.BOOT_DELAY_MS)
                    // After a real boot adbd may still be starting: first attempt a bit later, then retries.
                    if (s.shizukuAutostart) ShizukuAutostartWorker.enqueue(context, delayMs = if (action in BOOT_ACTIONS) 20_000 else 5_000)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val BOOT_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
        )
        val START_ACTIONS = BOOT_ACTIONS + setOf(
            "android.bluetooth.device.action.ACL_CONNECTED",
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}
