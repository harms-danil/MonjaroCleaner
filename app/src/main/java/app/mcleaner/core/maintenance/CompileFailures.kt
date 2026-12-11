package app.mcleaner.core.maintenance

/**
 * Apps Android refused to compile («could not be compiled»): package → its `lastUpdateTime` at that moment.
 * Android refuses them again on every run, so they are left out of the plan until the app is updated.
 */
object CompileFailures {
    /** Android 9 answers a refused app with «Failure: package X could not be compiled» and exit code 1. */
    fun isRefusal(code: Int, out: String): Boolean = code == 1 && "could not be compiled" in out

    fun encode(failures: Map<String, Long>): Set<String> = failures.mapTo(HashSet()) { (pkg, t) -> "$pkg|$t" }

    fun decode(saved: Set<String>): Map<String, Long> = saved.mapNotNull { s ->
        val pkg = s.substringBefore('|', "")
        val t = s.substringAfter('|', "").toLongOrNull()
        if (pkg.isEmpty() || t == null) null else pkg to t
    }.toMap()

    /** Failed on the install that is there now. [updatedAt]: the app's `lastUpdateTime`, null when not installed. */
    fun skipped(failures: Map<String, Long>, updatedAt: (String) -> Long?): Set<String> =
        failures.filter { (pkg, t) -> updatedAt(pkg) == t }.keys

    /**
     * After a run. [results]: true — compiled, false — refused by Android; other errors (Shizuku gone, timeout)
     * are left out, so they neither hide an app nor forget a refusal. Updated or removed apps are dropped.
     */
    fun update(failures: Map<String, Long>, results: Map<String, Boolean>, updatedAt: (String) -> Long?): Map<String, Long> {
        val out = failures.filter { (pkg, t) -> updatedAt(pkg) == t && results[pkg] != true }.toMutableMap()
        for ((pkg, ok) in results) {
            if (!ok) updatedAt(pkg)?.let { out[pkg] = it }
        }
        return out
    }
}
