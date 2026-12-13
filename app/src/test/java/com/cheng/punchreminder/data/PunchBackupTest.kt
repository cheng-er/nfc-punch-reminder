package com.cheng.punchreminder.data

import com.cheng.punchreminder.testing.MemoryPrefs
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PunchBackupTest {
    private val today = LocalDate.of(2026, 10, 13)

    private fun prefs(
        state: PunchState = PunchState.empty(today),
        settings: PunchSettings = PunchSettings.default(),
        leaves: List<LeavePeriod> = emptyList()
    ) = MemoryPrefs(state, settings, leaves)

    private fun parseOk(text: String): BackupDocument =
        (PunchBackup.parse(text) as BackupParseResult.Ok).document

    @Test
    fun exportParseImportRoundTripIsLossless() {
        val yesterday = today.minusDays(1)
        val settings = PunchSettings.default().copy(
            walletPackage = "com.example.wallet",
            morningDeadlineMin = 500,
            eveningPreNotifyMin = 10,
            workdays = setOf(1, 2, 3)
        )
        val leaves = listOf(
            LeavePeriod("a", yesterday, today, LeaveType.LEAVE),
            LeavePeriod("b", today.plusDays(1), today.plusDays(2), LeaveType.OTHER)
        )
        val source = prefs(
            state = PunchState(today, listOf(100L, 200L), listOf(300L), listOf(400L)),
            settings = settings,
            leaves = leaves
        )
        source.saveDayRecord(DayRecord(yesterday, listOf(50L), listOf(60L), listOf(70L)))

        val json = PunchBackup.export(source, 42_000L)
        val root = JSONObject(json)
        assertEquals("punch-reminder", root.getString("app"))
        assertEquals(1, root.getInt("format"))
        assertEquals(6, root.getInt("schemaVersion"))
        assertEquals(42_000L, root.getLong("exportedAt"))

        val doc = parseOk(json)
        assertEquals(2, doc.dayCount)
        assertEquals(7, doc.punchCount)
        assertEquals(2, doc.leaveCount)

        val target = prefs()
        val summary = PunchBackup.import(target, doc, today)
        assertEquals(1, summary.addedDays)
        assertEquals(7, summary.addedPunches)
        assertEquals(2, summary.addedLeaves)

        assertEquals(source.getHistory(), target.getHistory())
        assertEquals(leaves, target.getLeaves())
        assertEquals(settings, target.getSettings())
        assertEquals(source.getState(), target.getState())
    }

    @Test
    fun importMergesHistoryPerBucketAsSortedUnionOfExactTimestamps() {
        val prefs = prefs(state = PunchState(today, listOf(100L, 300L), listOf(500L), listOf(900L)))
        val incoming = parseOk(
            """{"app":"punch-reminder","format":1,"schemaVersion":6,"exportedAt":1,
                "settings":{},"leaves":[],"history":{"$today":
                {"m":[300,200,100],"e":[600],"o":[900,800]}}}"""
        )

        val summary = PunchBackup.import(prefs, incoming, today)

        assertEquals(0, summary.addedDays)
        assertEquals(3, summary.addedPunches)
        assertEquals(0, summary.addedLeaves)
        assertEquals(
            PunchState(today, listOf(100L, 200L, 300L), listOf(500L, 600L), listOf(800L, 900L)),
            prefs.getState()
        )
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(today))
    }

    @Test
    fun importKeepsStateEqualToHistoryStateDateWhenMergedDayIsNotToday() {
        val yesterday = today.minusDays(1)
        val prefs = prefs(state = PunchState(today, listOf(1L), emptyList(), emptyList()))
        val incoming = parseOk(
            """{"app":"punch-reminder","format":1,"schemaVersion":6,"exportedAt":1,
                "settings":{},"leaves":[],"history":{"$yesterday":
                {"m":[10],"e":[20],"o":[]}}}"""
        )

        PunchBackup.import(prefs, incoming, today)

        assertEquals(PunchState(today, listOf(1L), emptyList(), emptyList()), prefs.getState())
        assertEquals(DayRecord(yesterday, listOf(10L), listOf(20L), emptyList()), prefs.getDayRecord(yesterday))
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(today))
    }

    @Test
    fun importRollsStaleStateForwardToTodayBeforeMerging() {
        val staleDay = today.minusDays(2)
        val prefs = prefs(state = PunchState(staleDay, listOf(7L), emptyList(), emptyList()))
        val incoming = parseOk(
            """{"app":"punch-reminder","format":1,"schemaVersion":6,"exportedAt":1,
                "settings":{},"leaves":[],"history":{"$today":{"m":[11],"e":[],"o":[]}}}"""
        )

        PunchBackup.import(prefs, incoming, today)

        assertEquals(PunchState(today, listOf(11L), emptyList(), emptyList()), prefs.getState())
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(today))
        assertEquals(DayRecord(staleDay, listOf(7L), emptyList(), emptyList()), prefs.getDayRecord(staleDay))
    }

    @Test
    fun leavesMergeByIdAndFileWinsOnConflict() {
        val prefs = prefs(
            leaves = listOf(
                LeavePeriod("keep", today, today.plusDays(1), LeaveType.LEAVE),
                LeavePeriod("clash", today.plusDays(3), today.plusDays(4), LeaveType.LEAVE)
            )
        )
        val incoming = parseOk(
            """{"app":"punch-reminder","format":1,"schemaVersion":6,"exportedAt":1,
                "settings":{},"history":{},"leaves":[
                {"id":"clash","start":"${today.plusDays(5)}","end":"${today.plusDays(6)}","type":"OTHER"},
                {"id":"new","start":"${today.plusDays(7)}","end":"${today.plusDays(8)}","type":"LEAVE"}]}"""
        )

        val summary = PunchBackup.import(prefs, incoming, today)

        assertEquals(1, summary.addedLeaves)
        assertEquals(
            listOf(
                LeavePeriod("keep", today, today.plusDays(1), LeaveType.LEAVE),
                LeavePeriod("clash", today.plusDays(5), today.plusDays(6), LeaveType.OTHER),
                LeavePeriod("new", today.plusDays(7), today.plusDays(8), LeaveType.LEAVE)
            ),
            prefs.getLeaves()
        )
    }

    @Test
    fun corruptForeignOrNewerDocumentsAreRejected() {
        assertTrue(PunchBackup.parse("{not json") is BackupParseResult.Invalid)
        assertTrue(PunchBackup.parse("""{"app":"other-app","format":1}""") is BackupParseResult.Invalid)
        assertTrue(PunchBackup.parse("""{"format":1}""") is BackupParseResult.Invalid)
        assertTrue(
            PunchBackup.parse("""{"app":"punch-reminder","format":2,"history":{},"leaves":[]}""")
                is BackupParseResult.Invalid
        )
        val corrupt = PunchBackup.parse(
            """{"app":"punch-reminder","format":1,"history":{"2026-10-13":{"m":[""""
        )
        assertTrue(corrupt is BackupParseResult.Invalid)
    }

    @Test
    fun importNormalizesIllegalSettingsThroughPolicy() {
        val prefs = prefs()
        val incoming = parseOk(
            """{"app":"punch-reminder","format":1,"schemaVersion":6,"exportedAt":1,
                "settings":{"walletPackage":"pkg","morningDeadlineMin":0,"eveningDeadlineMin":3000,
                "morningPreNotifyMin":9999,"eveningPreNotifyMin":-5,"workdays":[9,1,2],
                "alarmStrong":false},"history":{},"leaves":[]}"""
        )

        PunchBackup.import(prefs, incoming, today)

        val settings = prefs.getSettings()
        assertEquals("pkg", settings.walletPackage)
        assertEquals(setOf(1, 2), settings.workdays)
        assertFalse(settings.alarmStrong)
        assertEquals(ScheduleSettingsPolicy.normalize(PrefsJson.settingsFromJson(
            JSONObject("""{"walletPackage":"pkg","morningDeadlineMin":0,"eveningDeadlineMin":3000,
                "morningPreNotifyMin":9999,"eveningPreNotifyMin":-5,"workdays":[9,1,2],
                "alarmStrong":false}"""))), settings)
        assertTrue(settings.morningDeadlineMin >= WorkSchedule.MORNING_WINDOW_START_SEC / 60 + 1)
        assertTrue(settings.eveningDeadlineMin <= 1439)
        assertTrue(settings.morningPreNotifyMin in 0..ScheduleSettingsPolicy.morningPreNotifyMax(settings))
        assertEquals(0, settings.eveningPreNotifyMin)
    }

    @Test
    fun missingSectionsImportAsEmptyAndDefaults() {
        val prefs = prefs()
        val doc = parseOk("""{"app":"punch-reminder","format":1}""")

        val summary = PunchBackup.import(prefs, doc, today)

        assertEquals(ImportSummary(0, 0, 0), summary)
        assertEquals(PunchSettings.default(), prefs.getSettings())
        assertEquals(PunchState.empty(today), prefs.getState())
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(today))
    }
}
