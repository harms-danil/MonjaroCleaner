package app.mcleaner.core.diag

import org.junit.Assert.assertEquals
import org.junit.Test

class LogDigestTest {
    private val log = """
        12-08 18:27:43.835  4051  5705 I conn    :  Can't connect to host!
        12-08 18:27:43.847  4051  5716 I conn    :  Can't connect to host!
        12-08 18:27:43.920  4051  7425 D MileageHandlerStartStopRunner: Has found new mileage state: 202.0
        12-08 18:27:44.120  4051  7425 D MileageHandlerStartStopRunner: Has found new mileage state: 203.5
        12-08 18:27:44.727  4051  6572 W GMCCheckPingService: Ping result: ok
    """.trimIndent()

    @Test
    fun `tags, threads and repeated messages`() {
        val d = LogDigest.of(log)
        assertEquals(5, d.lines)
        assertEquals(listOf("conn" to 2, "MileageHandlerStartStopRunner" to 2, "GMCCheckPingService" to 1), d.tags)
        assertEquals(
            listOf("conn: Can't connect to host!" to 2, "MileageHandlerStartStopRunner: Has found new mileage state: #" to 2, "GMCCheckPingService: Ping result: ok" to 1),
            d.messages,
        )
        assertEquals(mapOf(5705 to 1, 5716 to 1, 7425 to 2, 6572 to 1), d.threads)
        assertEquals(0.892, d.seconds, 0.001)
    }

    @Test
    fun `logs of two processes one after another give the full time span`() {
        val two = """
            12-08 18:27:50.000  4051  4051 I a: x
            12-08 18:27:52.000  4051  4051 I a: x
            12-08 18:27:40.000  4060  4060 I b: y
            12-08 18:27:45.000  4060  4060 I b: y
        """.trimIndent()
        assertEquals(12.0, LogDigest.of(two).seconds, 0.001)
    }
}
