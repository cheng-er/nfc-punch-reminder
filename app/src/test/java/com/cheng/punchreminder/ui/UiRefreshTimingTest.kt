package com.cheng.punchreminder.ui

import com.cheng.punchreminder.alarm.ScheduleCalculator
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.Slot
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UiRefreshTimingTest {
    private fun at(text: String) = LocalDateTime.parse(text)

    @Test fun reminderBeforeRolloverRefreshesOneSecondAfterReminder() {
        val now = at("2026-09-30T08:24:00")
        assertEquals(at("2026-09-30T08:25:01"), nextUiRefreshAt(now, NextReminder(Slot.MORNING, now.withMinute(25))))
    }

    @Test fun rolloverBeforeReminderRefreshesOneSecondAfterRollover() {
        assertEquals(at("2026-10-01T03:00:01"), nextUiRefreshAt(at("2026-09-30T23:59:00"),
            NextReminder(Slot.MORNING, at("2026-10-01T08:25:00"))))
    }

    @Test fun nullReminderWaitsOnlyForRollover() {
        assertEquals(at("2027-01-01T03:00:01"), nextUiRefreshAt(at("2027-01-01T02:59:59.999"), null))
    }

    @Test fun exactRolloverWaitsForFollowingBusinessDay() {
        assertEquals(at("2027-01-02T03:00:01"), nextUiRefreshAt(at("2027-01-01T03:00:00"), null))
    }

    @Test fun rolloverTimerCrossesYearBoundary() {
        assertEquals(at("2027-01-01T03:00:01"), nextUiRefreshAt(at("2026-12-31T23:59:00"),
            NextReminder(Slot.MORNING, at("2027-01-01T08:25:00"))))
    }

    @Test fun reminderTimerRecomputationAdvancesPastExpiredCandidate() {
        val settings = PunchSettings.default()
        val calculator = ScheduleCalculator(ZoneId.of("Asia/Shanghai"))
        val now = at("2026-09-30T08:24:00")
        val first = NextReminderText.next(settings, now, calculator)
        val refreshedAt = nextUiRefreshAt(now, first)
        assertEquals(NextReminder(Slot.EVENING, at("2026-09-30T18:30:00")),
            NextReminderText.next(settings, refreshedAt, calculator))
    }
}

/** RF1:定时目标按快照时刻算,等待时间按合并时刻算并夹到 0。 */
class TimedRefreshDelayTest {
    private fun at(text: String) = LocalDateTime.parse(text)
    private val snapshotBeforeRollover = at("2027-01-01T02:59:59.900")
    private val nextMorning = NextReminder(Slot.MORNING, at("2027-01-01T08:25:00"))

    @Test fun staleSnapshotMergedAfterRolloverWithNullReminderKeepsThisRollover() {
        assertEquals(Duration.ofMillis(900),
            timedRefreshDelay(snapshotBeforeRollover, at("2027-01-01T03:00:00.100"), null))
    }

    @Test fun staleSnapshotMergedAfterRolloverWithReminderKeepsThisRollover() {
        assertEquals(Duration.ofMillis(900),
            timedRefreshDelay(snapshotBeforeRollover, at("2027-01-01T03:00:00.100"), nextMorning))
    }

    @Test fun staleSnapshotMergedPastRefreshTargetWithNullReminderFiresImmediately() {
        assertEquals(Duration.ZERO, timedRefreshDelay(snapshotBeforeRollover, at("2027-01-01T03:00:05"), null))
    }

    @Test fun staleSnapshotMergedPastRefreshTargetWithReminderFiresImmediately() {
        assertEquals(Duration.ZERO, timedRefreshDelay(snapshotBeforeRollover, at("2027-01-01T03:00:05"), nextMorning))
    }

    @Test fun refreshAfterZeroDelayTargetsFutureWithNullReminder() {
        val stale = timedRefreshDelay(snapshotBeforeRollover, at("2027-01-01T03:00:05"), null)
        assertEquals(Duration.ZERO, stale)
        // 0 延迟补跑后,新快照在合并前后都已过翻天点。
        val freshSnapshot = at("2027-01-01T03:00:05.010")
        val delay = timedRefreshDelay(freshSnapshot, at("2027-01-01T03:00:05.050"), null)
        assertTrue(delay > Duration.ZERO)
        assertEquals(Duration.between(at("2027-01-01T03:00:05.050"), at("2027-01-02T03:00:01")), delay)
    }

    @Test fun refreshAfterZeroDelayTargetsFutureWithReminder() {
        val stale = timedRefreshDelay(snapshotBeforeRollover, at("2027-01-01T03:00:05"), nextMorning)
        assertEquals(Duration.ZERO, stale)
        val delay = timedRefreshDelay(at("2027-01-01T03:00:05.010"), at("2027-01-01T03:00:05.050"), nextMorning)
        assertTrue(delay > Duration.ZERO)
        assertEquals(Duration.between(at("2027-01-01T03:00:05.050"), at("2027-01-01T08:25:01")), delay)
    }

    @Test fun zeroDelayDoesNotSelfExciteAcrossRepeatedRefreshes() {
        // 模拟连续补跑:每次新快照取上一次触发时刻(加少量耗时),只允许第一次为 0。
        var snapshotNow = snapshotBeforeRollover
        var mergeNow = at("2027-01-01T03:00:05")
        val delays = mutableListOf<Duration>()
        repeat(4) {
            val delay = timedRefreshDelay(snapshotNow, mergeNow, null)
            delays += delay
            snapshotNow = mergeNow.plus(delay).plusNanos(10_000_000)
            mergeNow = snapshotNow.plusNanos(40_000_000)
        }
        assertEquals(Duration.ZERO, delays.first())
        delays.drop(1).forEach { assertTrue("后续等待应大于 0: $delays", it > Duration.ZERO) }
    }

    @Test fun sameInstantMatchesNextUiRefreshAt() {
        listOf(
            at("2026-09-30T08:24:00") to NextReminder(Slot.MORNING, at("2026-09-30T08:25:00")),
            at("2026-09-30T23:59:00") to NextReminder(Slot.MORNING, at("2026-10-01T08:25:00")),
            at("2027-01-01T02:59:59.999") to null,
            at("2027-01-01T03:00:00") to null,
            at("2026-12-31T23:59:00") to NextReminder(Slot.MORNING, at("2027-01-01T08:25:00")),
            at("2026-12-31T23:59:00") to null
        ).forEach { (now, reminder) ->
            assertEquals("$now $reminder", Duration.between(now, nextUiRefreshAt(now, reminder)),
                timedRefreshDelay(now, now, reminder))
        }
    }

    @Test fun staleSnapshotBeforeYearEndRolloverMergedAfterIt() {
        // 跨年:12-31 晚的快照在 1-1 03:00 后才合并,仍按 1-1 03:00:01 补跑。
        val delay = timedRefreshDelay(at("2026-12-31T23:59:59"), at("2027-01-01T03:01:00"), null)
        assertEquals(Duration.ZERO, delay)
        assertEquals(Duration.ofSeconds(1),
            timedRefreshDelay(at("2026-12-31T23:59:59"), at("2027-01-01T03:00:00"), null))
    }
}
