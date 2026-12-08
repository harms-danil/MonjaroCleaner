package app.mcleaner.domain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** «Диагностика» reports in /sdcard/MCleaner/diag, named `<package>-yyyyMMdd-HHmmss.txt` by [AppDiagnostics]. */
object DiagReports {
    data class Report(val packageName: String, val stamp: String, val fileName: String) {
        /** dd.MM.yyyy HH:mm */
        val time: String
            get() = "${stamp.substring(6, 8)}.${stamp.substring(4, 6)}.${stamp.substring(0, 4)} ${stamp.substring(9, 11)}:${stamp.substring(11, 13)}"
    }

    private val name = Regex("""([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+)-(\d{8}-\d{6})\.txt""")

    fun parse(fileName: String): Report? =
        name.matchEntire(fileName)?.let { m -> Report(m.groupValues[1], m.groupValues[2], fileName) }

    fun newest(names: List<String>, limit: Int): List<Report> =
        names.mapNotNull(::parse).sortedByDescending { it.stamp }.take(limit)

    /** Reports kept per app; older ones go when a new one is written. */
    const val KEEP_PER_APP = 5

    fun forApp(names: List<String>, packageName: String, limit: Int = KEEP_PER_APP): List<Report> =
        newest(names, Int.MAX_VALUE).filter { it.packageName == packageName }.take(limit)

    /**
     * File names of [packageName]'s reports beyond the newest [keep]; nothing else is ever listed. The report
     * just [written] always stays and counts as one of [keep], whatever its time (the clock may have gone back).
     */
    fun toPrune(names: List<String>, packageName: String, keep: Int = KEEP_PER_APP, written: String? = null): List<String> {
        val others = forApp(names, packageName, Int.MAX_VALUE).filter { it.fileName != written }
        val room = if (written != null && written in names) keep - 1 else keep
        return others.drop(room.coerceAtLeast(0)).map { it.fileName }
    }

    private fun dir() = File(android.os.Environment.getExternalStorageDirectory(), "MCleaner/diag")

    fun file(report: Report) = File(dir(), report.fileName)

    /** This app's saved reports, newest first; empty without storage access. */
    suspend fun forApp(packageName: String): List<Report> = withContext(Dispatchers.IO) {
        runCatching { forApp(dir().list()?.toList().orEmpty(), packageName) }.getOrDefault(emptyList())
    }

    /** Called right after [written] is saved (blocking I/O); [written] itself is never removed. */
    fun prune(packageName: String, written: String) {
        runCatching {
            toPrune(dir().list()?.toList().orEmpty(), packageName, written = written).forEach { File(dir(), it).delete() }
        }
    }

    /** Empty without storage access. */
    suspend fun list(limit: Int = 10): List<Report> = withContext(Dispatchers.IO) {
        runCatching { newest(dir().list()?.toList().orEmpty(), limit) }.getOrDefault(emptyList())
    }

    /** The report text, cut at [maxChars]; null if it cannot be read. */
    suspend fun read(report: Report, maxChars: Int = 200_000): String? = withContext(Dispatchers.IO) {
        runCatching {
            File(dir(), report.fileName).bufferedReader().use { r ->
                val buf = CharArray(maxChars)
                var n = 0
                while (n < maxChars) {
                    val k = r.read(buf, n, maxChars - n)
                    if (k < 0) break
                    n += k
                }
                String(buf, 0, n) + if (r.read() >= 0) "\n…" else ""
            }
        }.getOrNull()
    }
}
