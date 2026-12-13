package com.cheng.punchreminder.detection

import com.cheng.punchreminder.data.*
import com.cheng.punchreminder.service.CapturePoller
import com.cheng.punchreminder.testing.MemoryPrefs
import com.cheng.punchreminder.testing.StepClock
import com.cheng.punchreminder.widget.WidgetCaptureCheckPlanner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class EventBusinessDayTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val eventDay = LocalDate.of(2026, 6, 19)
    private val processingDay = eventDay.plusDays(1)
    private val event = Instant.parse("2026-06-19T18:59:59.999Z").toEpochMilli()
    private val after = Instant.parse("2026-06-19T19:00:00.001Z")
    private fun clock() = StepClock(listOf(after, after.plusMillis(1)), zone)
    private fun prefs() = MemoryPrefs(PunchState.empty(eventDay), armedUntil = event + 60_000)

    @Test fun lateSwipeWritesEventBusinessDayHistoryAndSamplesProcessingClockOnce() {
        val prefs = prefs()
        val clock = clock()
        assertEquals(PunchBucket.OTHER, PunchRecorder(prefs, clock).onSwipeDetected(event))
        assertHistorical(prefs)
        assertEquals(0L, prefs.getWidgetCaptureArmedUntil())
        assertEquals(1, clock.reads)
    }

    @Test fun latePollRecordUsesSameHistoricalWriteEntry() {
        val prefs = prefs()
        val clock = clock()
        val recorder = PunchRecorder(prefs, clock)
        val record = CapturePoller.recordsToApply(listOf(event), zone, prefs.getSettings(),
            recorder::isWorkday, recorder::isOnLeave).single()
        assertTrue(recorder.markPunched(record.bucket, record.eventAt).added)
        assertHistorical(prefs)
        assertEquals(1, clock.reads)
    }

    @Test fun lateFallbackRecordUsesSameHistoricalWriteEntry() {
        val prefs = prefs()
        val recorder = PunchRecorder(prefs, clock())
        assertTrue(WidgetCaptureCheckPlanner.shouldProcess(event + 60_000, prefs.getWidgetCaptureArmedUntil()))
        val record = CapturePoller.recordsToApply(listOf(event), zone, prefs.getSettings(),
            recorder::isWorkday, recorder::isOnLeave).single()
        assertTrue(recorder.markPunched(record.bucket, record.eventAt).added)
        assertHistorical(prefs)
    }

    @Test fun lateAlarmConfirmationRoutesSuppliedSlotToEventHistory() {
        val prefs = prefs()
        assertTrue(PunchRecorder(prefs, clock()).markPunched(Slot.EVENING, event).added)
        assertEquals(PunchState.empty(processingDay), prefs.getState())
        assertEquals(listOf(event), prefs.getDayRecord(eventDay)?.eveningPunchTimes)
    }

    @Test fun currentEventWritesCurrentState() {
        val prefs = prefs()
        val at = after.toEpochMilli()
        assertTrue(PunchRecorder(prefs, clock()).markPunched(PunchBucket.OTHER, at).added)
        assertEquals(PunchState.empty(processingDay).copy(otherPunchTimes = listOf(at)), prefs.getState())
        assertEquals(emptyList<Long>(), prefs.getDayRecord(eventDay)?.otherPunchTimes)
    }

    @Test fun deduplicationReadsOnlyTargetBusinessDayAndBucket() {
        val state = PunchState.empty(processingDay).copy(otherPunchTimes = listOf(event + 2))
        val prefs = MemoryPrefs(state)
        prefs.saveDayRecord(DayRecord(eventDay, emptyList(), emptyList(), listOf(event - 100_000)))
        val recorder = PunchRecorder(prefs, clock())
        assertTrue(recorder.markPunched(PunchBucket.OTHER, event).added)
        assertFalse(recorder.markPunched(PunchBucket.OTHER, event - 1).added)
        assertTrue(recorder.markPunched(PunchBucket.MORNING, event).added)
        assertEquals(state, prefs.getState())
        assertEquals(listOf(event - 100_000, event), prefs.getDayRecord(eventDay)?.otherPunchTimes)
        assertEquals(listOf(event), prefs.getDayRecord(eventDay)?.morningPunchTimes)
    }

    @Test fun swipeEligibilityUsesEventBusinessDayForWorkdaysAndLeave() {
        val settings = PunchSettings.default().copy(workdays = setOf(5))
        val prefs = MemoryPrefs(PunchState.empty(eventDay), settings,
            listOf(LeavePeriod("current", processingDay, processingDay, LeaveType.LEAVE)), event + 60_000)
        assertEquals(PunchBucket.OTHER, PunchRecorder(prefs, clock()).onSwipeDetected(event))
        assertHistorical(prefs)
        val leavePrefs = MemoryPrefs(PunchState.empty(eventDay), settings,
            listOf(LeavePeriod("event", eventDay, eventDay, LeaveType.LEAVE)), event + 60_000)
        assertNull(PunchRecorder(leavePrefs, clock()).onSwipeDetected(event))
        assertEquals(emptyList<Long>(), leavePrefs.getDayRecord(eventDay)?.otherPunchTimes)
        val restPrefs = MemoryPrefs(PunchState.empty(eventDay), settings.copy(workdays = setOf(6)), armedUntil = event + 60_000)
        assertNull(PunchRecorder(restPrefs, clock()).onSwipeDetected(event))
        assertEquals(emptyList<Long>(), restPrefs.getDayRecord(eventDay)?.otherPunchTimes)
    }

    private fun assertHistorical(prefs: MemoryPrefs) {
        assertEquals(PunchState.empty(processingDay), prefs.getState())
        assertEquals(listOf(event), prefs.getDayRecord(eventDay)?.otherPunchTimes)
    }
}
