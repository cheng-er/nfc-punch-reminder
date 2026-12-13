package com.cheng.punchreminder.data

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class AttendanceRulesTest {
    private val monday = LocalDate.of(2026, 6, 22)
    private val sunday = LocalDate.of(2026, 6, 21)
    private val settings = PunchSettings.default()

    @Test fun weekdayWindowIncludesSixButExcludesDeadlineSecond() {
        checkBuckets(monday, "05:59:59" to PunchBucket.OTHER, "06:00:00" to PunchBucket.MORNING,
            "08:29:59" to PunchBucket.MORNING, "08:30:00" to PunchBucket.OTHER)
    }

    @Test fun sundayWindowStartsAtSixAndExcludesFourteenThirty() {
        checkBuckets(sunday, "05:59:59" to PunchBucket.OTHER, "06:00:00" to PunchBucket.MORNING,
            "10:00:00" to PunchBucket.MORNING, "14:29:59" to PunchBucket.MORNING,
            "14:30:00" to PunchBucket.OTHER)
    }

    @Test fun eveningWindowExcludesEighteenExactlyAndIncludesLastSecond() {
        for (date in listOf(monday, sunday)) {
            checkBuckets(date, "18:00:00" to PunchBucket.OTHER, "18:00:01" to PunchBucket.EVENING,
                "23:59:59" to PunchBucket.EVENING)
        }
    }

    @Test fun customWeekdayDeadlineIsExclusiveAndDoesNotChangeSunday() {
        val custom = settings.copy(morningDeadlineMin = 9 * 60)
        assertEquals(PunchBucket.MORNING, WorkSchedule.classifyForRecord(custom, monday, second("08:59:59")))
        assertEquals(PunchBucket.OTHER, WorkSchedule.classifyForRecord(custom, monday, second("09:00:00")))
        assertEquals(PunchBucket.MORNING, WorkSchedule.classifyForRecord(custom, sunday, second("14:29:59")))
        assertEquals(PunchBucket.OTHER, WorkSchedule.classifyForRecord(custom, sunday, second("14:30:00")))
    }

    @Test fun sixOClockDeadlineIsCorrectedToSixOhOne() {
        val normalized = ScheduleSettingsPolicy.normalize(settings.copy(morningDeadlineMin = 360, morningPreNotifyMin = 999))
        assertEquals(361, normalized.morningDeadlineMin)
        assertEquals(1, normalized.morningPreNotifyMin)
    }

    @Test fun morningLeadIsCappedByWeekdayAndSundayWindows() {
        for ((deadline, max) in listOf(361 to 1, 510 to 150, 540 to 180, 870 to 510, 1079 to 510)) {
            val input = settings.copy(morningDeadlineMin = deadline, morningPreNotifyMin = 999)
            assertEquals(max, ScheduleSettingsPolicy.morningPreNotifyMax(input))
            assertEquals(max, ScheduleSettingsPolicy.normalize(input).morningPreNotifyMin)
        }
    }

    @Test fun businessDayChangesAtThreeExactly() {
        assertEquals(monday.minusDays(1), WorkSchedule.businessDate(monday, 179))
        assertEquals(monday, WorkSchedule.businessDate(monday, 180))
    }

    private fun checkBuckets(date: LocalDate, vararg expected: Pair<String, PunchBucket>) {
        expected.forEach { (time, bucket) ->
            assertEquals("$date $time", bucket, WorkSchedule.classifyForRecord(settings, date, second(time)))
        }
    }

    private fun second(time: String) = LocalTime.parse(time).toSecondOfDay()
}
