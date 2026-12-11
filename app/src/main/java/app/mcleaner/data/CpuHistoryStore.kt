package app.mcleaner.data

import app.mcleaner.core.cpu.CpuHistory
import app.mcleaner.core.cpu.CpuInterval
import app.mcleaner.core.io.DurableFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * CPU history, one JSON line per 5-minute interval. Appended rather than rewritten: a whole 7-day file every 5 minutes
 * would be ~100 MB of flash writes a day. A line torn by a power cut is skipped on reading; once the file holds a day
 * more than [CpuHistory.MAX_RECORDS], it is rewritten (atomically) with the newest ones.
 */
class CpuHistoryStore(private val file: File) {
    private val lock = Mutex()
    private var lines: Int? = null
    private var endsWithNewline = true

    suspend fun append(i: CpuInterval) = lock.withLock {
        withContext(Dispatchers.IO) {
            val count = lines ?: scan()
            val prefix = if (endsWithNewline) "" else "\n"
            FileOutputStream(file, true).use { out ->
                out.write((prefix + CpuHistory.encodeLine(i) + "\n").toByteArray())
                out.flush()
                out.fd.sync()
            }
            endsWithNewline = true
            lines = count + 1
            if (count + 1 > CpuHistory.MAX_RECORDS + COMPACT_SLACK) {
                val keep = readAll().takeLast(CpuHistory.MAX_RECORDS)
                if (DurableFile.write(file, keep.joinToString("") { CpuHistory.encodeLine(it) + "\n" })) lines = keep.size
            }
        }
    }

    /** Oldest first. */
    suspend fun load(): List<CpuInterval> = lock.withLock { withContext(Dispatchers.IO) { readAll() } }

    private fun readAll(): List<CpuInterval> =
        if (file.isFile) runCatching { file.readLines().mapNotNull { if (it.isBlank()) null else CpuHistory.decodeLine(it) } }.getOrDefault(emptyList())
        else emptyList()

    private fun scan(): Int {
        if (!file.isFile || file.length() == 0L) return 0
        val text = runCatching { file.readText() }.getOrDefault("")
        endsWithNewline = text.endsWith("\n")
        return text.count { it == '\n' }
    }

    private companion object {
        /** One extra day of intervals before the file is rewritten. */
        const val COMPACT_SLACK = 288
    }
}
