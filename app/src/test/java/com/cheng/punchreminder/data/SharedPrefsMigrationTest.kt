package com.cheng.punchreminder.data

import android.content.SharedPreferences
import com.cheng.punchreminder.detection.PunchRecorder
import java.lang.reflect.Proxy
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 旧存储升级到 schema 6:迁移结束时必须满足"当日状态 = history[stateDate]"。只替代 Android 存储接口。 */
class SharedPrefsMigrationTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val date = LocalDate.of(2026, 6, 19)

    private fun clockAt(day: LocalDate, time: LocalTime) = Clock.fixed(day.atTime(time).atZone(zone).toInstant(), zone)
    private fun millis(day: LocalDate, time: LocalTime) = day.atTime(time).atZone(zone).toInstant().toEpochMilli()

    @Test fun schema1SinglePunchWithoutHistoryIsBackfilledAndSurvivesRollover() =
        assertLegacySinglePunchSurvivesRollover(schema = 1)

    @Test fun schema3SinglePunchWithoutHistoryIsBackfilledAndSurvivesRollover() =
        assertLegacySinglePunchSurvivesRollover(schema = 3)

    private fun assertLegacySinglePunchSurvivesRollover(schema: Int) {
        val punch = millis(date, LocalTime.of(8, 20))
        assertEquals(1781828400000L, punch)
        val store = MemoryStore(
            "scheduleSchemaVersion" to schema,
            "stateDate" to date.toString(),
            "morningPunched" to true,
            "morningPunchTime" to punch
        )
        val prefs = SharedPrefs(store.proxy, clockAt(date, LocalTime.of(9, 0)))

        val state = prefs.getState()
        assertEquals(PunchState(date, listOf(punch), emptyList(), emptyList()), state)
        assertEquals(DayRecord.from(state), prefs.getDayRecord(date))
        assertEquals(6, store.values["scheduleSchemaVersion"])
        assertEquals(1, store.applies)

        val nextDay = date.plusDays(1)
        assertTrue(PunchRecorder(prefs, clockAt(nextDay, LocalTime.of(9, 0))).ensureStateFresh())
        assertEquals(PunchState.empty(nextDay), prefs.getState())
        assertEquals(DayRecord(date, listOf(punch), emptyList(), emptyList()), prefs.getDayRecord(date))
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(nextDay))
    }

    @Test fun schema5SplitHistoryIsMergedIntoStateAndKeptAfterNextWrite() {
        val day = date.plusDays(1)
        val first = millis(day, LocalTime.of(3, 0, 0, 1_000_000))
        assertEquals(1781895600001L, first)
        val store = MemoryStore(
            "scheduleSchemaVersion" to 5,
            "stateDate" to day.toString(),
            "morningPunchTimes" to "[]",
            "eveningPunchTimes" to "[]",
            "otherPunchTimes" to "[]",
            "history" to PrefsJson.historyToJson(mapOf(day to DayRecord(day, emptyList(), listOf(first))))
        )
        val clock = clockAt(day, LocalTime.of(3, 2))
        val prefs = SharedPrefs(store.proxy, clock)

        assertEquals(listOf(first), prefs.getState().eveningPunchTimes)
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(day))
        assertEquals(6, store.values["scheduleSchemaVersion"])

        val second = clock.millis()
        assertTrue(PunchRecorder(prefs, clock).markPunched(Slot.EVENING, second).added)
        assertEquals(listOf(first, second), prefs.getState().eveningPunchTimes)
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(day))
    }

    @Test fun partialOverlapMergesToSortedUnionWithoutDuplicatesInOneApply() {
        val past = date.minusDays(1)
        val pastRecord = DayRecord(past, listOf(10L), listOf(20L), listOf(30L))
        val store = MemoryStore(
            "scheduleSchemaVersion" to 5,
            "stateDate" to date.toString(),
            "morningPunchTimes" to "[300,100,100]",
            "eveningPunchTimes" to "[500]",
            "otherPunchTimes" to "[]",
            "morningPunched" to true,
            "morningPunchTime" to 100L,
            "eveningPunched" to true,
            "eveningPunchTime" to 500L,
            "history" to PrefsJson.historyToJson(mapOf(
                past to pastRecord,
                date to DayRecord(date, listOf(300L, 200L), emptyList(), listOf(700L, 600L, 700L))
            ))
        )
        val prefs = SharedPrefs(store.proxy, clockAt(date, LocalTime.of(9, 0)))

        val expected = PunchState(date, listOf(100L, 200L, 300L), listOf(500L), listOf(600L, 700L))
        assertEquals(expected, prefs.getState())
        assertEquals(mapOf(past to pastRecord, date to DayRecord.from(expected)), prefs.getHistory())
        assertEquals(1, store.applies)
        assertEquals(true, store.values["morningPunched"])
        assertEquals(100L, store.values["morningPunchTime"])
        assertEquals(true, store.values["eveningPunched"])
        assertEquals(500L, store.values["eveningPunchTime"])
        assertEquals(6, store.values["scheduleSchemaVersion"])
    }

    @Test fun legacyEveningOnlyStateMergesWithLegacyHistoryEntry() {
        val morning = millis(date, LocalTime.of(8, 30))
        val evening = millis(date, LocalTime.of(18, 5))
        val store = MemoryStore(
            "scheduleSchemaVersion" to 3,
            "stateDate" to date.toString(),
            "eveningPunched" to true,
            "eveningPunchTime" to evening,
            "history" to """{"$date":{"mp":true,"mt":$morning,"ep":false,"et":0}}"""
        )
        val prefs = SharedPrefs(store.proxy, clockAt(date, LocalTime.of(19, 0)))

        val expected = PunchState(date, listOf(morning), listOf(evening), emptyList())
        assertEquals(expected, prefs.getState())
        assertEquals(DayRecord.from(expected), prefs.getDayRecord(date))
        assertEquals(1, store.applies)
    }

    @Test fun schema6StepUsesSchema4ConversionResultNotStaleStoredList() {
        val punch = millis(date, LocalTime.of(8, 20))
        val store = MemoryStore(
            "scheduleSchemaVersion" to 3,
            "stateDate" to date.toString(),
            "morningPunchTimes" to "[999]",
            "morningPunched" to true,
            "morningPunchTime" to punch
        )
        val prefs = SharedPrefs(store.proxy, clockAt(date, LocalTime.of(9, 0)))

        val expected = PunchState(date, listOf(punch), emptyList(), emptyList())
        assertEquals(expected, prefs.getState())
        assertEquals(DayRecord.from(expected), prefs.getDayRecord(date))
        assertEquals(1, store.applies)
    }

    @Test fun schema5To6AlsoRemovesRetiredSkipHolidaysAndEveningJudgeKeys() {
        val store = MemoryStore(
            "scheduleSchemaVersion" to 5,
            "stateDate" to date.toString(),
            "morningPunchTimes" to "[]",
            "eveningPunchTimes" to "[]",
            "otherPunchTimes" to "[]",
            "skipHolidays" to true,
            "eveningJudge" to false
        )
        val prefs = SharedPrefs(store.proxy, clockAt(date, LocalTime.of(9, 0)))

        prefs.getSettings()
        assertFalse(store.values.containsKey("skipHolidays"))
        assertFalse(store.values.containsKey("eveningJudge"))
        assertEquals(6, store.values["scheduleSchemaVersion"])
        assertEquals(1, store.applies)
    }

    @Test fun corruptHistoryTextIsLeftByteIdenticalAndStateUntouched() {
        val corrupt = """{"2026-06-19":{"m":[100],"e":[""" // 截断的 JSON
        val store = MemoryStore(
            "scheduleSchemaVersion" to 5,
            "stateDate" to date.toString(),
            "morningPunchTimes" to "[200]",
            "eveningPunchTimes" to "[]",
            "otherPunchTimes" to "[]",
            "history" to corrupt
        )
        val before = store.values.toMap()
        val prefs = SharedPrefs(store.proxy, clockAt(date, LocalTime.of(9, 0)))

        assertEquals(PunchState(date, listOf(200L), emptyList(), emptyList()), prefs.getState())
        assertEquals(6, store.values["scheduleSchemaVersion"])
        assertTrue(corrupt.toByteArray().contentEquals((store.values["history"] as String).toByteArray()))
        assertEquals(before - "scheduleSchemaVersion", store.values - "scheduleSchemaVersion")
        assertEquals(1, store.applies)
    }

    @Test fun freshStoreMigratesToSchema6WithoutCreatingHistory() {
        val store = MemoryStore()
        val clock = clockAt(date, LocalTime.of(9, 0))
        val prefs = SharedPrefs(store.proxy, clock)

        assertEquals(PunchState.empty(date), prefs.getState())
        assertEquals(6, store.values["scheduleSchemaVersion"])
        assertNull(store.values["stateDate"])
        assertNull(store.values["history"])
        assertTrue(prefs.getHistory().isEmpty())
        assertEquals(1, store.applies)

        repeat(3) {
            prefs.getState()
            prefs.getSettings()
            prefs.getHistory()
        }
        assertEquals(1, store.applies)
    }

    @Test fun schema6StoreIsNeverRewrittenByReads() {
        val day = date.plusDays(1)
        val store = MemoryStore(
            "scheduleSchemaVersion" to 6,
            "stateDate" to day.toString(),
            "morningPunchTimes" to "[]",
            "eveningPunchTimes" to "[]",
            "otherPunchTimes" to "[]",
            "history" to PrefsJson.historyToJson(mapOf(day to DayRecord(day, emptyList(), listOf(1000L))))
        )
        val clock = clockAt(day, LocalTime.of(9, 0))
        val prefs = SharedPrefs(store.proxy, clock)

        repeat(5) {
            prefs.getState()
            prefs.getSettings()
            prefs.getHistory()
            assertFalse(PunchRecorder(prefs, clock).ensureStateFresh())
        }
        assertEquals(0, store.applies)
        assertEquals(emptyList<Long>(), prefs.getState().eveningPunchTimes)
    }

    @Test fun migrationRunsOnceThenReadsDoNotWrite() {
        val store = MemoryStore(
            "scheduleSchemaVersion" to 5,
            "stateDate" to date.toString(),
            "morningPunchTimes" to "[100]",
            "eveningPunchTimes" to "[]",
            "otherPunchTimes" to "[]"
        )
        val clock = clockAt(date, LocalTime.of(9, 0))
        val prefs = SharedPrefs(store.proxy, clock)

        repeat(5) {
            prefs.getState()
            prefs.getSettings()
            prefs.getHistory()
            assertFalse(PunchRecorder(prefs, clock).ensureStateFresh())
        }
        assertEquals(1, store.applies)
        assertEquals(DayRecord(date, listOf(100L), emptyList(), emptyList()), prefs.getDayRecord(date))
        assertEquals(1, SharedPrefs(store.proxy, clock).getHistory().size)
        assertEquals(1, store.applies)
    }

    /** 与 Android 一致:editor 的修改在 apply 前对 getXxx 不可见。 */
    private class MemoryStore(vararg initial: Pair<String, Any>) {
        val values = mutableMapOf(*initial)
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
            lateinit var editor: SharedPreferences.Editor
            editor = Proxy.newProxyInstance(SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java)) { _, method, args ->
                when (method.name) {
                    "putString", "putStringSet", "putInt", "putLong", "putBoolean", "putFloat" -> {
                        pending[args!![0] as String] = args[1]; editor
                    }
                    "remove" -> { pending[args!![0] as String] = null; editor }
                    "apply", "commit" -> {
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
