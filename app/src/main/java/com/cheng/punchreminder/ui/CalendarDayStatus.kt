package com.cheng.punchreminder.ui

import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.LeaveType
import java.time.LocalDate

enum class CalendarDayStatus {
    DONE,
    PARTIAL,
    MISSED,
    LEAVE,
    OTHER,
    REST,
    TODAY_PENDING,
    FUTURE
}

fun classifyCalendarDay(
    date: LocalDate,
    today: LocalDate,
    record: DayRecord?,
    leave: LeavePeriod?,
    isWorkday: Boolean
): CalendarDayStatus {
    if (leave != null) {
        return when (leave.type) {
            LeaveType.LEAVE -> CalendarDayStatus.LEAVE
            LeaveType.OTHER -> CalendarDayStatus.OTHER
        }
    }
    if (date.isAfter(today)) return CalendarDayStatus.FUTURE
    if (date == today && record?.isComplete != true) return CalendarDayStatus.TODAY_PENDING
    if (!isWorkday) return CalendarDayStatus.REST
    if (record?.isComplete == true) return CalendarDayStatus.DONE
    if (record?.hasAny == true) return CalendarDayStatus.PARTIAL
    return CalendarDayStatus.MISSED
}
