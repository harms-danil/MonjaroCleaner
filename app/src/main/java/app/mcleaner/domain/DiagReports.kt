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

    private fun dir() = File(android.os.Environment.getExternalStorageDirectory(), "MCleaner/diag")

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
