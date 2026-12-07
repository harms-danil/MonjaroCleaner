package app.mcleaner.privileged

import java.util.concurrent.TimeUnit

/**
 * Runs `sh -c command` with a hard timeout. Output larger than [maxChars] is rejected (not truncated):
 * a truncated `dumpsys` could silently hide a busy app, and a huge String would overflow the binder parcel.
 * On timeout the whole process tree is killed: killing only `sh` leaves `dumpsys` or pipeline stages running,
 * holding the pipe open, so the reader thread and the processes would leak in the long-lived user service.
 */
object ShellRunner {
    const val TIMEOUT = 124
    const val TOO_LARGE = 125

    fun run(command: String, timeoutMs: Long, maxChars: Int): Pair<Int, String> {
        // The first line is the shell's pid, to find its children on timeout.
        val process = ProcessBuilder("sh", "-c", "echo \$\$; $command").redirectErrorStream(true).start()
        runCatching { process.outputStream.close() } // nothing is ever written: commands reading stdin get EOF
        val out = StringBuilder()
        var tooLarge = false
        // The pid line is kept apart from the output limit: a huge first chunk must not lose it.
        val head = StringBuilder()
        var headDone = false
        val pid = java.util.concurrent.atomic.AtomicReference<Int?>(null)
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader().use { r ->
                    val buf = CharArray(8192)
                    while (true) {
                        val n = r.read(buf)
                        if (n < 0) break
                        if (!headDone) {
                            for (i in 0 until n) {
                                if (buf[i] == '\n' || head.length > 16) { headDone = true; break }
                                head.append(buf[i])
                            }
                            if (headDone) pid.set(head.toString().trim().toIntOrNull())
                        }
                        synchronized(out) {
                            if (tooLarge || out.length + n > maxChars) tooLarge = true else out.append(buf, 0, n)
                        }
                    }
                }
            }
        }.apply { isDaemon = true; start() }

        val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            pid.get()?.let { killTree(it) }
            process.destroyForcibly()
            reader.join(1_000)
            return TIMEOUT to withoutPid(synchronized(out) { out.toString() })
        }
        reader.join(2_000)
        val text = withoutPid(synchronized(out) { out.toString() })
        if (tooLarge) return TOO_LARGE to "output exceeds $maxChars chars"
        return process.exitValue() to text
    }

    /** Drops the pid line; a shell syntax error comes before it (nothing ran), and is kept whole. */
    private fun withoutPid(text: String): String =
        if (text.substringBefore('\n').trim().toIntOrNull() != null) text.substringAfter('\n', "") else text

    /**
     * Freezes [root] and its descendants with SIGSTOP (a stopped process cannot start another), looks again
     * for children started meanwhile, then SIGKILLs the whole frozen tree. `ps -A -o pid,ppid` works on
     * toybox and macOS.
     */
    private fun killTree(root: Int) {
        runCatching {
            val frozen = LinkedHashSet<Int>()
            for (round in 0 until 4) {
                val children = children()
                val tree = mutableListOf<Int>()
                fun walk(p: Int) { tree += p; children[p]?.forEach { walk(it) } }
                walk(root)
                val fresh = tree.filter { it !in frozen }
                if (fresh.isEmpty()) break
                signal("-STOP", fresh)
                frozen += fresh
            }
            signal("-9", frozen.toList())
        }
    }

    private fun children(): Map<Int, List<Int>> {
        val ps = ProcessBuilder("ps", "-A", "-o", "pid,ppid").redirectErrorStream(true).start()
        ps.outputStream.close()
        val children = HashMap<Int, MutableList<Int>>()
        ps.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                val p = line.trim().split(Regex("\\s+"))
                val pid = p.getOrNull(0)?.toIntOrNull() ?: return@forEach
                val ppid = p.getOrNull(1)?.toIntOrNull() ?: return@forEach
                children.getOrPut(ppid) { mutableListOf() } += pid
            }
        }
        ps.waitFor(2, TimeUnit.SECONDS)
        return children
    }

    private fun signal(sig: String, pids: List<Int>) {
        if (pids.isEmpty()) return
        val kill = ProcessBuilder(listOf("kill", sig) + pids.map { it.toString() }).redirectErrorStream(true).start()
        kill.outputStream.close()
        kill.waitFor(2, TimeUnit.SECONDS)
    }
}
