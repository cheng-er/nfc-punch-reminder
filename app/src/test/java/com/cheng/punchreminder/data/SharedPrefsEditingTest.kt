package com.cheng.punchreminder.data

import android.content.SharedPreferences
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.service.CapturePoller
import com.cheng.punchreminder.service.CaptureRecordApplier
import com.cheng.punchreminder.testing.StepClock
import com.cheng.punchreminder.ui.ManualPunchResult
import com.cheng.punchreminder.ui.PunchEditor
import java.lang.reflect.Proxy
import java.time.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

/** 只替代 Android 存储接口,实际序列化/归一化/状态历史写入均走 SharedPrefs。 */
class SharedPrefsEditingTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 12, 31)
    private val now = LocalDateTime.of(2027, 1, 1, 0, 29)
    private val clock = Clock.fixed(now.atZone(zone).toInstant(), zone)

    @Test fun rollbackSplitKeepsBothConfirmedEventsAfterClockCatchesUp() {
        val date = LocalDate.of(2026, 6, 20)
        fun fixed(time: LocalTime) = Clock.fixed(date.atTime(time).atZone(zone).toInstant(), zone)
        val prefs = SharedPrefs(MemoryPreferences().proxy, fixed(LocalTime.of(3, 2)))
        prefs.saveState(PunchState.empty(date))
        val first = fixed(LocalTime.of(3, 0, 0, 1_000_000)).millis()
        val rolledBack = fixed(LocalTime.of(2, 59, 59, 999_000_000))
        assertTrue(PunchRecorder(prefs, rolledBack).markPunched(Slot.EVENING, first).added)
        val secondClock = fixed(LocalTime.of(3, 2))
        val second = secondClock.millis()
        assertTrue(PunchRecorder(prefs, secondClock).markPunched(Slot.EVENING, second).added)

        assertEquals(listOf(first, second), prefs.getState().eveningPunchTimes)
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(date))
        assertEquals(date, prefs.getState().stateDate)
    }

    @Test fun targetStoredStateRoutesToStateEvenWhenProcessingDayIsEarlier() {
        val date = today.plusDays(1)
        val store = MemoryPreferences()
        val prefs = SharedPrefs(store.proxy, clock)
        prefs.saveState(PunchState.empty(date))
        val before = store.applies
        val record = prefs.updateDayRecord(date, today) { it.copy(otherPunchTimes = listOf(1234L)) }

        assertEquals(record, DayRecord.from(prefs.getState()))
        assertEquals(record, prefs.getDayRecord(date))
        assertEquals(before + 1, store.applies)
        assertEquals(date, prefs.getState().stateDate)
    }

    @Test fun futureEventHistorySurvivesRolloverIntoThatDate() {
        val date = LocalDate.of(2026, 6, 20)
        val previous = date.minusDays(1)
        val before = Clock.fixed(date.atTime(2, 59, 59, 999_000_000).atZone(zone).toInstant(), zone)
        val after = Clock.fixed(date.atTime(3, 2).atZone(zone).toInstant(), zone)
        val prefs = SharedPrefs(MemoryPreferences().proxy, before)
        val oldState = PunchState(previous, listOf(1000L), emptyList())
        prefs.saveState(oldState)
        val original = DayRecord(date, listOf(2000L), emptyList(), listOf(3000L))
        prefs.saveDayRecord(original)
        val event = date.atTime(3, 0, 0, 1_000_000).atZone(zone).toInstant().toEpochMilli()
        assertTrue(PunchRecorder(prefs, before).markPunched(Slot.EVENING, event).added)
        val expected = original.copy(eveningPunchTimes = listOf(event))
        assertEquals(oldState, prefs.getState())
        assertEquals(expected, prefs.getDayRecord(date))

        assertTrue(PunchRecorder(prefs, after).ensureStateFresh())
        assertEquals(expected, DayRecord.from(prefs.getState()))
        assertEquals(expected, prefs.getDayRecord(date))
        assertEquals(DayRecord.from(oldState), prefs.getDayRecord(previous))
        assertFalse(PunchRecorder(prefs, before).ensureStateFresh())
        assertEquals(expected, DayRecord.from(prefs.getState()))
    }

    @Test fun manualArmPollDedupMustReturnRolloverAlongsideAdded() {
        val date = LocalDate.of(2026, 6, 20)
        val before = Clock.fixed(date.atTime(2, 59).atZone(zone).toInstant(), zone)
        val after = Clock.fixed(date.atTime(3, 0, 0, 1_000_000).atZone(zone).toInstant(), zone)
        val prefs = SharedPrefs(MemoryPreferences().proxy, before)
        prefs.saveState(PunchState.empty(date.minusDays(1)))
        val armedUntil = date.atTime(3, 1).atZone(zone).toInstant().toEpochMilli()
        prefs.setWidgetCaptureArmedUntil(armedUntil)
        val manual = PunchEditor(prefs, before).add(date.minusDays(1), 179, PunchBucket.OTHER)
        assertTrue(manual is ManualPunchResult.Added)
        assertEquals(armedUntil, prefs.getWidgetCaptureArmedUntil())
        val event = date.atTime(2, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli()
        val processingClock = StepClock(listOf(after.instant(), after.instant().plusMillis(1)), zone)
        val recorder = PunchRecorder(prefs, processingClock)
        val record = CapturePoller.recordsToApply(listOf(event), zone, prefs.getSettings(),
            recorder::isWorkday, recorder::isOnLeave).single()
        val result = CaptureRecordApplier.apply(listOf(record), recorder)
        assertFalse(result.added)
        assertTrue(result.rolledOver)
        val stopped = CapturePoller.shouldStop(after.millis(), armedUntil, result.added)
        assertFalse(stopped)
        var refreshes = 0
        result.refreshWidgetIfNeeded(captureEnded = stopped) {
            assertFalse("组件刷新必须在数据锁外", Thread.holdsLock(prefs.dataLock))
            refreshes++
        }
        assertEquals(1, refreshes)
        assertEquals(1, processingClock.reads)
        assertEquals(armedUntil, prefs.getWidgetCaptureArmedUntil())
        assertEquals(PunchState.empty(date), prefs.getState())
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(date))
        val added = manual as ManualPunchResult.Added
        assertEquals(listOf(added.punch.timeMillis), prefs.getDayRecord(date.minusDays(1))?.otherPunchTimes)
        val followup = CaptureRecordApplier.apply(listOf(record), recorder)
        assertFalse(followup.added)
        assertFalse(followup.rolledOver)
    }

    @Test fun emptyStoreUsesInjectedBusinessDateBeforeAndAtRollover() {
        val store = MemoryPreferences()
        assertEquals(today, SharedPrefs(store.proxy, clock).getState().stateDate)
        val nextClock = Clock.fixed(now.withHour(3).withMinute(0).atZone(zone).toInstant(), zone)
        assertEquals(today.plusDays(1), SharedPrefs(store.proxy, nextClock).getState().stateDate)
        assertEquals(0, store.applies)
    }

    @Test fun todayWritesStateAndHistoryInSingleEditAndPreservesOtherDays() {
        val store = MemoryPreferences()
        val prefs = SharedPrefs(store.proxy, clock)
        val past = today.minusDays(1)
        val oldRecord = DayRecord(past, listOf(1L), emptyList())
        prefs.saveDayRecord(oldRecord)
        val before = store.applies
        val state = PunchState(today, listOf(1000L), listOf(2000L), listOf(3000L))
        prefs.saveState(state)
        assertEquals(before + 1, store.applies)
        assertEquals(state, prefs.getState())
        assertEquals(DayRecord.from(state), prefs.getDayRecord(today))
        assertEquals(oldRecord, prefs.getDayRecord(past))
        assertEquals(2, prefs.getHistory().size)
    }

    @Test fun emptyWorkdaysFallBackToDefaultsAndReadDoesNotWrite() {
        val store = MemoryPreferences()
        val prefs = SharedPrefs(store.proxy, clock)
        prefs.updateSettings { it.copy(workdays = emptySet(), morningPreNotifyMin = 10000) }
        val before = store.applies
        repeat(5) {
            assertEquals(PunchSettings.default().workdays, prefs.getSettings().workdays)
            assertEquals(150, prefs.getSettings().morningPreNotifyMin)
            prefs.getHistory()
            PunchRecorder(prefs, clock).ensureStateFresh()
        }
        assertEquals(before, store.applies)
    }

    @Test fun realStorageEditorKeepsTodayHistoryAlignedAndPastEditsIndependent() {
        val store = MemoryPreferences()
        val prefs = SharedPrefs(store.proxy, clock)
        val editor = PunchEditor(prefs, clock)
        val punch = (editor.add(today, 501, PunchBucket.MORNING) as ManualPunchResult.Added).punch
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(today))
        val state = prefs.getState()
        editor.add(today.minusDays(1), 1110, PunchBucket.EVENING)
        assertEquals(state, prefs.getState())
        assertTrue(editor.remove(today, punch))
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(today))
        assertTrue(editor.restore(today, punch))
        assertEquals(state, prefs.getState())
        assertEquals(DayRecord.from(state), prefs.getDayRecord(today))
    }

    @Test fun newerRolloverCompletesBeforeStaleRequestGetsLockWithoutLosingEitherHistory() {
        val store = MemoryPreferences()
        val prefs = SharedPrefs(store.proxy, clock)
        val oldState = PunchState.empty(today).copy(morningPunchTimes = listOf(1000L))
        val newState = PunchState.empty(today.plusDays(1)).copy(morningPunchTimes = listOf(2000L))
        val oldClock = Clock.fixed(now.withHour(2).withMinute(59).withSecond(59).withNano(999_000_000).atZone(zone).toInstant(), zone)
        val newClock = Clock.fixed(now.withHour(3).withMinute(0).atZone(zone).toInstant(), zone)
        prefs.saveState(oldState)
        val waiting = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val writesBeforeStale: Int
            val staleRequest = synchronized(prefs.dataLock) {
                val pending = executor.submit {
                    waiting.countDown()
                    PunchRecorder(prefs, oldClock).ensureStateFresh()
                }
                assertTrue("旧请求已就绪并等待锁", waiting.await(5, TimeUnit.SECONDS))
                PunchRecorder(prefs, newClock).ensureStateFresh()
                prefs.saveState(newState)
                writesBeforeStale = store.applies
                pending
            }
            staleRequest.get(5, TimeUnit.SECONDS)
            assertEquals(newState, prefs.getState())
            assertEquals(DayRecord.from(oldState), prefs.getDayRecord(today))
            assertEquals(DayRecord.from(newState), prefs.getDayRecord(today.plusDays(1)))
            PunchRecorder(prefs, newClock).ensureStateFresh()
            assertEquals(writesBeforeStale, store.applies)
            assertEquals(mapOf(today to DayRecord.from(oldState), today.plusDays(1) to DayRecord.from(newState)), prefs.getHistory())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test fun addSamplesCrossingClockOnceAndKeepsOriginalBusinessDay() {
        val prefs = SharedPrefs(MemoryPreferences().proxy, clock)
        prefs.saveState(PunchState.empty(today))
        val crossing = CrossingClock(zone, now.withHour(2).withMinute(59).withSecond(59).withNano(999_000_000), now.withHour(3).withMinute(0))
        val result = PunchEditor(prefs, crossing).add(today, 21, PunchBucket.OTHER) as ManualPunchResult.Added
        assertEquals(1, crossing.reads)
        assertEquals(now.withMinute(21).atZone(zone).toInstant().toEpochMilli(), result.punch.timeMillis)
        assertEquals(today, prefs.getState().stateDate)
        assertEquals(listOf(result.punch.timeMillis), prefs.getState().otherPunchTimes)
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(today))
        assertNull(prefs.getDayRecord(today.plusDays(1)))
    }

    @Test fun removeSamplesCrossingClockOnceAndKeepsOriginalBusinessDay() {
        val prefs = SharedPrefs(MemoryPreferences().proxy, clock)
        val time = today.atTime(8, 21).atZone(zone).toInstant().toEpochMilli()
        prefs.saveState(PunchState(today, listOf(time), listOf(2000L)))
        val crossing = CrossingClock(zone, now.withHour(2).withMinute(59).withSecond(59).withNano(999_000_000), now.withHour(3).withMinute(0))
        assertTrue(PunchEditor(prefs, crossing).remove(today, Punch(time, PunchBucket.MORNING)))
        assertEquals(1, crossing.reads)
        assertEquals(PunchState(today, emptyList(), listOf(2000L)), prefs.getState())
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(today))
        assertNull(prefs.getDayRecord(today.plusDays(1)))
    }

    @Test fun restoreSamplesCrossingClockOnceAndKeepsOriginalBusinessDay() {
        val prefs = SharedPrefs(MemoryPreferences().proxy, clock)
        val time = today.atTime(8, 21).atZone(zone).toInstant().toEpochMilli()
        prefs.saveState(PunchState(today, emptyList(), listOf(2000L)))
        val crossing = CrossingClock(zone, now.withHour(2).withMinute(59).withSecond(59).withNano(999_000_000), now.withHour(3).withMinute(0))
        assertTrue(PunchEditor(prefs, crossing).restore(today, Punch(time, PunchBucket.MORNING)))
        assertEquals(1, crossing.reads)
        assertEquals(PunchState(today, listOf(time), listOf(2000L)), prefs.getState())
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(today))
        assertNull(prefs.getDayRecord(today.plusDays(1)))
    }

    @Test fun delayedDailyResetEnsureFreshPreservesAlreadyRecordedBusinessDay() {
        val store = MemoryPreferences()
        val prefs = SharedPrefs(store.proxy, clock)
        val newDate = today.plusDays(1)
        val oldRecord = DayRecord(today, listOf(1000L), listOf(2000L))
        prefs.saveDayRecord(oldRecord)
        val state = PunchState(newDate, listOf(3000L), listOf(4000L), listOf(5000L))
        prefs.saveState(state)
        val before = store.applies
        val delayedClock = Clock.fixed(newDate.atTime(9, 0).atZone(zone).toInstant(), zone)
        repeat(2) { PunchRecorder(prefs, delayedClock).ensureStateFresh() }
        assertEquals(state, prefs.getState())
        assertEquals(oldRecord, prefs.getDayRecord(today))
        assertEquals(DayRecord.from(state), prefs.getDayRecord(newDate))
        assertEquals(before, store.applies)
    }

    @Test fun addAfterClockRollbackCreatesHistoryWithoutChangingLaterState() {
        val prefs = SharedPrefs(MemoryPreferences().proxy, clock)
        val laterState = PunchState(today.plusDays(1), listOf(3000L), listOf(4000L), listOf(5000L))
        prefs.saveState(laterState)
        assertNull(prefs.getDayRecord(today))

        val added = PunchEditor(prefs, clock).add(today, 501, PunchBucket.MORNING) as ManualPunchResult.Added

        val expected = DayRecord(today, listOf(added.punch.timeMillis), emptyList())
        assertEquals(today.atTime(8, 21).atZone(zone).toInstant().toEpochMilli(), added.punch.timeMillis)
        assertEquals(expected, prefs.getDayRecord(today))
        assertEquals(laterState, prefs.getState())
        assertEquals(mapOf(today to expected, laterState.stateDate to DayRecord.from(laterState)), prefs.getHistory())
    }

    @Test fun removeAfterClockRollbackUpdatesHistoryWithoutChangingLaterState() {
        val prefs = SharedPrefs(MemoryPreferences().proxy, clock)
        val laterState = PunchState(today.plusDays(1), listOf(3000L), listOf(4000L), listOf(5000L))
        prefs.saveState(laterState)
        val punch = Punch(today.atTime(8, 21).atZone(zone).toInstant().toEpochMilli(), PunchBucket.MORNING)
        val original = DayRecord(today, listOf(1000L, punch.timeMillis), listOf(2000L), listOf(2500L))
        prefs.saveDayRecord(original)

        assertTrue(PunchEditor(prefs, clock).remove(today, punch))

        val expected = original.copy(morningPunchTimes = listOf(1000L))
        assertEquals(expected, prefs.getDayRecord(today))
        assertEquals(laterState, prefs.getState())
        assertEquals(mapOf(today to expected, laterState.stateDate to DayRecord.from(laterState)), prefs.getHistory())
    }

    @Test fun restoreAfterClockRollbackUpdatesHistoryWithoutChangingLaterState() {
        val prefs = SharedPrefs(MemoryPreferences().proxy, clock)
        val laterState = PunchState(today.plusDays(1), listOf(3000L), listOf(4000L), listOf(5000L))
        prefs.saveState(laterState)
        val punch = Punch(today.atTime(8, 21).atZone(zone).toInstant().toEpochMilli(), PunchBucket.MORNING)
        val original = DayRecord(today, listOf(1000L), listOf(2000L), listOf(2500L))
        prefs.saveDayRecord(original)

        assertTrue(PunchEditor(prefs, clock).restore(today, punch))

        val expected = original.copy(morningPunchTimes = listOf(1000L, punch.timeMillis))
        assertEquals(expected, prefs.getDayRecord(today))
        assertEquals(laterState, prefs.getState())
        assertEquals(mapOf(today to expected, laterState.stateDate to DayRecord.from(laterState)), prefs.getHistory())
    }

    private class CrossingClock(
        private val clockZone: ZoneId,
        private val before: LocalDateTime,
        private val after: LocalDateTime
    ) : Clock() {
        var reads = 0
            private set
        override fun getZone(): ZoneId = clockZone
        override fun withZone(zone: ZoneId): Clock = CrossingClock(zone, before, after)
        override fun instant(): Instant = (if (reads++ == 0) before else after).atZone(clockZone).toInstant()
    }

    private class MemoryPreferences {
        private val values = mutableMapOf<String, Any>("scheduleSchemaVersion" to 6)
        var applies = 0
        val proxy: SharedPreferences = Proxy.newProxyInstance(SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java)) { _, method, args ->
            when (method.name) {
                "getAll" -> values.toMap()
                "contains" -> values.containsKey(args!![0])
                "getString", "getStringSet", "getInt", "getLong", "getBoolean", "getFloat" -> values[args!![0]] ?: args[1]
                "edit" -> editor()
                else -> error("Unexpected SharedPreferences call: ${method.name}")
            }
        } as SharedPreferences

        private fun editor(): SharedPreferences.Editor {
            val pending = mutableMapOf<String, Any?>()
            var clear = false
            lateinit var editor: SharedPreferences.Editor
            editor = Proxy.newProxyInstance(SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java)) { _, method, args ->
                when (method.name) {
                    "putString", "putStringSet", "putInt", "putLong", "putBoolean", "putFloat" -> {
                        pending[args!![0] as String] = args[1]; editor
                    }
                    "remove" -> { pending[args!![0] as String] = null; editor }
                    "clear" -> { clear = true; editor }
                    "apply", "commit" -> {
                        if (clear) values.clear()
                        pending.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                        applies++
                        if (method.name == "commit") true else null
                    }
                    else -> error("Unexpected Editor call: ${method.name}")
                }
            } as SharedPreferences.Editor
            return editor
        }
    }
}
