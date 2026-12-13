package com.cheng.punchreminder.service

import com.cheng.punchreminder.data.*
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.detection.PunchWriteResult
import com.cheng.punchreminder.testing.MemoryPrefs
import com.cheng.punchreminder.testing.StepClock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class CaptureRecordApplierTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val date = LocalDate.of(2026, 6, 20)
    private val event = Instant.parse("2026-06-19T18:59:59.999Z").toEpochMilli()
    private val after = Instant.parse("2026-06-19T19:00:00.001Z")
    private fun clock() = StepClock(listOf(after, after.plusMillis(1)), zone)

    @Test fun duplicateWriteReturnsRolloverWithoutAddingAndSamplesOnce() {
        val prefs = MemoryPrefs(PunchState.empty(date.minusDays(1)).copy(otherPunchTimes = listOf(event - 59_999)))
        val clock = clock()
        val result = PunchRecorder(prefs, clock).markPunched(PunchBucket.OTHER, event)
        assertEquals(PunchWriteResult(added = false, rolledOver = true), result)
        assertEquals(1, clock.reads)
        assertEquals(PunchState.empty(date), prefs.getState())
        assertEquals(listOf(event - 59_999), prefs.getDayRecord(date.minusDays(1))?.otherPunchTimes)
    }

    @Test fun fallbackDuplicateBatchRetainsFirstRolloverAndRefreshesOnceOutsideLock() {
        val prefs = MemoryPrefs(PunchState.empty(date.minusDays(1)).copy(otherPunchTimes = listOf(event - 59_999)))
        val clock = clock()
        val recorder = PunchRecorder(prefs, clock)
        val records = CapturePoller.recordsToApply(listOf(event, event - 1), zone,
            prefs.getSettings(), recorder::isWorkday, recorder::isOnLeave)
        val result = CaptureRecordApplier.apply(records, recorder)
        assertFalse(result.added)
        assertTrue(result.rolledOver)
        var refreshes = 0
        result.refreshWidgetIfNeeded(captureEnded = true) {
            assertFalse(Thread.holdsLock(prefs.dataLock))
            refreshes++
        }
        assertEquals(1, refreshes)
        assertEquals(2, clock.reads)
    }

    @Test fun addedAndRolloverAndCaptureEndPublishOnceAfterArmedIsCleared() {
        val prefs = MemoryPrefs(PunchState.empty(date.minusDays(1)), armedUntil = event + 60_000)
        val recorder = PunchRecorder(prefs, clock())
        val records = listOf(CapturePollRecord(PunchBucket.OTHER, event),
            CapturePollRecord(PunchBucket.OTHER, after.toEpochMilli()))
        val result = CaptureRecordApplier.apply(records, recorder)
        assertTrue(result.added)
        assertTrue(result.rolledOver)
        assertEquals(records.last(), result.lastAdded)
        prefs.setWidgetCaptureArmedUntil(0L)
        var refreshes = 0
        result.refreshWidgetIfNeeded(captureEnded = true) {
            assertFalse(Thread.holdsLock(prefs.dataLock))
            assertEquals(0L, prefs.getWidgetCaptureArmedUntil())
            refreshes++
        }
        assertEquals(1, refreshes)
        assertEquals(listOf(event), prefs.getDayRecord(date.minusDays(1))?.otherPunchTimes)
        assertEquals(listOf(after.toEpochMilli()), prefs.getState().otherPunchTimes)
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(date))
    }

    @Test fun addedRecordInvokesOnAddedOnceOutsideDataLock() {
        val prefs = MemoryPrefs(PunchState.empty(date))
        var calls = 0
        val result = CaptureRecordApplier.apply(
            listOf(CapturePollRecord(PunchBucket.OTHER, after.toEpochMilli())),
            PunchRecorder(prefs, clock()),
            onAdded = {
                assertFalse(Thread.holdsLock(prefs.dataLock))
                calls++
            }
        )
        assertTrue(result.added)
        assertEquals(1, calls)
    }

    @Test fun noAddedRecordDoesNotInvokeOnAdded() {
        val prefs = MemoryPrefs(PunchState.empty(date).copy(otherPunchTimes = listOf(after.toEpochMilli())))
        val result = CaptureRecordApplier.apply(
            listOf(CapturePollRecord(PunchBucket.OTHER, after.toEpochMilli())),
            PunchRecorder(prefs, clock()),
            onAdded = { fail("无新增时不应回调") }
        )
        assertFalse(result.added)
    }

    @Test fun sameDayNewRecordRefreshesWithoutRollover() {
        val prefs = MemoryPrefs(PunchState.empty(date))
        val result = CaptureRecordApplier.apply(listOf(CapturePollRecord(PunchBucket.OTHER, after.toEpochMilli())),
            PunchRecorder(prefs, clock()))
        assertTrue(result.added)
        assertFalse(result.rolledOver)
        var refreshes = 0
        result.refreshWidgetIfNeeded { refreshes++ }
        assertEquals(1, refreshes)
    }

    @Test fun sameDayDuplicateDuringOngoingCaptureDoesNotRefresh() {
        val prefs = MemoryPrefs(PunchState.empty(date).copy(otherPunchTimes = listOf(after.toEpochMilli())))
        val result = CaptureRecordApplier.apply(listOf(CapturePollRecord(PunchBucket.OTHER, after.toEpochMilli())),
            PunchRecorder(prefs, clock()))
        assertFalse(result.added)
        assertFalse(result.rolledOver)
        result.refreshWidgetIfNeeded { fail("未翻天、未新增、窗口未关闭时不应刷新") }
    }

    @Test fun endingEmptyCaptureStillRefreshesOnceWithoutReadingProcessingClock() {
        val prefs = MemoryPrefs(PunchState.empty(date))
        val clock = clock()
        val result = CaptureRecordApplier.apply(emptyList(), PunchRecorder(prefs, clock))
        assertFalse(result.added)
        assertFalse(result.rolledOver)
        var refreshes = 0
        result.refreshWidgetIfNeeded(captureEnded = true) { refreshes++ }
        assertEquals(1, refreshes)
        assertEquals(0, clock.reads)
    }
}
