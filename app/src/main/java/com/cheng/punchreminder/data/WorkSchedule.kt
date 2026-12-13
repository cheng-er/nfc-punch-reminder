package com.cheng.punchreminder.data

import java.time.DayOfWeek
import java.time.LocalDate

object WorkSchedule {
    const val MORNING_WINDOW_START_SEC: Int = 6 * 60 * 60
    const val SUNDAY_MORNING_DEADLINE_MIN: Int = 14 * 60 + 30
    /** 下班窗口不包含 18:00:00 端点。 */
    const val EVENING_WINDOW_START_EXCLUSIVE_SEC: Int = 18 * 60 * 60

    /** 业务日翻天时刻(03:00):此刻之前仍按上一天处理,也供每日重置排程引用。 */
    const val DAY_ROLLOVER_MIN: Int = 180

    /** 把"日历日期 + 当日分钟"换算成业务日期:03:00 前算上一天。 */
    fun businessDate(date: LocalDate, minuteOfDay: Int): LocalDate {
        return if (minuteOfDay < DAY_ROLLOVER_MIN) date.minusDays(1) else date
    }

    fun deadlineMinute(settings: PunchSettings, slot: Slot, date: LocalDate): Int {
        return when (slot) {
            Slot.MORNING -> if (isSunday(date)) SUNDAY_MORNING_DEADLINE_MIN else settings.morningDeadlineMin
            Slot.EVENING -> settings.eveningDeadlineMin
        }.coerceIn(0, 1439)
    }

    fun classifySlot(settings: PunchSettings, date: LocalDate, secondOfDay: Int): Slot? {
        require(secondOfDay in 0..86399)
        val morningEnd = deadlineMinute(settings, Slot.MORNING, date) * 60
        return when {
            secondOfDay >= MORNING_WINDOW_START_SEC && secondOfDay < morningEnd -> Slot.MORNING
            secondOfDay > EVENING_WINDOW_START_EXCLUSIVE_SEC -> Slot.EVENING
            else -> null
        }
    }

    fun classifyForRecord(settings: PunchSettings, date: LocalDate, secondOfDay: Int): PunchBucket {
        return when (classifySlot(settings, date, secondOfDay)) {
            Slot.MORNING -> PunchBucket.MORNING
            Slot.EVENING -> PunchBucket.EVENING
            null -> PunchBucket.OTHER
        }
    }

    /**
     * 响铃检查时刻(与"刷卡截止" deadlineMinute 解耦):
     * 上班 = 截止前 morningPreNotifyMin 分钟(默认 8:25 / 周日 14:25)——8:30 是"必须刷完"的死线,
     * 到点才响就来不及刷了,所以唯一一次响铃必须提前;下班 = 截止时刻(18:30 本身就是宽限后的检查点)。
     */
    fun alarmMinute(settings: PunchSettings, slot: Slot, date: LocalDate): Int {
        return when (slot) {
            Slot.MORNING ->
                (deadlineMinute(settings, slot, date) - preNotifyMin(settings, Slot.MORNING)).coerceAtLeast(0)
            Slot.EVENING -> deadlineMinute(settings, slot, date)
        }
    }

    fun preNotifyMin(settings: PunchSettings, slot: Slot): Int {
        return when (slot) {
            Slot.MORNING -> settings.morningPreNotifyMin
            Slot.EVENING -> settings.eveningPreNotifyMin
        }.coerceAtLeast(0)
    }

    private fun isSunday(date: LocalDate): Boolean = date.dayOfWeek == DayOfWeek.SUNDAY
}
