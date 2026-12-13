package com.cheng.punchreminder.detection

import com.cheng.punchreminder.data.CalibrationCapture
import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.LeaveType
import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.Slot
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PunchRecorderTest {
    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val base = Instant.parse("2026-06-18T22:00:00Z").toEpochMilli()

    @Test
    fun ensureStateFreshReturnsTrueWhenBusinessDayRollsOver() {
        val prefs = FakePrefs(currentState = PunchState.empty(LocalDate.of(2026, 6, 18)))
        // 2026-06-19 03:00 (Asia/Shanghai):刚过翻天时刻。
        val recorder = PunchRecorder(prefs, fixedClock("2026-06-18T19:00:00Z"))

        assertTrue(recorder.ensureStateFresh())
        assertEquals(LocalDate.of(2026, 6, 19), prefs.currentState.stateDate)
    }

    @Test
    fun ensureStateFreshReturnsFalseWhenStillSameBusinessDay() {
        val state = PunchState(
            stateDate = LocalDate.of(2026, 6, 19),
            morningPunchTimes = listOf(base + 1_000L),
            eveningPunchTimes = emptyList()
        )
        val prefs = FakePrefs(currentState = state)
        val recorder = PunchRecorder(prefs, fixedClock("2026-06-19T01:00:00Z"))

        assertFalse(recorder.ensureStateFresh())
        assertEquals(state, prefs.currentState)
    }

    @Test
    fun ensureStateFreshReturnsFalseForOldTimestampAndKeepsNewerState() {
        val state = PunchState(
            stateDate = LocalDate.of(2026, 6, 19),
            morningPunchTimes = listOf(base + 1_000L),
            eveningPunchTimes = listOf(base + 2_000L)
        )
        val prefs = FakePrefs(currentState = state)
        // 2026-06-19 00:29 (Asia/Shanghai) 仍属 6-18 业务日,早于已存的 6-19:只前进不后退。
        val recorder = PunchRecorder(prefs, fixedClock("2026-06-18T16:29:00Z"))

        assertFalse(recorder.ensureStateFresh())
        assertEquals(state, prefs.currentState)
    }

    @Test
    fun ensureStateFreshResetsWhenStoredDateIsNotToday() {
        val prefs = FakePrefs(
            currentState = PunchState(
                stateDate = LocalDate.of(2026, 6, 18),
                morningPunchTimes = listOf(base + 1_000L),
                eveningPunchTimes = listOf(base + 2_000L)
            )
        )
        val recorder = PunchRecorder(
            prefs = prefs,
            clock = fixedClock("2026-06-19T01:00:00Z")
        )

        recorder.ensureStateFresh()

        assertEquals(LocalDate.of(2026, 6, 19), prefs.currentState.stateDate)
        assertFalse(prefs.currentState.morningPunched)
        assertEquals(0L, prefs.currentState.morningPunchTime)
        assertFalse(prefs.currentState.eveningPunched)
        assertEquals(0L, prefs.currentState.eveningPunchTime)
    }

    @Test
    fun ensureStateFreshKeepsPreviousBusinessDateBeforeDailyRollover() {
        val prefs = FakePrefs(
            currentState = PunchState(
                stateDate = LocalDate.of(2026, 6, 18),
                morningPunchTimes = listOf(base + 1_000L),
                eveningPunchTimes = listOf(base + 2_000L)
            )
        )
        val recorder = PunchRecorder(
            prefs = prefs,
            clock = fixedClock("2026-06-18T16:29:00Z")
        )

        recorder.ensureStateFresh()

        assertEquals(LocalDate.of(2026, 6, 18), prefs.currentState.stateDate)
        assertTrue(prefs.currentState.morningPunched)
        assertTrue(prefs.currentState.eveningPunched)
    }

    @Test
    fun markPunchedAppendsMultiplePunchesInSameSlot() {
        val prefs = FakePrefs()
        val recorder = PunchRecorder(
            prefs = prefs,
            clock = fixedClock("2026-06-19T01:00:00Z")
        )

        assertTrue(recorder.markPunched(PunchBucket.MORNING, base + 1_000L).added)
        assertTrue(recorder.markPunched(PunchBucket.MORNING, base + 100_000L).added)
        assertTrue(recorder.markPunched(PunchBucket.MORNING, base + 200_000L).added)

        assertEquals(listOf(base + 1_000L, base + 100_000L, base + 200_000L), prefs.currentState.morningPunchTimes)
        assertTrue(prefs.currentState.morningPunched)
        assertEquals(base + 1_000L, prefs.currentState.morningPunchTime)
    }

    @Test
    fun markPunchedSuppressesNearbyDuplicateInSameSlot() {
        val prefs = FakePrefs()
        val recorder = PunchRecorder(
            prefs = prefs,
            clock = fixedClock("2026-06-19T01:00:00Z")
        )

        assertTrue(recorder.markPunched(PunchBucket.MORNING, base + 100_000L).added)
        assertFalse(recorder.markPunched(PunchBucket.MORNING, base + 105_000L).added)
        assertFalse(recorder.markPunched(PunchBucket.MORNING, base + 95_000L).added)

        assertEquals(listOf(base + 100_000L), prefs.currentState.morningPunchTimes)
    }

    @Test
    fun nearbyDuplicateSuppressionIsSlotScoped() {
        val prefs = FakePrefs()
        val recorder = PunchRecorder(
            prefs = prefs,
            clock = fixedClock("2026-06-19T10:00:00Z")
        )

        assertTrue(recorder.markPunched(PunchBucket.MORNING, base + 100_000L).added)
        assertTrue(recorder.markPunched(PunchBucket.EVENING, base + 105_000L).added)

        assertEquals(listOf(base + 100_000L), prefs.currentState.morningPunchTimes)
        assertEquals(listOf(base + 105_000L), prefs.currentState.eveningPunchTimes)
    }

    @Test
    fun eveningSummaryUsesLatestRecordedPunch() {
        val prefs = FakePrefs()
        val recorder = PunchRecorder(
            prefs = prefs,
            clock = fixedClock("2026-06-19T10:00:00Z")
        )

        recorder.markPunched(PunchBucket.EVENING, base + 100_000L)
        recorder.markPunched(PunchBucket.EVENING, base + 300_000L)
        recorder.markPunched(PunchBucket.EVENING, base + 200_000L)

        assertEquals(listOf(base + 100_000L, base + 300_000L, base + 200_000L), prefs.currentState.eveningPunchTimes)
        assertEquals(base + 300_000L, prefs.currentState.eveningPunchTime)
    }

    @Test
    fun markPunchedStoresOtherBucketWithIndependentDeduplication() {
        val prefs = FakePrefs(
            currentState = PunchState(
                stateDate = LocalDate.of(2026, 6, 19),
                morningPunchTimes = listOf(base + 1_000L),
                eveningPunchTimes = emptyList(),
                otherPunchTimes = listOf(base + 10_000L)
            )
        )
        val recorder = PunchRecorder(
            prefs = prefs,
            clock = fixedClock("2026-06-19T01:00:00Z")
        )

        assertTrue(recorder.markPunched(PunchBucket.OTHER, base + 100_000L).added)
        assertFalse(recorder.markPunched(PunchBucket.OTHER, base + 105_000L).added)

        assertEquals(listOf(base + 10_000L, base + 100_000L), prefs.currentState.otherPunchTimes)
        assertTrue(prefs.currentState.morningPunched)
        assertEquals(base + 1_000L, prefs.currentState.morningPunchTime)
    }

    @Test
    fun onSwipeDetectedIgnoresFormerAutoCaptureWindowWhenWidgetIsNotArmed() {
        val clock = fixedClock("2026-06-19T00:10:00Z")
        val prefs = FakePrefs()
        val recorder = PunchRecorder(prefs, clock)

        assertNull(recorder.onSwipeDetected(clock.millis()))
        assertFalse(prefs.currentState.morningPunched)
    }

    @Test
    fun onSwipeDetectedIgnoresOutsideAutoCaptureWhenWidgetIsNotArmed() {
        val clock = fixedClock("2026-06-18T23:59:00Z")
        val prefs = FakePrefs()
        val recorder = PunchRecorder(prefs, clock)

        assertNull(recorder.onSwipeDetected(clock.millis()))
        assertFalse(prefs.currentState.morningPunched)
        assertFalse(prefs.currentState.eveningPunched)
    }

    @Test
    fun onSwipeDetectedRecordsWithWidgetArmInsideFullMorningWindow() {
        val clock = fixedClock("2026-06-18T22:00:00Z")
        val prefs = FakePrefs(currentWidgetCaptureArmedUntil = clock.millis() + 1_000L)
        val recorder = PunchRecorder(prefs, clock)

        assertEquals(PunchBucket.MORNING, recorder.onSwipeDetected(clock.millis()))
        assertTrue(prefs.currentState.morningPunched)
        assertEquals(listOf(clock.millis()), prefs.currentState.morningPunchTimes)
        assertEquals(0L, prefs.currentWidgetCaptureArmedUntil)
    }

    @Test
    fun onSwipeDetectedRecordsOtherWithWidgetArmOutsideSlotWindow() {
        val clock = fixedClock("2026-06-19T04:00:00Z")
        val prefs = FakePrefs(currentWidgetCaptureArmedUntil = clock.millis() + 1_000L)
        val recorder = PunchRecorder(prefs, clock)

        assertEquals(PunchBucket.OTHER, recorder.onSwipeDetected(clock.millis()))
        assertTrue(prefs.currentState.morningPunchTimes.isEmpty())
        assertTrue(prefs.currentState.eveningPunchTimes.isEmpty())
        assertEquals(listOf(clock.millis()), prefs.currentState.otherPunchTimes)
    }

    @Test
    fun onSwipeDetectedSkipsNonWorkday() {
        val clock = fixedClock("2026-06-19T00:10:00Z")
        val prefs = FakePrefs(currentSettings = PunchSettings.default().copy(workdays = setOf(1)))
        val recorder = PunchRecorder(prefs, clock)

        assertNull(recorder.onSwipeDetected(clock.millis()))
        assertFalse(prefs.currentState.morningPunched)
    }

    @Test
    fun onSwipeDetectedSkipsLeaveDay() {
        val clock = fixedClock("2026-06-19T00:10:00Z")
        val prefs = FakePrefs(
            currentLeaves = mutableListOf(
                LeavePeriod(
                    id = "leave-1",
                    start = LocalDate.of(2026, 6, 19),
                    end = LocalDate.of(2026, 6, 19),
                    type = LeaveType.LEAVE
                )
            )
        )
        val recorder = PunchRecorder(prefs, clock)

        assertNull(recorder.onSwipeDetected(clock.millis()))
        assertFalse(prefs.currentState.morningPunched)
    }

    @Test
    fun isWorkdayUsesIsoDayNumbersFromSettings() {
        val prefs = FakePrefs(
            currentSettings = PunchSettings.default().copy(workdays = setOf(1, 3, 5))
        )
        val recorder = PunchRecorder(prefs, fixedClock("2026-06-19T01:00:00Z"))

        assertTrue(recorder.isWorkday(LocalDate.of(2026, 6, 19)))
        assertFalse(recorder.isWorkday(LocalDate.of(2026, 6, 20)))
    }

    @Test
    fun leaveForReturnsPeriodCoveringDate() {
        val leave = LeavePeriod(
            id = "leave-1",
            start = LocalDate.of(2026, 10, 1),
            end = LocalDate.of(2026, 10, 7),
            type = LeaveType.LEAVE
        )
        val recorder = PunchRecorder(
            prefs = FakePrefs(currentLeaves = mutableListOf(leave)),
            clock = fixedClock("2026-10-03T01:00:00Z")
        )

        assertEquals(leave, recorder.leaveFor(LocalDate.of(2026, 10, 3)))
        assertTrue(recorder.isOnLeave(LocalDate.of(2026, 10, 7)))
        assertFalse(recorder.isOnLeave(LocalDate.of(2026, 10, 8)))
    }

    private fun fixedClock(instant: String): Clock {
        return Clock.fixed(Instant.parse(instant), zone)
    }

    private class FakePrefs(
        var currentSettings: PunchSettings = PunchSettings.default(),
        var currentState: PunchState = PunchState.empty(LocalDate.of(2026, 6, 19)),
        var currentCalibrationCapture: CalibrationCapture = CalibrationCapture.inactive(),
        var currentHistory: MutableMap<LocalDate, DayRecord> = mutableMapOf(),
        var currentLeaves: MutableList<LeavePeriod> = mutableListOf(),
        var currentWidgetCaptureArmedUntil: Long = 0L
    ) : Prefs {
        override fun getSettings(): PunchSettings = currentSettings

        override fun updateSettings(transform: (PunchSettings) -> PunchSettings) {
            currentSettings = transform(currentSettings)
        }

        override fun getState(): PunchState = currentState

        override fun saveState(state: PunchState) {
            currentState = state
        }

        override fun resetDailyState(date: LocalDate) {
            currentState = PunchState.empty(date)
        }

        override fun getHistory(): Map<LocalDate, DayRecord> = currentHistory.toMap()

        override fun getDayRecord(date: LocalDate): DayRecord? = currentHistory[date]

        override fun saveDayRecord(record: DayRecord) { currentHistory[record.date] = record }

        override fun getLeaves(): List<LeavePeriod> = currentLeaves.toList()

        override fun saveLeaves(leaves: List<LeavePeriod>) {
            currentLeaves = leaves.toMutableList()
        }

        override fun getCalibrationCapture(): CalibrationCapture = currentCalibrationCapture

        override fun startCalibrationCapture(untilMillis: Long) {
            currentCalibrationCapture = CalibrationCapture(
                activeUntilMillis = untilMillis,
                detectedPackage = "",
                detectedAtMillis = 0L
            )
        }

        override fun saveCalibrationPackage(packageName: String, atMillis: Long) {
            currentCalibrationCapture = currentCalibrationCapture.copy(
                detectedPackage = packageName,
                detectedAtMillis = atMillis
            )
        }

        override fun clearCalibrationCapture() {
            currentCalibrationCapture = CalibrationCapture.inactive()
        }

        override fun getWidgetCaptureArmedUntil(): Long = currentWidgetCaptureArmedUntil

        override fun setWidgetCaptureArmedUntil(untilMillis: Long) {
            currentWidgetCaptureArmedUntil = untilMillis
        }

        var currentLaunchManagementConfirmed = false

        override fun isLaunchManagementConfirmed(): Boolean = currentLaunchManagementConfirmed

        override fun setLaunchManagementConfirmed(confirmed: Boolean) {
            currentLaunchManagementConfirmed = confirmed
        }
    }
}
