package com.cheng.punchreminder.ui

import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.LeaveType
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarDayStatusTest {
    private val today: LocalDate = LocalDate.of(2026, 6, 20)

    @Test
    fun leaveStatusHasHighestPriority() {
        val date = LocalDate.of(2026, 6, 21)
        val leave = LeavePeriod(
            id = "leave",
            start = date,
            end = date,
            type = LeaveType.OTHER
        )

        val status = classifyCalendarDay(
            date = date,
            today = today,
            record = fullRecord(date),
            leave = leave,
            isWorkday = true
        )

        assertEquals(CalendarDayStatus.OTHER, status)
    }

    @Test
    fun futureDateIsBlankWhenNotOnLeave() {
        val status = classifyCalendarDay(
            date = LocalDate.of(2026, 6, 21),
            today = today,
            record = null,
            leave = null,
            isWorkday = true
        )

        assertEquals(CalendarDayStatus.FUTURE, status)
    }

    @Test
    fun todayWithoutBothPunchesIsPendingNotMissed() {
        val status = classifyCalendarDay(
            date = today,
            today = today,
            record = DayRecord(today, morningPunchTimes = listOf(1_000L), eveningPunchTimes = emptyList()),
            leave = null,
            isWorkday = true
        )

        assertEquals(CalendarDayStatus.TODAY_PENDING, status)
    }

    @Test
    fun nonWorkdayIsRestAfterTodayAndFutureChecks() {
        val date = LocalDate.of(2026, 6, 19)

        val status = classifyCalendarDay(
            date = date,
            today = today,
            record = null,
            leave = null,
            isWorkday = false
        )

        assertEquals(CalendarDayStatus.REST, status)
    }

    @Test
    fun pastWorkdayWithBothPunchesIsDone() {
        val date = LocalDate.of(2026, 6, 19)

        val status = classifyCalendarDay(
            date = date,
            today = today,
            record = fullRecord(date),
            leave = null,
            isWorkday = true
        )

        assertEquals(CalendarDayStatus.DONE, status)
    }

    @Test
    fun pastWorkdayWithOnePunchIsPartial() {
        val date = LocalDate.of(2026, 6, 19)

        val status = classifyCalendarDay(
            date = date,
            today = today,
            record = DayRecord(date, morningPunchTimes = listOf(1_000L), eveningPunchTimes = emptyList()),
            leave = null,
            isWorkday = true
        )

        assertEquals(CalendarDayStatus.PARTIAL, status)
    }

    @Test
    fun pastWorkdayWithNoPunchesIsMissed() {
        val date = LocalDate.of(2026, 6, 19)

        val status = classifyCalendarDay(
            date = date,
            today = today,
            record = null,
            leave = null,
            isWorkday = true
        )

        assertEquals(CalendarDayStatus.MISSED, status)
    }

    @Test
    fun pastWorkdayBeforeTrackingStartStillCountsAsMissed() {
        val date = LocalDate.of(2026, 6, 1)

        val status = classifyCalendarDay(
            date = date,
            today = today,
            record = null,
            leave = null,
            isWorkday = true
        )

        assertEquals(CalendarDayStatus.MISSED, status)
    }

    private fun fullRecord(date: LocalDate): DayRecord {
        return DayRecord(
            date = date,
            morningPunchTimes = listOf(1_000L),
            eveningPunchTimes = listOf(2_000L)
        )
    }
}
