package app.mcleaner.core.policy

/**
 * Leftover copies of `tcpdump` that other apps start as root and forget. On the car MConfig+ and Mspeed read the
 * car's network this way: each reconnect starts one more copy and the previous one stays, about 5 MB of memory each
 * with its shells (84 copies an hour after the start).
 *
 * A copy is only ever judged against others with exactly the same command: the newest one is taken for the one in
 * use and stays. A capture that goes to a file or to another program is somebody's work (the firmware's log, for
 * one) and is not touched, as far as its command or its shell shows that.
 */
object StuckCaptures {
    /**
     * `pid ppid elapsed command` of init and of everything that mentions tcpdump. Nothing without root: the copies
     * belong to root, so nobody else could stop them. Init is there to tell "none found" from a list that could not
     * be read. `[t]` keeps the command from finding itself.
     */
    const val LIST_COMMAND = "[ \"\$(id -u)\" = 0 ] && ps -A -o PID=,PPID=,ETIME=,ARGS= | grep -E '^ *1 |[t]cpdump'; true"

    /** A younger copy may still be starting. */
    const val MIN_AGE_S = 60L

    /** One copy: the capture and the shell that waits for it, or such a shell left alone. */
    data class Copy(val pids: List<Int>)

    /** [pids]: everything alive in the list, leftover or not. */
    data class Listing(val pids: Set<Int>, val leftovers: List<Copy>)

    private data class Proc(val pid: Int, val parent: Int, val ageS: Long, val args: String)

    private val line = Regex("""^\s*(\d+)\s+(\d+)\s+([\d:-]+)\s+(\S.*)$""")
    private val shellScript = Regex("""^\S*sh -c (.*)$""")
    private val toStdout = Regex("""\s-w -(\s|$)""")

    /** Throwing output away does not make a capture useful to anyone. */
    private val toNowhere = Regex("""\s*(?:[12]?>\s*/dev/null|2>&1)""")

    /** What [LIST_COMMAND] printed; null when that is no list: no root, or `ps` failed. */
    fun read(psOutput: String): Listing? {
        val procs = psOutput.lines().mapNotNull(::parse)
        if (procs.none { it.pid == INIT_PID }) return null
        return Listing(procs.map { it.pid }.toSet(), leftovers(procs))
    }

    private fun leftovers(procs: List<Proc>): List<Copy> {
        val scripts = procs.mapNotNull { p -> shellScript.find(p.args)?.let { p.pid to it.groupValues[1].replace(toNowhere, "").trim() } }.toMap()
        // Shells that do nothing but wait for one capture. Any other script may have work of its own.
        val waiting = scripts.mapNotNull { (pid, script) ->
            if (script.any { it in SCRIPT_SIGNS }) null else command(script)?.let { pid to it }
        }.toMap()
        val captures = procs.mapNotNull { p -> command(p.args)?.let { p to it } }

        val old = captures
            // Its shell sends the output on: to a file or to a program that reads it.
            .filter { (p, _) -> scripts[p.parent]?.any { it in OUTPUT_SIGNS } != true }
            .groupBy({ it.second }, { it.first })
            .flatMap { (cmd, copies) ->
                // The pid breaks a tie of the same second; it may have wrapped, but then either choice is as good.
                val newest = copies.minWith(compareBy<Proc> { it.ageS }.thenByDescending { it.pid })
                copies.filter { it.pid != newest.pid && it.ageS >= MIN_AGE_S }
                    .map { Copy(listOfNotNull(it.pid, it.parent.takeIf { parent -> waiting[parent] == cmd })) }
            }
        // The capture is gone, but its shell hangs on a terminal nobody reads.
        val waitedFor = captures.map { it.first.parent }.toSet()
        val empty = procs.filter { it.pid in waiting && it.pid !in waitedFor && it.ageS >= MIN_AGE_S }.map { Copy(listOf(it.pid)) }
        return old + empty
    }

    /** Asks to exit; with [force] does not ask: a copy stuck on writing to a dead terminal ignores a request. */
    fun stopCommand(copies: List<Copy>, force: Boolean): String {
        val pids = copies.flatMap { it.pids }.distinct().joinToString(" ")
        return if (force) "kill -9 $pids 2>/dev/null; true" else "kill $pids 2>/dev/null; true"
    }

    /** The capture's command without the program's folder (`ps` drops it, a shell's argument keeps it); null: not ours to judge. */
    private fun command(args: String): String? {
        val program = args.substringBefore(' ')
        if (program.substringAfterLast('/') != "tcpdump" || !toStdout.containsMatchIn(args)) return null
        return "tcpdump " + args.substringAfter(' ').trim()
    }

    private fun parse(text: String): Proc? {
        val (pid, parent, age, args) = line.find(text)?.destructured ?: return null
        return Proc(pid.toIntOrNull() ?: return null, parent.toIntOrNull() ?: return null, seconds(age) ?: return null, args.trim())
    }

    /** `[[dd-]hh:]mm:ss`. */
    private fun seconds(elapsed: String): Long? {
        val days = if ('-' in elapsed) elapsed.substringBefore('-').toLongOrNull() ?: return null else 0L
        val parts = elapsed.substringAfter('-').split(':').map { it.toLongOrNull() ?: return null }
        if (parts.size !in 2..3) return null
        return days * 86_400 + parts.fold(0L) { sum, part -> sum * 60 + part }
    }

    private const val INIT_PID = 1

    /** Also found in some capture filters (`len > 100`): such copies are then spared, which is the safe side. */
    private const val OUTPUT_SIGNS = "|>"

    /** `?` is how `ps` prints a line break. */
    private const val SCRIPT_SIGNS = "|><;&?"
}
