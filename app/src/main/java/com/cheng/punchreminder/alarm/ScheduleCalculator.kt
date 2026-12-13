package com.cheng.punchreminder.alarm

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class ScheduleCalculator(private val zone: ZoneId = ZoneId.systemDefault()) {
    fun nextEligibleMillis(
        now: LocalDateTime,
        minuteOfDay: Int,
        workdays: Set<Int>
    ): Long {
        return nextEligibleDateTime(now, minuteOfDay, workdays)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    fun nextEligibleDateTime(
        now: LocalDateTime,
        minuteOfDay: Int,
        workdays: Set<Int>
    ): LocalDateTime {
        return nextEligibleDateTime(now, workdays) { minuteOfDay }
    }

    fun nextEligibleDateTime(
        now: LocalDateTime,
        workdays: Set<Int>,
        minuteOfDayForDate: (LocalDate) -> Int
    ): LocalDateTime {
        var candidateDate = now.toLocalDate()
        if (atMinute(candidateDate, minuteOfDayForDate(candidateDate)) <= now) {
            candidateDate = candidateDate.plusDays(1)
        }

        repeat(MAX_LOOKAHEAD_DAYS) {
            if (candidateDate.dayOfWeek.value in workdays) {
                return atMinute(candidateDate, minuteOfDayForDate(candidateDate))
            }
            candidateDate = candidateDate.plusDays(1)
        }

        return atMinute(candidateDate, minuteOfDayForDate(candidateDate))
    }

    fun nextDailyMillis(now: LocalDateTime, minuteOfDay: Int): Long {
        return nextDailyDateTime(now, minuteOfDay)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    fun nextDailyDateTime(now: LocalDateTime, minuteOfDay: Int): LocalDateTime {
        var candidateDate = now.toLocalDate()
        if (atMinute(candidateDate, minuteOfDay) <= now) {
            candidateDate = candidateDate.plusDays(1)
        }
        return atMinute(candidateDate, minuteOfDay)
    }

    private fun atMinute(date: LocalDate, minuteOfDay: Int): LocalDateTime {
        return LocalDateTime.of(date, LocalTime.MIDNIGHT).plusMinutes(minuteOfDay.coerceIn(0, 1439).toLong())
    }

    companion object {
        private const val MAX_LOOKAHEAD_DAYS = 14

        fun preNotifyMinute(deadlineMinute: Int, preNotifyMin: Int): Int {
            return (deadlineMinute - preNotifyMin).coerceIn(0, 1439)
        }
    }
}
