package com.cheng.punchreminder.ui

import com.cheng.punchreminder.alarm.ScheduleCalculator
import com.cheng.punchreminder.data.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class BackendDatesTest {
    private val settings = PunchSettings.default()
    private val calculator = ScheduleCalculator(ZoneId.of("Asia/Shanghai"))
    private fun at(text: String) = LocalDateTime.parse(text)
    private fun leave(start: LocalDate, end: LocalDate = start, type: LeaveType = LeaveType.LEAVE) =
        LeavePeriod("leave", start, end, type)

    @Test fun todayUsesBusinessDateAtMonthYearAndLeapBoundaries() {
        for (text in listOf("2027-01-01", "2026-10-01", "2024-03-01")) {
            val date = LocalDate.parse(text)
            assertEquals(date.minusDays(1), businessToday(date.atTime(2, 59, 59)))
            assertEquals(date, businessToday(date.atTime(3, 0)))
        }
    }

    @Test fun leaveIncludingOtherTakesPriorityOverRestDay() {
        val today = LocalDate.of(2026, 10, 4)
        val rest = settings.copy(workdays = setOf(1))
        assertEquals(TodayKind.RestDay, classifyToday(today, rest, emptyList()))
        assertEquals(TodayKind.OnLeave(LeaveType.OTHER), classifyToday(today, rest,
            listOf(leave(today, type = LeaveType.OTHER))))
        assertEquals(TodayKind.OnLeave(LeaveType.LEAVE), classifyToday(today, settings, listOf(leave(today))))
        assertEquals(TodayKind.Workday, classifyToday(today, settings, emptyList()))
    }

    @Test fun nextSkipsPunchedSlotsButNotOtherOrStaleState() {
        val now = at("2026-09-30T08:00:00")
        val today = now.toLocalDate()
        val state = PunchState.empty(today).copy(morningPunchTimes = listOf(1L))
        assertEquals(NextReminder(Slot.EVENING, today.atTime(18, 30)),
            NextReminderText.next(settings, now, calculator, state = state))
        assertEquals(NextReminder(Slot.MORNING, today.atTime(8, 25)),
            NextReminderText.next(settings, now, calculator, state = state.copy(stateDate = today.minusDays(1))))
        assertEquals(Slot.MORNING, NextReminderText.next(settings, now, calculator,
            state = PunchState.empty(today).copy(otherPunchTimes = listOf(1L)))?.slot)
        assertEquals(today.plusDays(1).atTime(8, 25), NextReminderText.next(settings, now, calculator,
            state = state.copy(eveningPunchTimes = listOf(2L)))?.at)
    }

    @Test fun nextSkipsLeaveOtherAndNonWorkdaysAcrossYear() {
        val now = at("2026-12-31T23:59:00")
        val start = LocalDate.of(2027, 1, 1)
        val leaves = listOf(leave(start), leave(start.plusDays(1), type = LeaveType.OTHER))
        assertEquals(NextReminder(Slot.MORNING, at("2027-01-04T08:25:00")),
            NextReminderText.next(settings.copy(workdays = setOf(1, 2, 3, 4, 5)), now, calculator, leaves))
    }

    @Test fun sundayUsesFourThirtyDeadlineAndConfiguredLead() {
        val now = at("2026-10-04T14:00:00")
        assertEquals(at("2026-10-04T14:25:00"), NextReminderText.next(settings, now, calculator)?.at)
        assertEquals(at("2026-10-04T18:30:00"),
            NextReminderText.next(settings, at("2026-10-04T14:25:00"), calculator)?.at)
    }

    @Test fun nextIsStrictlyFutureAndCrossesLeapMonthAtRollover() {
        assertEquals(at("2024-02-29T08:25:00"),
            NextReminderText.next(settings, at("2024-02-29T00:29:00"), calculator)?.at)
        assertEquals(at("2024-03-01T08:25:00"),
            NextReminderText.next(settings, at("2024-02-29T18:30:00"), calculator)?.at)
    }

    @Test fun emptyWorkdaysAndFourHundredDaysOfLeaveReturnNull() {
        val now = at("2026-09-30T08:00:00")
        assertNull(NextReminderText.next(settings.copy(workdays = emptySet()), now, calculator))
        assertNull(NextReminderText.next(settings, now, calculator,
            listOf(leave(now.toLocalDate(), now.toLocalDate().plusDays(400)))))
        assertNotNull(NextReminderText.next(settings, now, calculator,
            listOf(leave(now.toLocalDate(), now.toLocalDate().plusDays(398)))))
    }

    @Test fun labelsUseCalendarDatesChineseWeekdaysAndYearBoundaries() {
        val now = at("2026-09-30T08:00:00")
        assertEquals("今天 08:25", NextReminderText.dateLabel(now, now.withHour(8).withMinute(25)))
        assertEquals("明天 18:30", NextReminderText.dateLabel(now, at("2026-10-01T18:30:00")))
        assertEquals("10月2日 周五 08:25", NextReminderText.dateLabel(now, at("2026-10-02T08:25:00")))
        assertEquals("明天 08:25", NextReminderText.dateLabel(at("2026-12-31T23:59:00"), at("2027-01-01T08:25:00")))
        assertEquals("今天 08:25", NextReminderText.dateLabel(at("2026-10-01T00:29:00"), at("2026-10-01T08:25:00")))
        val names = listOf("一", "二", "三", "四", "五", "六", "日")
        names.forEachIndexed { index, name ->
            assertTrue(NextReminderText.dateLabel(now, at("2026-10-05T08:25:00").plusDays(index.toLong())).contains("周$name"))
        }
    }

    @Test fun countdownHandlesMinuteHourAndOverDayBoundaries() {
        val now = at("2026-09-30T08:00:00")
        for (seconds in listOf(-1L, 0L, 59L))
            assertEquals("不到 1 分钟", NextReminderText.countdown(now, now.plusSeconds(seconds)))
        assertEquals("还有 1 分钟", NextReminderText.countdown(now, now.plusMinutes(1)))
        assertEquals("还有 59 分钟", NextReminderText.countdown(now, now.plusMinutes(59)))
        assertEquals("还有 1 小时", NextReminderText.countdown(now, now.plusMinutes(60)))
        assertEquals("还有 1 小时 1 分", NextReminderText.countdown(now, now.plusSeconds(3699)))
        assertEquals("还有 25 小时 2 分", NextReminderText.countdown(now, now.plusMinutes(1502)))
    }

    @Test fun limitsAndNormalizationUseSameBoundsEvenForInvalidDeadlines() {
        for (morning in listOf(-1, 60, 61, 510, 1079, 2000)) {
            for (evening in listOf(-1, 1080, 1110, 1439, 2000)) {
                val input = settings.copy(morningDeadlineMin = morning, eveningDeadlineMin = evening,
                    morningPreNotifyMin = 9999, eveningPreNotifyMin = 9999)
                val normalized = ScheduleSettingsPolicy.normalize(input)
                assertEquals(normalized.morningPreNotifyMin, ScheduleSettingsPolicy.morningPreNotifyMax(input))
                assertEquals(normalized.eveningPreNotifyMin, ScheduleSettingsPolicy.eveningPreNotifyMax(input))
            }
        }
        assertEquals(150, ScheduleSettingsPolicy.morningPreNotifyMax(settings))
        assertEquals(30, ScheduleSettingsPolicy.eveningPreNotifyMax(settings))
    }

    @Test fun monthOverviewIncludesLeapDayAndCountsOnlyStatuses() {
        val today = LocalDate.of(2024, 2, 29)
        val month = YearMonth.from(today)
        val history = mapOf(
            month.atDay(1) to DayRecord(month.atDay(1), listOf(1L), listOf(2L)),
            month.atDay(2) to DayRecord(month.atDay(2), listOf(3L), emptyList()),
            month.atDay(3) to DayRecord(month.atDay(3), emptyList(), emptyList(), listOf(4L)))
        val result = MonthOverview.calculate(month, today, settings, history,
            listOf(leave(month.atDay(4)), leave(month.atDay(5), type = LeaveType.OTHER)))
        assertEquals(29, result.statuses.size)
        assertEquals(CalendarDayStatus.TODAY_PENDING, result.statuses[today])
        assertEquals(MonthSummary(1, 2, 23, 2), result.summary)
    }

    @Test fun monthOverviewMatchesClassifierAcrossPastFutureAndRestMonths() {
        val today = LocalDate.of(2026, 12, 31)
        val rest = settings.copy(workdays = setOf(1, 2, 3, 4, 5))
        val leaves = listOf(leave(LocalDate.of(2027, 1, 1)))
        for (month in listOf(YearMonth.of(2026, 11), YearMonth.from(today), YearMonth.of(2027, 1))) {
            val result = MonthOverview.calculate(month, today, rest, emptyMap(), leaves)
            assertEquals(month.lengthOfMonth(), result.statuses.size)
            result.statuses.forEach { (date, status) ->
                assertEquals(classifyCalendarDay(date, today, null, leaves.firstOrNull { it.covers(date) },
                    date.dayOfWeek.value in rest.workdays), status)
            }
            assertEquals(result.statuses.values.count { it == CalendarDayStatus.MISSED }, result.summary.missed)
        }
    }
}
