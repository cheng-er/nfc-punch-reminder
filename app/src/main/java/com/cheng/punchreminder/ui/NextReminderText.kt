package com.cheng.punchreminder.ui

import com.cheng.punchreminder.alarm.ScheduleCalculator
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.data.WorkSchedule
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

object NextReminderText {

    /** 跳过休假和本业务日已刷时段,最多查看含今天在内的 400 个日历日。 */
    fun next(
        settings: PunchSettings,
        now: LocalDateTime,
        calculator: ScheduleCalculator,
        leaves: List<LeavePeriod> = emptyList(),
        state: PunchState? = null
    ): NextReminder? {
        if (settings.workdays.none { it in 1..7 }) return null
        val today = businessToday(now)
        val limit = now.toLocalDate().plusDays(400)
        return Slot.entries.mapNotNull { slot ->
            var cursor = now
            var result: NextReminder? = null
            for (attempt in 0 until 400) {
                val at = nextAlarmDateTime(settings, slot, cursor, calculator)
                val date = at.toLocalDate()
                if (!date.isBefore(limit)) break
                val punched = date == today && state?.stateDate == today && when (slot) {
                    Slot.MORNING -> state.morningPunched
                    Slot.EVENING -> state.eveningPunched
                }
                if (!punched && leaves.none { it.covers(date) }) {
                    result = NextReminder(slot, at)
                    break
                }
                cursor = date.plusDays(1).atStartOfDay()
            }
            result
        }.minByOrNull { it.at }
    }

    /** 绝对时间的今天/明天按日历日,业务日仅用于刷卡归属。 */
    fun dateLabel(now: LocalDateTime, at: LocalDateTime): String {
        val date = at.toLocalDate()
        val prefix = when (date) {
            now.toLocalDate() -> "今天"
            now.toLocalDate().plusDays(1) -> "明天"
            else -> "${date.monthValue}月${date.dayOfMonth}日 周${WEEKDAYS[date.dayOfWeek.value - 1]}"
        }
        return "$prefix ${at.format(TIME_FORMATTER)}"
    }

    /** 按剩余整分钟显示,超过 24 小时仍以小时表示。 */
    fun countdown(now: LocalDateTime, at: LocalDateTime): String {
        val minutes = Duration.between(now, at).toMinutes()
        if (minutes < 1) return "不到 1 分钟"
        if (minutes < 60) return "还有 $minutes 分钟"
        val hours = minutes / 60
        val remainder = minutes % 60
        return if (remainder == 0L) "还有 $hours 小时" else "还有 $hours 小时 $remainder 分"
    }

    private fun nextAlarmDateTime(
        settings: PunchSettings,
        slot: Slot,
        now: LocalDateTime,
        calculator: ScheduleCalculator
    ): LocalDateTime {
        return calculator.nextEligibleDateTime(
            now = now,
            workdays = settings.workdays
        ) { date: LocalDate ->
            WorkSchedule.alarmMinute(settings, slot, date)
        }
    }

    private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val WEEKDAYS = listOf("一", "二", "三", "四", "五", "六", "日")
}
