package com.cheng.punchreminder.ui

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class MinuteTickerTimingTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test fun lastMillisecondDisplaysOldMinuteAndWaitsOnlyUntilNextMinute() {
        val tick = minuteTick(Instant.parse("2026-06-19T04:00:59.999Z"), zone)
        assertEquals(LocalDateTime.parse("2026-06-19T12:00:59.999"), tick.now)
        assertEquals(51L, tick.delayMillis)
    }

    @Test fun exactMinuteDisplaysNewMinuteAndWaitsFullMinute() {
        val tick = minuteTick(Instant.parse("2026-06-19T04:01:00Z"), zone)
        assertEquals(LocalDateTime.parse("2026-06-19T12:01:00"), tick.now)
        assertEquals(60_050L, tick.delayMillis)
    }
}
