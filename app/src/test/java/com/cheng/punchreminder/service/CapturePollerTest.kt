package com.cheng.punchreminder.service

import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.data.PunchSettings
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapturePollerTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val settings = PunchSettings.default()

    @Test
    fun recordsAllWorkdayEventsIntoBuckets() {
        val morning = millis("2026-06-18T22:00:00Z") // 2026-06-19 06:00
        val other = millis("2026-06-19T04:00:00Z") // 2026-06-19 12:00
        val evening = millis("2026-06-19T10:00:01Z") // 2026-06-19 18:00:01

        val records = CapturePoller.recordsToApply(
            eventTimes = listOf(morning, other, evening),
            zone = zone,
            settings = settings,
            isWorkday = { true },
            isOnLeave = { false }
        )

        assertEquals(
            listOf(
                CapturePollRecord(bucket = PunchBucket.MORNING, eventAt = morning),
                CapturePollRecord(bucket = PunchBucket.OTHER, eventAt = other),
                CapturePollRecord(bucket = PunchBucket.EVENING, eventAt = evening)
            ),
            records
        )
    }

    @Test
    fun skipsEventsOnLeaveAndNonWorkdays() {
        val morning = millis("2026-06-18T22:00:00Z")

        assertTrue(
            CapturePoller.recordsToApply(
                eventTimes = listOf(morning),
                zone = zone,
                settings = settings,
                isWorkday = { false },
                isOnLeave = { false }
            ).isEmpty()
        )
        assertTrue(
            CapturePoller.recordsToApply(
                eventTimes = listOf(morning),
                zone = zone,
                settings = settings,
                isWorkday = { true },
                isOnLeave = { true }
            ).isEmpty()
        )
    }

    @Test
    fun shouldStopWhenRecordedOrExpired() {
        assertTrue(CapturePoller.shouldStop(nowMillis = 2_000L, armedUntilMillis = 5_000L, recordedAny = true))
        assertTrue(CapturePoller.shouldStop(nowMillis = 5_000L, armedUntilMillis = 5_000L, recordedAny = false))
        assertFalse(CapturePoller.shouldStop(nowMillis = 4_999L, armedUntilMillis = 5_000L, recordedAny = false))
    }

    private fun millis(instant: String): Long = Instant.parse(instant).toEpochMilli()
}
