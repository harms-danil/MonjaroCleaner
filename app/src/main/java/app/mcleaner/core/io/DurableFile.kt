package app.mcleaner.core.io

import java.io.File
import java.io.FileOutputStream

/**
 * Writes a whole file so that a power cut (engine start) leaves either the old file or the new one, never half:
 * temp file, fsync, rename. Returns false when the rename failed (the old file is then unchanged).
 */
object DurableFile {
    fun write(target: File, text: String): Boolean {
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray())
            out.flush()
            out.fd.sync()
        }
        if (tmp.renameTo(target)) return true
        tmp.delete()
        return false
    }
}
