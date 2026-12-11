package app.mcleaner.data

import app.mcleaner.core.cpu.CpuHistory
import app.mcleaner.core.cpu.CpuInterval
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CpuHistoryStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun iv(up: Long) = CpuInterval(1, up, 300_000, mapOf("a:x" to 1.5), listOf(10.0))

    @Test
    fun `append then load in order`() = runTest {
        val f = File(tmp.root, "cpu.jsonl")
        val store = CpuHistoryStore(f)
        store.append(iv(1))
        store.append(iv(2))
        assertEquals(listOf(iv(1), iv(2)), CpuHistoryStore(f).load())
    }

    @Test
    fun `torn last line is skipped`() = runTest {
        val f = File(tmp.root, "cpu.jsonl")
        CpuHistoryStore(f).append(iv(1))
        f.appendText("{\"u\":1")
        assertEquals(listOf(iv(1)), CpuHistoryStore(f).load())
    }

    @Test
    fun `compacts beyond limit`() = runTest {
        val f = File(tmp.root, "cpu.jsonl")
        val store = CpuHistoryStore(f)
        repeat(CpuHistory.MAX_RECORDS + 289) { store.append(iv(it.toLong())) }
        val loaded = CpuHistoryStore(f).load()
        assertEquals(CpuHistory.MAX_RECORDS, loaded.size)
        assertEquals((CpuHistory.MAX_RECORDS + 288).toLong(), loaded.last().endUptimeMs)
    }

    @Test
    fun `append after torn line keeps new record`() = runTest {
        val f = File(tmp.root, "cpu.jsonl")
        CpuHistoryStore(f).append(iv(1))
        f.appendText("{\"u\":1")
        CpuHistoryStore(f).append(iv(2))
        assertEquals(listOf(iv(1), iv(2)), CpuHistoryStore(f).load())
    }
}
