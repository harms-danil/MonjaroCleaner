package app.mcleaner.core.diag

/** Ties between apps from the activity manager: what an app is bound to and who is bound to it. */
object AppLinks {
    private val connection = Regex("""ConnectionRecord\{\w+ u\d+ (?:[!A-Z]+ )*([\w.]+/[\w.$]+)""")
    private val provider = Regex("""^\s*-\s*\w+/([\w.]+/[\w.$]+)->""")
    private val service = Regex("""\* ServiceRecord\{\w+ u\d+ ([\w.]+/[\w.$]+)\}""")
    private val client = Regex("""Client AppBindRecord\{\w+ ProcessRecord\{\w+ \d+:([\w.:]+)/""")

    /** From `dumpsys activity processes <pkg>`: services it binds to and providers it reads, other apps only. */
    fun uses(processes: String, self: String): List<String> {
        val out = LinkedHashSet<String>()
        for (line in processes.lineSequence()) {
            (connection.find(line) ?: provider.find(line))?.groupValues?.get(1)
                ?.takeIf { it.substringBefore('/') != self }?.let { out += it }
        }
        return out.toList()
    }

    /** From `dumpsys activity services <pkg>`: its running services. */
    fun services(dump: String): List<String> = dump.lineSequence().mapNotNull { service.find(it)?.groupValues?.get(1) }.distinct().toList()

    /** From `dumpsys activity services <pkg>`: processes bound to its services (they depend on it). */
    fun clients(dump: String, self: String): List<String> = dump.lineSequence()
        .mapNotNull { client.find(it)?.groupValues?.get(1)?.substringBefore(':') }
        .filter { it != self }.distinct().toList()
}
