package app.mcleaner.core.update

/**
 * Downloads on the car network drop often. Each retry asks GitHub only for the rest of the file
 * (`Range: bytes=N-`) and appends, instead of starting from zero.
 */
object DownloadResume {
    /** RESTART: a full 200 body, written from zero. DISCARD: no usable body; drop the part and ask again. */
    enum class Decision { APPEND, RESTART, DISCARD, COMPLETE, FAIL }

    /** With [pauseMs] this rides out about two minutes without network (a tunnel, an underground car park). */
    const val ATTEMPTS = 8

    /** Pause after failed attempt [n]: 3, 5, 10, 15, then 30 s. */
    fun pauseMs(n: Int): Long = listOf(3_000L, 5_000L, 10_000L, 15_000L).getOrElse(n - 1) { 30_000L }

    private val range = Regex("""bytes (\d+)-\d+/\d+""")
    private val unsatisfied = Regex("""bytes \*/(\d+)""")

    /** What to do with an answer to a request sent with `Range: bytes=[partBytes]-` (or none when 0). */
    fun decide(partBytes: Long, code: Int, contentRange: String?): Decision = when (code) {
        200 -> Decision.RESTART
        206 -> if (range.find(contentRange.orEmpty())?.groupValues?.get(1)?.toLongOrNull() == partBytes) Decision.APPEND else Decision.DISCARD
        416 -> if (unsatisfied.find(contentRange.orEmpty())?.groupValues?.get(1)?.toLongOrNull() == partBytes) Decision.COMPLETE else Decision.DISCARD
        else -> Decision.FAIL
    }

    /** Network trouble and server hiccups (5xx, 429) are retried; missing files and local errors are not. */
    fun retryable(e: Throwable): Boolean = when (e) {
        is HttpStatusException -> e.code >= 500 || e.code == 429
        is PartDiscardedException -> true
        is java.io.FileNotFoundException -> false
        is java.net.SocketTimeoutException, is java.net.SocketException, is java.net.UnknownHostException,
        is javax.net.ssl.SSLException, is java.io.EOFException -> true
        is java.io.IOException -> e.javaClass == java.io.IOException::class.java && e.message?.contains("unexpected end", ignoreCase = true) == true
        else -> false
    }
}

/** The server's answer did not fit the saved part (the file was replaced): the part was deleted, try again. */
class PartDiscardedException : java.io.IOException("download part did not match the server's file, starting over")
