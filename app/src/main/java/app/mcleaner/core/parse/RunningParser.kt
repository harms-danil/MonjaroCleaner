package app.mcleaner.core.parse

/**
 * `ps -A -o NAME`: which apps have a process right now. Takes tens of milliseconds, while `dumpsys meminfo`
 * takes 4–11 s on the head unit — enough when only «is it running» matters (Boost, the Close button).
 * `pkg:sub` processes count for `pkg`; system_server is the "android" package.
 */
object RunningParser {
    fun packages(out: String, installed: Set<String>): Set<String> = out.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && it != "NAME" }
        .map { name -> if (name == "system_server") "android" else name.substringBefore(':') }
        .filter { it in installed }
        .toSet()
}
