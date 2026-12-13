package com.cheng.punchreminder.data

import com.cheng.punchreminder.testing.MemorySharedPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticLogTest {
    @Test
    fun appendWritesNewestFirstAndSnapshotReadsBack() {
        val store = MemorySharedPrefs()
        var tick = 1_000L
        val log = DiagnosticLog(store.prefs) { tick }

        log.append("alarm", "第一条")
        tick = 2_000L
        log.append("capture", "第二条")

        assertEquals(
            listOf(
                DiagnosticLog.Entry(2_000L, "capture", "第二条"),
                DiagnosticLog.Entry(1_000L, "alarm", "第一条")
            ),
            log.snapshot()
        )
        assertEquals(2, store.applies)
    }

    @Test
    fun ringKeepsOnlyNewestEntriesAcrossInstances() {
        val store = MemorySharedPrefs()
        var tick = 0L
        val log = DiagnosticLog(store.prefs) { tick }

        repeat(DiagnosticLog.MAX_ENTRIES + 20) { index ->
            tick = index.toLong()
            log.append("t", "msg-$index")
        }

        val entries = log.snapshot()
        assertEquals(DiagnosticLog.MAX_ENTRIES, entries.size)
        assertEquals(DiagnosticLog.Entry(219L, "t", "msg-219"), entries.first())
        assertEquals(DiagnosticLog.Entry(20L, "t", "msg-20"), entries.last())

        // 同一份底层文件由另一个实例读取(应用重启场景)。
        assertEquals(entries, DiagnosticLog(store.prefs) { 0L }.snapshot())
    }

    @Test
    fun corruptStoredTextReadsAsEmptyAndClearRemovesEverything() {
        val store = MemorySharedPrefs("entries" to "{oops")
        val log = DiagnosticLog(store.prefs) { 5L }

        assertTrue(log.snapshot().isEmpty())
        log.append("boot", "开机")
        assertEquals(listOf(DiagnosticLog.Entry(5L, "boot", "开机")), log.snapshot())

        log.clear()
        assertTrue(log.snapshot().isEmpty())
        assertTrue(store.values.isEmpty())
    }
}
