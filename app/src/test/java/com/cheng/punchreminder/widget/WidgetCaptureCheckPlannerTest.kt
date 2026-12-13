package com.cheng.punchreminder.widget

import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.service.CapturePollRecord
import com.cheng.punchreminder.service.CapturePoller
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetCaptureCheckPlannerTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val settings = PunchSettings.default()

    @Test
    fun matchingArmedUntilCanBeProcessed() {
        assertTrue(WidgetCaptureCheckPlanner.shouldProcess(armedUntil = 10_000L, storedArmedUntil = 10_000L))
    }

    @Test
    fun staleArmedUntilIsIgnored() {
        assertFalse(WidgetCaptureCheckPlanner.shouldProcess(armedUntil = 10_000L, storedArmedUntil = 20_000L))
        assertFalse(WidgetCaptureCheckPlanner.shouldProcess(armedUntil = 0L, storedArmedUntil = 0L))
    }

    @Test
    fun recordsAllWorkdayEventsIncludingOtherBucket() {
        val morning = millis("2026-06-18T22:00:00Z") // 2026-06-19 06:00
        val midday = millis("2026-06-19T04:00:00Z") // 2026-06-19 12:00
        val evening = millis("2026-06-19T10:05:00Z") // 2026-06-19 18:05

        val records = CapturePoller.recordsToApply(
            eventTimes = listOf(morning, midday, evening),
            zone = zone,
            settings = settings,
            isWorkday = { true },
            isOnLeave = { false }
        )

        assertEquals(
            listOf(
                CapturePollRecord(bucket = PunchBucket.MORNING, eventAt = morning),
                CapturePollRecord(bucket = PunchBucket.OTHER, eventAt = midday),
                CapturePollRecord(bucket = PunchBucket.EVENING, eventAt = evening)
            ),
            records
        )
    }

    @Test
    fun skipsEventsOnNonWorkdaysAndLeaveDays() {
        val morning = millis("2026-06-18T22:00:00Z")

        assertEquals(
            emptyList<CapturePollRecord>(),
            CapturePoller.recordsToApply(
                eventTimes = listOf(morning),
                zone = zone,
                settings = settings,
                isWorkday = { false },
                isOnLeave = { false }
            )
        )
        assertEquals(
            emptyList<CapturePollRecord>(),
            CapturePoller.recordsToApply(
                eventTimes = listOf(morning),
                zone = zone,
                settings = settings,
                isWorkday = { true },
                isOnLeave = { true }
            )
        )
    }

    @Test
    fun sundayAfternoonMorningWindowIsValid() {
        val sundayMorning = millis("2026-06-21T06:00:00Z") // 2026-06-21 14:00

        val records = CapturePoller.recordsToApply(
            eventTimes = listOf(sundayMorning),
            zone = zone,
            settings = settings,
            isWorkday = { date -> date == LocalDate.of(2026, 6, 21) },
            isOnLeave = { false }
        )

        assertEquals(listOf(CapturePollRecord(bucket = PunchBucket.MORNING, eventAt = sundayMorning)), records)
    }

    private fun millis(instant: String): Long = Instant.parse(instant).toEpochMilli()
}
