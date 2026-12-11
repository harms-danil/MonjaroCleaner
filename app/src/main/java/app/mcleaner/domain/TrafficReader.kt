package app.mcleaner.domain

import app.mcleaner.core.log.L
import app.mcleaner.core.net.Traffic
import app.mcleaner.core.net.TrafficTotals
import app.mcleaner.privileged.Privileged
import java.util.TimeZone

/** Reads «Трафик» on demand; Android keeps the history itself, so nothing runs in the background. */
class TrafficReader(private val privileged: Privileged, val packagesForUid: (Int) -> List<String>) {
    /** Null without Shizuku or when the command failed. */
    suspend fun read(nowMs: Long): List<TrafficTotals>? {
        if (!privileged.isAvailable) return null
        val (d, w, m) = Traffic.sinceSec(nowMs, TimeZone.getDefault())
        val t0 = System.nanoTime()
        val r = privileged.exec(Traffic.command(d, w, m, nowMs / 1000))
        if (!r.ok) {
            L.w("Diag", "traffic failed: ${r.out.take(200)}")
            return null
        }
        return Traffic.parse(r.out).also { L.i("Diag", "traffic ${it.size} uids in ${(System.nanoTime() - t0) / 1_000_000} ms") }
    }
}
