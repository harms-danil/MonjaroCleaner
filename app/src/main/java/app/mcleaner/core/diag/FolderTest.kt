package app.mcleaner.core.diag

import app.mcleaner.privileged.shellQuote

/**
 * A running «Проверка без папки»: [original] was renamed to [backup] at [startedAt].
 * [fromBackup]: the record came from settings.json (a reinstall), which other apps can write: restoring it
 * asks the user first.
 */
data class FolderTestRecord(
    val packageName: String,
    val original: String,
    val backup: String,
    val startedAt: Long,
    val fromBackup: Boolean = false,
) {
    fun encode() = "$startedAt\t$packageName\t$original\t$backup" + if (fromBackup) "\tbackup" else ""

    companion object {
        fun decode(s: String): FolderTestRecord? {
            val p = s.split('\t')
            if (p.size != 4 && !(p.size == 5 && p[4] == "backup")) return null
            return FolderTestRecord(p[1], p[2], p[3], p[0].toLongOrNull() ?: return null, p.size == 5).takeIf(FolderTest::valid)
        }
    }
}

/**
 * «Проверка без папки»: an app's folder on shared storage is renamed (never deleted) to see how the app
 * behaves without it, and renamed back on request. The original copy can never be overwritten:
 * names carry the time, every move refuses an existing target, and a folder the app recreated is moved aside.
 */
object FolderTest {
    enum class Outcome { OK, EXISTS, MISSING, NOBACKUP, NESTED, NEWEXISTS, RACE, NOSTORAGE, PRESENT, ABSENT, UNKNOWN, FOUND, GONE, FAILED }

    private val roots = listOf("/sdcard/", "/storage/emulated/0/")

    /** Where an app keeps its own files on shared storage, most specific first. */
    fun candidates(packageName: String) = listOf("/sdcard/$packageName", "/sdcard/Android/data/$packageName")

    fun backupPath(original: String, stamp: String) = "$original.mcleaner-bak-$stamp"
    fun newPath(original: String, stamp: String) = "$original.mcleaner-new-$stamp"

    /** Guards records read back from settings.json, which other apps can write on Android 9. */
    fun valid(r: FolderTestRecord): Boolean {
        val o = r.original
        val root = roots.firstOrNull { o.startsWith(it) } ?: return false
        val rest = o.removePrefix(root)
        if (rest != r.packageName && rest != "Android/data/${r.packageName}") return false
        if (".." in o || o.any { it == '\n' || it == '\t' || it == '\u0000' || it == '\'' }) return false
        return Regex(Regex.escape(o) + """\.mcleaner-bak-\d{8}-\d{6}""").matches(r.backup)
    }

    /**
     * Shared storage not mounted (early after a boot, a FUSE hiccup): every path looks missing then,
     * so nothing may be concluded from a missing path.
     */
    const val STORAGE_CHECK = "[ -d /sdcard/Android ] || { echo NOSTORAGE; exit 7; }; "

    /*
     * Toybox `mv` on Android 9 has no -T: when the target appears as a directory between the check and the move
     * (the app is not stopped and may recreate its folder any moment), the source lands inside it.
     * Every move is therefore checked by inode: the folder must be exactly where it was sent. If it landed inside
     * a directory, it is moved back only when that inner entry has the same inode (a subfolder that merely has
     * the same name is never touched), and RACE is printed only when the move back is verified too.
     */

    private fun ino(v: String) = "\"\$(stat -c %i \"\$$v\" 2>/dev/null)\""
    private fun inoIn(dir: String, name: String) = "\"\$(stat -c %i \"\$$dir\"/$name 2>/dev/null)\""

    /**
     * OK = renamed; RACE = the original landed in a directory that appeared under the backup name and was
     * verified back in place (so nothing changed); FAILED = unclear, look with [probeScript].
     */
    fun startScript(original: String, backup: String): String {
        val on = shellQuote(original.substringAfterLast('/'))
        return STORAGE_CHECK +
            "o=${shellQuote(original)}; b=${shellQuote(backup)}; " +
            "[ -e \"\$b\" ] && { echo EXISTS; exit 3; }; " +
            "[ -d \"\$o\" ] || { echo MISSING; exit 4; }; " +
            "i=${ino("o")}; [ -n \"\$i\" ] || { echo FAILED; exit 5; }; " +
            "mv -- \"\$o\" \"\$b\" || { echo FAILED; exit 5; }; " +
            "[ ${ino("b")} = \"\$i\" ] && { echo OK; exit 0; }; " +
            "[ ${inoIn("b", on)} = \"\$i\" ] && [ ! -e \"\$o\" ] && mv -- \"\$b\"/$on \"\$o\" && [ ${ino("o")} = \"\$i\" ] && { echo RACE; exit 6; }; " +
            "echo FAILED"
    }

    /**
     * OK = the copy is back; NOBACKUP / NESTED = no copy at [backup] (NESTED: it sits inside the app's folder);
     * RACE = the app recreated its folder meanwhile, the copy is verified untouched at [backup]; FAILED = unclear,
     * the copy was not moved by this script unless the last move failed half-way (it is then inside the folder).
     */
    fun restoreScript(original: String, backup: String, new: String): String {
        val on = shellQuote(original.substringAfterLast('/'))
        val bn = shellQuote(backup.substringAfterLast('/'))
        return STORAGE_CHECK +
            "o=${shellQuote(original)}; b=${shellQuote(backup)}; n=${shellQuote(new)}; " +
            "[ -d \"\$b\" ] || { [ -e \"\$o\"/$bn ] && echo NESTED || echo NOBACKUP; exit 4; }; " +
            "ib=${ino("b")}; [ -n \"\$ib\" ] || { echo FAILED; exit 5; }; " +
            "if [ -e \"\$o\" ]; then " +
            "[ -e \"\$n\" ] && { echo NEWEXISTS; exit 3; }; " +
            "io=${ino("o")}; [ -n \"\$io\" ] || { echo FAILED; exit 5; }; " +
            "mv -- \"\$o\" \"\$n\" || { echo FAILED; exit 5; }; " +
            "[ ${ino("n")} = \"\$io\" ] || { [ ${inoIn("n", on)} = \"\$io\" ] && [ ! -e \"\$o\" ] && mv -- \"\$n\"/$on \"\$o\"; echo RACE; exit 6; }; " +
            "fi; " +
            "[ -e \"\$o\" ] && { echo RACE; exit 6; }; " +
            "mv -- \"\$b\" \"\$o\" || { echo FAILED; exit 5; }; " +
            "[ ${ino("o")} = \"\$ib\" ] && [ ! -e \"\$b\" ] && { echo OK; exit 0; }; " +
            "[ ${inoIn("o", bn)} = \"\$ib\" ] && [ ! -e \"\$b\" ] && mv -- \"\$o\"/$bn \"\$b\" && [ ${ino("b")} = \"\$ib\" ] && { echo RACE; exit 6; }; " +
            "echo FAILED"
    }

    /** After a failed start: PRESENT = renamed, ABSENT = untouched; anything in between is UNKNOWN. */
    fun probeScript(original: String, backup: String) =
        STORAGE_CHECK +
            "o=${shellQuote(original)}; b=${shellQuote(backup)}; " +
            "[ -e \"\$b\" ] && [ ! -e \"\$o\" ] && { echo PRESENT; exit 0; }; " +
            "[ -d \"\$o\" ] && [ ! -e \"\$b\" ] && { echo ABSENT; exit 0; }; echo UNKNOWN"

    /** After an unclear restore: PRESENT = the copy is at [backup], NESTED = inside the app folder, GONE = neither. */
    fun whereIsCopyScript(original: String, backup: String) =
        STORAGE_CHECK +
            "o=${shellQuote(original)}; b=${shellQuote(backup)}; " +
            "[ -d \"\$b\" ] && { echo PRESENT; exit 0; }; [ -e \"\$o\"/${shellQuote(backup.substringAfterLast('/'))} ] && echo NESTED || echo GONE"

    /** Before «Забыть проверку»: GONE only when the copy is neither in place nor inside the app's folder. */
    fun copyGoneScript(original: String, backup: String) =
        STORAGE_CHECK +
            "o=${shellQuote(original)}; b=${shellQuote(backup)}; " +
            "{ [ -d \"\$b\" ] || [ -e \"\$o\"/${shellQuote(backup.substringAfterLast('/'))} ]; } && echo FOUND || echo GONE"

    private val newSuffix = Regex("""\.mcleaner-new-\d{8}-\d{6}""")

    /** A folder the app recreated during a test and that restore moved aside: the only thing MCleaner may delete. */
    fun isNewFolder(packageName: String, path: String): Boolean =
        candidates(packageName).any { o -> Regex(Regex.escape(o) + newSuffix.pattern).matches(path) }

    /** Lists this app's moved-aside folders, one path per line (an unmatched glob prints itself and is dropped). */
    fun leftoversScript(packageName: String) =
        candidates(packageName).joinToString(" ", prefix = "for d in ", postfix = "; do [ -d \"\$d\" ] && echo \"\$d\"; done") {
            val dir = it.substringBeforeLast('/')
            "$dir/${shellQuote(packageName)}.mcleaner-new-*"
        }

    fun parseLeftovers(packageName: String, out: String): List<String> =
        out.lines().map { it.trim() }.filter { isNewFolder(packageName, it) }.distinct().sorted()

    /** A moved-aside folder of some app, for the «Диагностика» screen. */
    data class Leftover(val packageName: String, val path: String)

    private val packageRegex = Regex("""[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+""")

    /** Every app's moved-aside folders in the two places a test can make them, one path per line. */
    fun allLeftoversScript() =
        STORAGE_CHECK + "for d in /sdcard/*.mcleaner-new-* /sdcard/Android/data/*.mcleaner-new-*; do [ -d \"\$d\" ] && echo \"\$d\"; done; true"

    /** Keeps only lines that [isNewFolder] accepts for the package named in the folder. */
    fun parseAllLeftovers(out: String): List<Leftover> =
        out.lines().map { it.trim() }.mapNotNull { path ->
            val pkg = path.substringAfterLast('/').substringBefore(".mcleaner-new-")
            if (packageRegex.matches(pkg) && isNewFolder(pkg, path)) Leftover(pkg, path) else null
        }.distinct().sortedBy { it.path }

    fun outcome(out: String): Outcome {
        val last = out.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() } ?: return Outcome.FAILED
        return Outcome.entries.firstOrNull { it.name == last } ?: Outcome.FAILED
    }
}
