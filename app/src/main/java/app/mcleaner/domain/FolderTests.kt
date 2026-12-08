package app.mcleaner.domain

import app.mcleaner.core.diag.FolderTest
import app.mcleaner.core.diag.FolderTest.Outcome
import app.mcleaner.core.diag.FolderTestRecord
import app.mcleaner.core.i18n.tr
import app.mcleaner.core.log.L
import app.mcleaner.privileged.Privileged
import app.mcleaner.privileged.shellQuote
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** An app folder found on shared storage. */
data class AppFolder(val path: String, val sizeKb: Long, val files: Int)

/**
 * «Проверка без папки»: renames an app's folder on shared storage and back, through the shell (uid 2000 can
 * rename there). Never stops the app. The record is saved before the rename and dropped only on proof: the
 * folder is back, or it was never moved. Anything unclear keeps it. The only thing ever deleted is a folder the
 * app recreated during a test (`…mcleaner-new-…`), and only when the user asks for it.
 */
class FolderTests(
    private val shell: Privileged,
    private val records: suspend () -> List<FolderTestRecord>,
    private val add: suspend (FolderTestRecord) -> Unit,
    private val remove: suspend (FolderTestRecord) -> Unit,
) {
    /** One change at a time, whoever asks (dialog, banner). */
    private val lock = Mutex()

    sealed interface Lookup {
        data class Found(val folder: AppFolder) : Lookup
        data object None : Lookup
        data object Failed : Lookup
    }

    /** The app's first folder that exists, with its size. A big folder (offline maps) takes a while to count. */
    suspend fun find(packageName: String): Lookup {
        for (path in FolderTest.candidates(packageName)) {
            when (val l = measure(path)) {
                Lookup.None -> continue
                else -> return l
            }
        }
        return Lookup.None
    }

    /** Size and file count of one folder. */
    suspend fun measure(path: String): Lookup {
        val q = shellQuote(path)
        val r = shell.execLong("if [ -d $q ]; then du -sk $q | cut -f1; find $q -type f | wc -l; echo FOUND; else echo NONE; fi", LOOKUP_TIMEOUT_MS)
        val lines = r.out.lines().map { it.trim() }.filter { it.isNotEmpty() }
        return when (lines.lastOrNull()) {
            "NONE" -> Lookup.None
            "FOUND" -> {
                val n = lines.dropLast(1).mapNotNull { it.toLongOrNull() }
                if (n.size == 2) Lookup.Found(AppFolder(path, n[0], n[1].toInt())) else Lookup.Failed
            }
            else -> Lookup.Failed
        }
    }

    /** Folders the app recreated during earlier tests, moved aside on restore. */
    suspend fun leftovers(packageName: String): List<String> =
        FolderTest.parseLeftovers(packageName, shell.exec(FolderTest.leftoversScript(packageName)).out)

    /** Moved-aside folders of every app; empty when the shell or storage is not there. */
    suspend fun allLeftovers(): List<FolderTest.Leftover> =
        FolderTest.parseAllLeftovers(shell.exec(FolderTest.allLeftoversScript()).out)

    /** [ok] = done; [copyMissing] = restore found no copy (the user may then forget the test). */
    data class Result(val ok: Boolean, val message: String, val copyMissing: Boolean = false)

    /** Storage or shell errors become a failed [Result] (the record, if written, stays). */
    private suspend fun guarded(block: suspend () -> Result): Result = lock.withLock {
        try {
            block()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            L.w("FolderTest", "action failed", e)
            Result(false, tr("Ошибка: ${e.message ?: e.javaClass.simpleName}", "Error: ${e.message ?: e.javaClass.simpleName}"))
        }
    }

    suspend fun start(packageName: String, folder: String): Result = guarded {
        if (records().any { it.packageName == packageName }) return@guarded Result(false, tr("Проверка уже идёт", "A test is already running"))
        val record = FolderTestRecord(packageName, folder, FolderTest.backupPath(folder, stamp()), System.currentTimeMillis())
        if (!FolderTest.valid(record)) return@guarded Result(false, tr("Эту папку проверять нельзя", "This folder cannot be tested"))
        add(record)
        val out = shell.exec(FolderTest.startScript(record.original, record.backup))
        val result = FolderTest.outcome(out.out)
        L.i("FolderTest", "start ${record.original} -> ${record.backup}: $result")
        val renamed = tr("Папка переименована в ${record.backup}", "Folder renamed to ${record.backup}")
        when (result) {
            Outcome.OK -> return@guarded Result(true, renamed)
            // The script stopped before the move, or the folder was verified back in place: nothing changed.
            Outcome.MISSING, Outcome.EXISTS, Outcome.NOSTORAGE, Outcome.RACE -> {
                remove(record)
                return@guarded Result(
                    false,
                    when (result) {
                        Outcome.MISSING -> tr("Папки уже нет", "The folder is gone")
                        Outcome.EXISTS -> tr("Копия с таким именем уже есть, попробуйте через минуту", "A copy with this name exists, try in a minute")
                        Outcome.RACE -> tr("Приложение как раз создавало папку — ничего не изменено, попробуйте ещё раз", "The app was creating its folder just then — nothing changed, try again")
                        else -> tr("Память ещё не подключена, попробуйте через минуту", "Storage is not mounted yet, try in a minute")
                    },
                )
            }
            else -> Unit
        }
        // Failed, raced or no answer (Shizuku died mid-way): look where the folder is now.
        when (FolderTest.outcome(shell.exec(FolderTest.probeScript(record.original, record.backup)).out)) {
            Outcome.PRESENT -> Result(true, renamed)
            Outcome.ABSENT -> {
                remove(record)
                Result(false, tr("Не удалось переименовать, папка на месте: ${out.out.trim().take(200)}", "Could not rename, the folder is in place: ${out.out.trim().take(200)}"))
            }
            else -> Result(false, tr("Не удалось понять, переименована ли папка. Проверка запомнена — откройте диагностику ещё раз, когда Shizuku заработает.", "Could not tell whether the folder was renamed. The test is kept — open diagnostics again once Shizuku works."))
        }
    }

    suspend fun restore(record: FolderTestRecord): Result = guarded {
        val out = shell.exec(FolderTest.restoreScript(record.original, record.backup, FolderTest.newPath(record.original, stamp())))
        val result = FolderTest.outcome(out.out)
        L.i("FolderTest", "restore ${record.backup} -> ${record.original}: $result")
        when (result) {
            Outcome.OK -> {
                remove(record)
                Result(true, tr("Папка возвращена.", "Folder restored."))
            }
            Outcome.NOBACKUP -> Result(
                false,
                tr("Копии ${record.backup} нет на месте — возвращать нечего. Если её переместили вручную, верните её на место; иначе нажмите «Забыть проверку».", "The copy ${record.backup} is not there — nothing to restore. If it was moved by hand, put it back; otherwise tap «Forget the test»."),
                copyMissing = true,
            )
            Outcome.NESTED -> nested(record)
            Outcome.NOSTORAGE -> Result(false, tr("Память ещё не подключена, попробуйте через минуту", "Storage is not mounted yet, try in a minute"))
            Outcome.RACE -> Result(false, tr("Приложение как раз создавало папку — копия на месте, попробуйте ещё раз", "The app was creating its folder just then — the copy is intact, try again"))
            Outcome.NEWEXISTS -> Result(false, tr("Попробуйте через секунду", "Try again in a second"))
            // Failed or no answer (Shizuku died, timeout): look where the copy is before saying anything.
            else -> {
                val why = out.out.trim().take(200)
                when (FolderTest.outcome(shell.exec(FolderTest.whereIsCopyScript(record.original, record.backup)).out)) {
                    Outcome.PRESENT -> Result(false, tr("Не удалось вернуть: $why. Копия на месте: ${record.backup}", "Could not restore: $why. The copy is intact: ${record.backup}"))
                    Outcome.NESTED -> nested(record)
                    Outcome.GONE -> Result(false, tr("Ответ не пришёл, но похоже, папка уже возвращена. Нажмите «Вернуть папку» ещё раз для проверки.", "No answer, but the folder seems to be back already. Tap «Put the folder back» again to check."))
                    else -> Result(false, tr("Не удалось вернуть и проверить: $why. Проверка запомнена, попробуйте позже.", "Could not restore or check: $why. The test is kept, try later."))
                }
            }
        }
    }

    private fun nested(record: FolderTestRecord) = Result(
        false,
        tr(
            "Копия оказалась внутри папки приложения: ${record.original}/${record.backup.substringAfterLast('/')}. Ничего не изменено; перенесите её на место вручную или напишите разработчику.",
            "The copy is inside the app's folder: ${record.original}/${record.backup.substringAfterLast('/')}. Nothing changed; move it back by hand or contact the developer.",
        ),
    )

    /** Only after the user saw that the copy is gone, and only if it is still not found now. */
    suspend fun forget(record: FolderTestRecord): Result = guarded {
        val gone = FolderTest.outcome(shell.exec(FolderTest.copyGoneScript(record.original, record.backup)).out)
        L.i("FolderTest", "forget ${record.backup}: $gone")
        if (gone != Outcome.GONE) {
            Result(false, tr("Копия найдена или память недоступна — проверка не забыта. Нажмите «Вернуть папку».", "The copy is found or storage is unavailable — the test is kept. Tap «Put the folder back»."))
        } else {
            remove(record)
            Result(true, tr("Проверка забыта", "Test forgotten"))
        }
    }

    /** Deletes a moved-aside `…mcleaner-new-…` folder of this app; refuses any other path. */
    suspend fun deleteNew(packageName: String, path: String): Result = guarded {
        if (!FolderTest.isNewFolder(packageName, path)) return@guarded Result(false, tr("Эту папку удалять нельзя", "This folder cannot be deleted"))
        val q = shellQuote(path)
        // A big leftover (offline maps) takes a while; the short timeout would kill rm half-way.
        val out = shell.execLong(FolderTest.STORAGE_CHECK + "rm -r -- $q; [ -e $q ] && echo FAILED || echo DELETED", DELETE_TIMEOUT_MS)
        val ok = out.out.lines().lastOrNull { it.isNotBlank() }?.trim() == "DELETED"
        L.i("FolderTest", "delete $path: ${if (ok) "ok" else out.out.take(200)}")
        Result(ok, if (ok) tr("Удалено: $path", "Deleted: $path") else tr("Не удалось удалить: ${out.out.trim().take(200)}", "Could not delete: ${out.out.trim().take(200)}"))
    }

    /** Head-unit restart. The shell usually dies before answering, so only «no Shizuku at all» counts as failure. */
    suspend fun reboot(): Boolean {
        L.i("FolderTest", "reboot requested")
        if (!shell.isAvailable) return false
        shell.exec("svc power reboot")
        return true
    }

    private fun stamp() = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

    private companion object {
        const val LOOKUP_TIMEOUT_MS = 120_000L
        const val DELETE_TIMEOUT_MS = 600_000L
    }
}
