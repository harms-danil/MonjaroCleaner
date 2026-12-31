package app.mcleaner.core.policy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StuckCapturesTest {
    private val mspeed = "--immediate-mode -p -n -i eth0 -s 192 -U -w - ip and src host 198.18.34.1 and udp[8:4] = 0x00260020"
    private val mconfig = "tcpdump -i eth0 -s 192 -w - -U udp and src port 50500 and udp[8:2]=0x0026"
    private val none = emptyList<List<Int>>()

    private fun pids(ps: String) = StuckCaptures.read("    1     0 02:00:00 init second_stage\n$ps")!!.leftovers.map { it.pids }

    @Test
    fun keepsTheNewest_stopsOlderWithTheirShells() {
        val ps = """
             1469     913 01:03:52 tmp-mksh -c /system/xbin/tcpdump $mspeed
             1471    1469 01:03:52 tcpdump $mspeed
             2266     913    03:37 tmp-mksh -c /system/xbin/tcpdump $mspeed
             2271    2266    03:37 tcpdump $mspeed
            18625     913    01:06 tmp-mksh -c /system/xbin/tcpdump $mspeed
            18627   18625    01:06 tcpdump $mspeed
        """.trimIndent()
        assertEquals(listOf(listOf(1471, 1469), listOf(2271, 2266)), pids(ps))
    }

    @Test
    fun singleCopy_staysHoweverOld() {
        assertEquals(none, pids(" 2338 2331 2-01:18:57 $mconfig"))
    }

    @Test
    fun differentCommands_areNotCopiesOfEachOther() {
        assertEquals(none, pids(" 2338 2331 18:57 $mconfig\n 2271 2266 03:37 tcpdump $mspeed"))
    }

    @Test
    fun youngCopy_isLeftAlone() {
        assertEquals(listOf(listOf(4)), pids(" 2 9 00:05 $mconfig\n 3 9 00:59 $mconfig\n 4 9 01:00 $mconfig"))
    }

    @Test
    fun captureToFile_isNeverTouched() {
        val firmware = "tcpdump -i eth0 -s 0 -C 10 -W 30 -w /data/tcpdump/log.pcap"
        val ps = " 913 1 01:27:58 sh /vendor/bin/init.tcpdump.sh\n 1101 913 01:27:58 $firmware\n 1102 913 00:27:58 $firmware\n" +
            " 1200 1 01:00:00 sh -c $firmware"
        assertEquals(none, pids(ps))
    }

    @Test
    fun captureRedirectedToFile_isNeverTouched() {
        val script = "sh -c $mconfig > /data/trip.pcap"
        assertEquals(none, pids(" 10 1 18:57 $script\n 11 10 18:57 $mconfig\n 20 1 40:00 $script\n 21 20 40:00 $mconfig"))
    }

    /** `sh` runs the reading end in a copy of itself: the same command line, and no capture of its own. */
    @Test
    fun capturePipedToAReader_isNeverTouched() {
        val script = "sh -c $mconfig | while read x; do echo; done"
        assertEquals(none, pids(" 10 1 40:00 $script\n 11 10 40:00 $mconfig\n 12 10 40:00 $script"))
    }

    /** As on the car after the captures were killed: their shells stayed. */
    @Test
    fun shellWithoutItsCapture_isALeftover() {
        val ps = """
             1469     913 01:03:52 tmp-mksh -c /system/xbin/tcpdump $mspeed
            18625     913    01:06 tmp-mksh -c /system/xbin/tcpdump $mspeed
            18627   18625    01:06 tcpdump $mspeed
            18700     913    00:03 tmp-mksh -c /system/xbin/tcpdump $mspeed
        """.trimIndent()
        assertEquals(listOf(listOf(1469)), pids(ps))
    }

    /** MConfig+ starts its capture through a longer script and drops the errors: the copy is one, its shells leave by themselves. */
    @Test
    fun longerScript_onlyTheCaptureIsStopped() {
        val script = "sh -c cd / 2>/dev/null; $mconfig 2>/dev/null"
        val ps = " 10 1 18:57 tmp-mksh -c $script\n 11 10 18:57 $mconfig\n 20 1 40:00 tmp-mksh -c $script\n 21 20 40:00 $mconfig"
        assertEquals(listOf(listOf(21)), pids(ps))
    }

    @Test
    fun otherPrograms_areIgnored() {
        assertEquals(none, pids(" 30 1 40:00 frida-inject -p 7 -s tcpdump -w - x\n 31 1 40:00 logcat -s tcpdump\nps: bad line\n"))
    }

    @Test
    fun withoutRootOrWithoutPs_thereIsNoList() {
        assertNull(StuckCaptures.read(""))
        assertNull(StuckCaptures.read("ps: bad option"))
        assertEquals(StuckCaptures.Listing(setOf(1), emptyList()), StuckCaptures.read("    1     0 02:00:00 init"))
    }

    @Test
    fun stopCommand_onlyNumbers() {
        val copies = listOf(StuckCaptures.Copy(listOf(5, 4)), StuckCaptures.Copy(listOf(7, 4)))
        assertEquals("kill 5 4 7 2>/dev/null; true", StuckCaptures.stopCommand(copies, force = false))
        assertEquals("kill -9 5 4 7 2>/dev/null; true", StuckCaptures.stopCommand(copies, force = true))
    }

    @Test
    fun listCommand_doesNotFindItself() {
        assertTrue("tcpdump" !in StuckCaptures.LIST_COMMAND)
    }
}
