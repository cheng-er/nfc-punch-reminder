package com.cheng.punchreminder.alarm

import java.time.LocalDateTime
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleCalculatorTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val calculator = ScheduleCalculator(zone)

    @Test
    fun nextEligibleDateTimeUsesTodayWhenTargetHasNotPassedAndTodayIsWorkday() {
        val now = LocalDateTime.of(2026, 6, 19, 8, 0)

        val result = calculator.nextEligibleDateTime(
            now = now,
            minuteOfDay = 9 * 60,
            workdays = setOf(1, 2, 3, 4, 5)
        )

        assertEquals(LocalDateTime.of(2026, 6, 19, 9, 0), result)
    }

    @Test
    fun nextEligibleDateTimeSkipsWeekendWhenTodayTargetHasPassed() {
        val now = LocalDateTime.of(2026, 6, 19, 19, 0)

        val result = calculator.nextEligibleDateTime(
            now = now,
            minuteOfDay = 9 * 60,
            workdays = setOf(1, 2, 3, 4, 5)
        )

        assertEquals(LocalDateTime.of(2026, 6, 22, 9, 0), result)
    }

    @Test
    fun nextEligibleDateTimeUsesDateSpecificMinutesForSunday() {
        val now = LocalDateTime.of(2026, 6, 21, 13, 0)

        val result = calculator.nextEligibleDateTime(
            now = now,
            workdays = setOf(1, 2, 3, 4, 5, 7)
        ) { date: LocalDate ->
            if (date.dayOfWeek.value == 7) 14 * 60 + 30 else 9 * 60
        }

        assertEquals(LocalDateTime.of(2026, 6, 21, 14, 30), result)
    }

    @Test
    fun preNotifyMinuteClampsAtStartOfDay() {
        val result = ScheduleCalculator.preNotifyMinute(
            deadlineMinute = 60,
            preNotifyMin = 90
        )

        assertEquals(0, result)
    }

    @Test
    fun nextDailyTimeUsesTomorrowWhenTodayHasPassed() {
        val now = LocalDateTime.of(2026, 6, 19, 5, 0)

        val result = calculator.nextDailyDateTime(now = now, minuteOfDay = 4 * 60)

        assertEquals(LocalDateTime.of(2026, 6, 20, 4, 0), result)
    }
}
