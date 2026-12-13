package com.cheng.punchreminder.accessibility

import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.LeaveType
import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.testing.MemoryPrefs
import com.cheng.punchreminder.testing.StepClock
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** V61-2 回归:无障碍钱包事件入口先翻天并刷新组件,再按原规则识别。 */
class WalletEventEntryTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    // 2026-06-19 09:00 Asia/Shanghai,周五。
    private val now = Instant.parse("2026-06-19T01:00:00Z")
    private val clock = Clock.fixed(now, zone)
    private val today = LocalDate.of(2026, 6, 19)
    private val yesterdayBothPunched = PunchState(LocalDate.of(2026, 6, 18), listOf(1_000L), listOf(2_000L))

    /** 模拟服务在锁外处理翻天信号,保留原测试的刷新次数断言。 */
    private fun handleAndRefresh(recorder: PunchRecorder, atMillis: Long, refresh: () -> Unit): PunchBucket? {
        val result = WalletEventEntry.handle(recorder, atMillis)
        if (result.rolledOver) refresh()
        return result.bucket
    }

    @Test fun unarmedBoundaryEntrySamplesOnceAndKeepsRolloverSignalConsistent() {
        val event = Instant.parse("2026-06-19T18:59:59.998Z")
        val before = Instant.parse("2026-06-19T18:59:59.999Z")
        val after = Instant.parse("2026-06-19T19:00:00.001Z")
        val step = StepClock(listOf(event, before, after), zone)
        val prefs = MemoryPrefs(PunchState(today, listOf(1L), listOf(2L)))
        var refreshes = 0
        val observedEvent = step.millis() // 对应服务在进入钱包入口前取得事件时间。
        assertNull(handleAndRefresh(PunchRecorder(prefs, step), observedEvent) {
            assertTrue(!Thread.holdsLock(prefs.dataLock))
            refreshes++
        })
        assertEquals(0, refreshes)
        assertEquals(today, prefs.getState().stateDate)
        assertEquals("事件采样一次、锁内处理采样一次,不再隐式读第三次", 2, step.reads)
    }

    @Test fun unarmedEntryAfterBoundaryReportsRolloverOutsideDataLock() {
        val after = Instant.parse("2026-06-19T19:00:00.001Z")
        val step = StepClock(listOf(after, after.plusMillis(1)), zone)
        val prefs = MemoryPrefs(PunchState(today, listOf(1L), listOf(2L)))
        var refreshes = 0
        assertNull(handleAndRefresh(PunchRecorder(prefs, step), after.toEpochMilli()) {
            assertTrue(!Thread.holdsLock(prefs.dataLock))
            refreshes++
        })
        assertEquals(1, refreshes)
        assertEquals(PunchState.empty(today.plusDays(1)), prefs.getState())
        assertEquals(1, step.reads)
    }

    @Test
    fun newDayWithoutArmedWindowReturnsNullButStillRefreshesWidget() {
        val prefs = MemoryPrefs(state = yesterdayBothPunched, armedUntil = 0L)
        var refreshes = 0

        val result = handleAndRefresh(PunchRecorder(prefs, clock), now.toEpochMilli()) { refreshes++ }

        assertNull(result)
        assertEquals(1, refreshes)
        assertEquals(PunchState.empty(today), prefs.getState())
    }

    @Test
    fun sameDayDoesNotRefreshWhenNothingRecorded() {
        val prefs = MemoryPrefs(state = PunchState.empty(today), armedUntil = 0L)
        var refreshes = 0

        val result = handleAndRefresh(PunchRecorder(prefs, clock), now.toEpochMilli()) { refreshes++ }

        assertNull(result)
        assertEquals(0, refreshes)
    }

    @Test
    fun newDayOnLeaveStillRefreshesAndDoesNotRecord() {
        val prefs = MemoryPrefs(
            state = yesterdayBothPunched,
            leaves = listOf(LeavePeriod("l", today, today, LeaveType.LEAVE)),
            armedUntil = now.toEpochMilli() + 60_000L
        )
        var refreshes = 0

        val result = handleAndRefresh(PunchRecorder(prefs, clock), now.toEpochMilli()) { refreshes++ }

        assertNull(result)
        assertEquals(1, refreshes)
        assertEquals(PunchState.empty(today), prefs.getState())
    }

    @Test
    fun armedWindowStillRecordsAsBefore() {
        val prefs = MemoryPrefs(state = PunchState.empty(today), armedUntil = now.toEpochMilli() + 60_000L)

        val result = handleAndRefresh(PunchRecorder(prefs, clock), now.toEpochMilli()) { }

        // 周五 09:00 已过上班截止 08:30、未到 18:00,按原规则记为"其他"。
        assertEquals(PunchBucket.OTHER, result)
        assertEquals(listOf(now.toEpochMilli()), prefs.getState().otherPunchTimes)
        assertEquals(0L, prefs.getWidgetCaptureArmedUntil())
    }

    @Test
    fun oldTimestampDoesNotRollBackNewerDay() {
        val prefs = MemoryPrefs(state = PunchState(today, listOf(1_000L), emptyList()))
        // 2026-06-19 00:29 仍属 6-18 业务日。
        val oldClock = Clock.fixed(Instant.parse("2026-06-18T16:29:00Z"), zone)
        var refreshes = 0

        handleAndRefresh(PunchRecorder(prefs, oldClock), oldClock.millis()) { refreshes++ }

        assertEquals(0, refreshes)
        assertEquals(today, prefs.getState().stateDate)
        assertTrue(prefs.getState().morningPunched)
    }
}
