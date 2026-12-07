package app.mcleaner.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadResumeTest {
    @Test
    fun `partial content from where we stopped is appended`() {
        assertEquals(DownloadResume.Decision.APPEND, DownloadResume.decide(partBytes = 1000, code = 206, contentRange = "bytes 1000-4999/5000"))
    }

    @Test
    fun `a full answer or a range from the wrong place starts over`() {
        assertEquals(DownloadResume.Decision.RESTART, DownloadResume.decide(partBytes = 1000, code = 200, contentRange = null))
        // A 206 from another place cannot be written at offset 0: the part is dropped and fetched again whole.
        assertEquals(DownloadResume.Decision.DISCARD, DownloadResume.decide(partBytes = 1000, code = 206, contentRange = "bytes 0-4999/5000"))
        assertEquals(DownloadResume.Decision.RESTART, DownloadResume.decide(partBytes = 0, code = 200, contentRange = null))
    }

    @Test
    fun `range past the end means the part is already complete`() {
        assertEquals(DownloadResume.Decision.COMPLETE, DownloadResume.decide(partBytes = 5000, code = 416, contentRange = "bytes */5000"))
        // The file on GitHub was replaced by a smaller one: a 416 has no body, the part must go.
        assertEquals(DownloadResume.Decision.DISCARD, DownloadResume.decide(partBytes = 6000, code = 416, contentRange = "bytes */5000"))
    }

    @Test
    fun `other answers are errors`() {
        assertEquals(DownloadResume.Decision.FAIL, DownloadResume.decide(partBytes = 0, code = 404, contentRange = null))
        assertEquals(DownloadResume.Decision.FAIL, DownloadResume.decide(partBytes = 100, code = 500, contentRange = null))
    }

    @Test
    fun `only connection problems are worth another attempt`() {
        assertTrue(DownloadResume.retryable(java.net.SocketTimeoutException()))
        assertTrue(DownloadResume.retryable(java.net.SocketException("Connection reset")))
        assertTrue(DownloadResume.retryable(java.net.UnknownHostException()))
        assertTrue(DownloadResume.retryable(javax.net.ssl.SSLException("read error")))
        assertTrue(DownloadResume.retryable(HttpStatusException(503)))
        assertFalse(DownloadResume.retryable(HttpStatusException(404)))
        assertFalse(DownloadResume.retryable(java.io.FileNotFoundException("no access")))
        assertTrue(DownloadResume.retryable(PartDiscardedException()))
    }

    @Test
    fun `retries ride out about two minutes without network`() {
        val total = (1 until DownloadResume.ATTEMPTS).sumOf { DownloadResume.pauseMs(it) }
        assertTrue("total pause $total ms", total in 100_000L..180_000L)
    }
}
