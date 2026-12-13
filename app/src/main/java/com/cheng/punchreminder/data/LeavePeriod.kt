package com.cheng.punchreminder.data

import java.time.LocalDate

/** 一段"不用刷卡"的时间(休假/其他),含起止日期(含端点)。 */
data class LeavePeriod(
    val id: String,
    val start: LocalDate,
    val end: LocalDate,
    val type: LeaveType
) {
    fun covers(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)
}
