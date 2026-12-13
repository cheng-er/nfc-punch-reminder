package com.cheng.punchreminder.widget

import com.cheng.punchreminder.data.*
import com.cheng.punchreminder.testing.MemoryPrefs
import com.cheng.punchreminder.testing.StepClock
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WidgetSingleSampleTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val friday = LocalDate.of(2026, 6, 19)
    private val before = Instant.parse("2026-06-19T18:59:59.999Z")
    private val after = Instant.parse("2026-06-19T19:00:00.001Z")

    @Test fun boundaryFaceUsesOneSampleForDateAndStamps() {
        val prefs = MemoryPrefs(PunchState(friday, listOf(1L), listOf(2L)),
            PunchSettings.default().copy(workdays = setOf(5)))
        val clock = StepClock(listOf(before, after), zone)
        var face: PunchWidgetFace? = null
        WidgetPublishChannel.publish({ WidgetFaceReader.current(prefs, clock) }, { face = it })
        assertEquals(PunchWidgetFace.Stamps.Pair(true, true), face?.stamps)
        assertEquals(friday, prefs.getState().stateDate)
        assertEquals(1, clock.reads)
    }

    @Test fun afterRolloverFaceDropsYesterdayStampsUsingOneSample() {
        val prefs = MemoryPrefs(PunchState(friday, listOf(1L), listOf(2L)))
        val clock = StepClock(listOf(after, after.plusMillis(1)), zone)
        assertEquals(PunchWidgetFace.Stamps.Pair(false, false), WidgetFaceReader.current(prefs, clock).stamps)
        assertEquals(friday.plusDays(1), prefs.getState().stateDate)
        assertEquals(1, clock.reads)
    }

    @Test fun allFaceReadsAndClockSampleHoldDataLockButPublishingDoesNot() {
        val stored = MemoryPrefs(PunchState.empty(friday))
        fun checkLocked() = assertTrue("卡面读取必须处于同一数据临界区", Thread.holdsLock(stored.dataLock))
        val prefs = object : Prefs by stored {
            override fun getSettings(): PunchSettings { checkLocked(); return stored.getSettings() }
            override fun getState(): PunchState { checkLocked(); return stored.getState() }
            override fun getLeaves(): List<LeavePeriod> { checkLocked(); return stored.getLeaves() }
            override fun getWidgetCaptureArmedUntil(): Long { checkLocked(); return stored.getWidgetCaptureArmedUntil() }
        }
        val clock = object : Clock() {
            override fun getZone(): ZoneId = this@WidgetSingleSampleTest.zone
            override fun withZone(zone: ZoneId): Clock = error("unused")
            override fun instant(): Instant { checkLocked(); return before }
        }
        WidgetPublishChannel.publish({ WidgetFaceReader.current(prefs, clock) }) {
            assertFalse("发布必须释放数据锁", Thread.holdsLock(prefs.dataLock))
        }
    }
}
