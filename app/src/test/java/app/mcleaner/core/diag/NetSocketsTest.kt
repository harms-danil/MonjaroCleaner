package app.mcleaner.core.diag

import org.junit.Assert.assertEquals
import org.junit.Test

class NetSocketsTest {
    private val tcp = """
          sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode
           0: 0100007F:13AD 00000000:0000 0A 00000000:00000000 00:00000000 00000000  2000        0 1234 1
           1: 0100007F:C350 0100007F:0017 02 00000001:00000000 01:00000100 00000002  1000        0 5678 1
           2: 0F02000A:D2F0 08080808:0035 01 00000000:00000000 00:00000000 00000000 10045        0 9999 1
    """.trimIndent()

    @Test
    fun `ipv4 sockets decoded with state and uid`() {
        val s = NetSockets.parse(tcp, "tcp")
        assertEquals(3, s.size)
        assertEquals(NetSocket("tcp", "127.0.0.1", 5037, "0.0.0.0", 0, "LISTEN", 2000), s[0])
        assertEquals(NetSocket("tcp", "127.0.0.1", 50000, "127.0.0.1", 23, "SYN_SENT", 1000), s[1])
        assertEquals(NetSocket("tcp", "10.0.2.15", 54000, "8.8.8.8", 53, "ESTABLISHED", 10045), s[2])
    }

    @Test
    fun `ipv6 mapped ipv4 is shown as ipv4`() {
        val line = """
              sl  local_address                         remote_address                        st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode
               0: 0000000000000000FFFF000002E8A8C0:CB42 0000000000000000FFFF00000679528C:01BB 08 00000000:00000020 00:00000000 00000000 10077        0 728901 1
        """.trimIndent()
        assertEquals(NetSocket("tcp6", "192.168.232.2", 52034, "140.82.121.6", 443, "CLOSE_WAIT", 10077), NetSockets.parse(line, "tcp6").single())
    }

    @Test
    fun `remote endpoints counted across samples`() {
        val a = NetSocket("tcp", "127.0.0.1", 1, "127.0.0.1", 23, "SYN_SENT", 1000)
        val b = a.copy(localPort = 2)
        val c = a.copy(remote = "8.8.8.8", remotePort = 53, state = "ESTABLISHED")
        assertEquals(listOf("127.0.0.1:23 SYN_SENT" to 2, "8.8.8.8:53 ESTABLISHED" to 1), NetSockets.remotes(listOf(a, b, c)))
    }

    @Test
    fun `a bound udp socket counts as listening`() {
        val udp = """
              sl  local_address rem_address   st tx_queue rx_queue tr tm->when ref pointer drops
             12: 00000000:0035 00000000:0000 07 00000000:00000000 00:00000000 00000000  1051        0 4321 2 0000000000000000 0
        """.trimIndent()
        assertEquals("LISTEN", NetSockets.parse(udp, "udp").single().state)
    }
}
