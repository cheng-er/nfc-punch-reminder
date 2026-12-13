package com.cheng.punchreminder.ui

import com.cheng.punchreminder.alarm.MissedAlarmDispatcher
import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.testing.MemoryPrefs
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class RolloverRegressionTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val date = LocalDate.of(2026, 6, 20)
    private fun clock(now: LocalDateTime) = Clock.fixed(now.atZone(zone).toInstant(), zone)

    @Test fun upgradeBetweenOldAndNewRolloverKeepsNewerStoredStateAndHistory() {
        val state = PunchState(date, listOf(1L), listOf(2L))
        val prefs = MemoryPrefs(state)
        val history = com.cheng.punchreminder.data.DayRecord(date.minusDays(1), listOf(3L), listOf(4L))
        prefs.saveDayRecord(history)
        val processingClock = clock(date.atTime(2, 30))
        assertFalse(PunchRecorder(prefs, processingClock).ensureStateFresh())
        assertEquals(state, prefs.getState())
        assertEquals(history, prefs.getDayRecord(history.date))
    }

    @Test fun midnightThroughThreeNeverCatchesUpEveningAlarm() {
        for (minute in 0..180) {
            val now = date.atStartOfDay().plusMinutes(minute.toLong())
            val prefs = MemoryPrefs(PunchState.empty(date.minusDays(1)))
            assertNull("$now", MissedAlarmDispatcher.evaluate(prefs, clock(now)).slot)
        }
        val now = date.minusDays(1).atTime(23, 59, 59)
        assertEquals(Slot.EVENING, MissedAlarmDispatcher.evaluate(
            MemoryPrefs(PunchState.empty(now.toLocalDate())), clock(now)).slot)
    }

    @Test fun manualTwoThirtyBelongsToNextCalendarMorning() {
        val businessDate = date.minusDays(1)
        val prefs = MemoryPrefs(PunchState.empty(businessDate))
        val result = PunchEditor(prefs, clock(date.atTime(2, 59)))
            .add(businessDate, 150, PunchBucket.OTHER) as ManualPunchResult.Added
        assertEquals(date.atTime(2, 30).atZone(zone).toInstant().toEpochMilli(), result.punch.timeMillis)
        assertEquals(listOf(result.punch.timeMillis), prefs.getState().otherPunchTimes)
    }

    @Test fun uiRefreshWaitsForThreeOClock() {
        assertEquals(date.atTime(3, 0, 1), nextUiRefreshAt(date.atTime(2, 59), null))
        assertEquals(date.plusDays(1).atTime(3, 0, 1), nextUiRefreshAt(date.atTime(3, 0), null))
    }
}
