package com.cheng.punchreminder.ui

import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.WorkSchedule
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

fun businessToday(now: LocalDateTime): LocalDate =
    WorkSchedule.businessDate(now.toLocalDate(), now.hour * 60 + now.minute)

fun classifyToday(today: LocalDate, settings: PunchSettings, leaves: List<LeavePeriod>): TodayKind {
    val leave = leaves.firstOrNull { it.covers(today) }
    return when {
        leave != null -> TodayKind.OnLeave(leave.type)
        today.dayOfWeek.value !in settings.workdays -> TodayKind.RestDay
        else -> TodayKind.Workday
    }
}

data class MonthOverview(val statuses: Map<LocalDate, CalendarDayStatus>, val summary: MonthSummary) {
    companion object {
        fun calculate(
            month: YearMonth,
            today: LocalDate,
            settings: PunchSettings,
            history: Map<LocalDate, DayRecord>,
            leaves: List<LeavePeriod>
        ): MonthOverview {
            val statuses = (1..month.lengthOfMonth()).associate { day ->
                val date = month.atDay(day)
                date to classifyCalendarDay(date, today, history[date],
                    leaves.firstOrNull { it.covers(date) }, date.dayOfWeek.value in settings.workdays)
            }
            val counts = statuses.values.groupingBy { it }.eachCount()
            return MonthOverview(statuses, MonthSummary(
                done = counts[CalendarDayStatus.DONE] ?: 0,
                partial = counts[CalendarDayStatus.PARTIAL] ?: 0,
                missed = counts[CalendarDayStatus.MISSED] ?: 0,
                leave = (counts[CalendarDayStatus.LEAVE] ?: 0) + (counts[CalendarDayStatus.OTHER] ?: 0)
            ))
        }
    }
}
