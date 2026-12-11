package app.mcleaner.domain

import app.mcleaner.core.diag.CrashEntry
import app.mcleaner.core.diag.CrashGroup
import app.mcleaner.core.diag.CrashLog
import app.mcleaner.core.log.L
import app.mcleaner.privileged.Privileged

class CrashReader(private val privileged: Privileged) {
    /** Null without Shizuku or when dumpsys failed. */
    suspend fun groups(): List<CrashGroup>? {
        if (!privileged.isAvailable) return null
        val t0 = System.nanoTime()
        val r = privileged.exec(CrashLog.LIST_COMMAND)
        if (!r.ok) {
            L.w("Diag", "crashes failed: ${r.out.take(200)}")
            return null
        }
        return CrashLog.group(CrashLog.parseList(r.out))
            .also { L.i("Diag", "crashes ${it.size} groups in ${(System.nanoTime() - t0) / 1_000_000} ms") }
    }

    suspend fun text(e: CrashEntry): String? {
        if (!privileged.isAvailable) return null
        val r = privileged.exec(CrashLog.textCommand(e))
        return if (r.ok) CrashLog.pickText(r.out, e) else null
    }
}
