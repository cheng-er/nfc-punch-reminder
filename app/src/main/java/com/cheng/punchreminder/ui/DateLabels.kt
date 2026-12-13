package com.cheng.punchreminder.ui

import com.cheng.punchreminder.data.LeavePeriod
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 界面用的日期文案工具(纯函数)。 */
internal object DateLabels {
    private val WEEKDAYS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    /** 月历表头、工作日选择用的单字星期(周一开头)。 */
    val WEEKDAY_SHORT = listOf("一", "二", "三", "四", "五", "六", "日")

    fun weekday(date: LocalDate): String = WEEKDAYS[date.dayOfWeek.value - 1]

    /** "9月30日";跨年(与 [today] 不同年)时带年份。 */
    fun monthDay(date: LocalDate, today: LocalDate? = null): String {
        val base = "${date.monthValue}月${date.dayOfMonth}日"
        return if (today != null && today.year != date.year) "${date.year}年$base" else base
    }

    /** "9月30日 周三"。 */
    fun monthDayWeek(date: LocalDate, today: LocalDate? = null): String =
        "${monthDay(date, today)} ${weekday(date)}"

    /** "10月1日–10月3日 · 共3天";单日为 "10月1日 · 共1天"。 */
    fun leaveRange(leave: LeavePeriod, today: LocalDate): String {
        val days = ChronoUnit.DAYS.between(leave.start, leave.end) + 1
        val range = if (leave.start == leave.end) {
            monthDay(leave.start, today)
        } else {
            "${monthDay(leave.start, today)}–${monthDay(leave.end, today)}"
        }
        return "$range · 共${days}天"
    }
}
