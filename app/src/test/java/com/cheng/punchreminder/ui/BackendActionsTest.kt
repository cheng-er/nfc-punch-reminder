package com.cheng.punchreminder.ui

import com.cheng.punchreminder.alarm.ScheduleCalculator
import com.cheng.punchreminder.alarm.ScheduleResult
import com.cheng.punchreminder.data.*
import com.cheng.punchreminder.detection.PunchRecorder
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class BackendActionsTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = LocalDateTime.of(2027, 1, 1, 0, 29)
    private val today = LocalDate.of(2026, 12, 31)
    private val clock = Clock.fixed(now.atZone(zone).toInstant(), zone)

    @Test fun manualTodayWritesStateAndHistoryAndMapsEarlyMinutesToNextCalendarDay() {
        val prefs = FakePrefs(today)
        val editor = PunchEditor(prefs, clock)
        val result = editor.add(today, 21, PunchBucket.OTHER) as ManualPunchResult.Added
        assertEquals(now.withMinute(21).atZone(zone).toInstant().toEpochMilli(), result.punch.timeMillis)
        assertEquals(listOf(result.punch.timeMillis), prefs.getState().otherPunchTimes)
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(today))
        assertEquals(1, prefs.stateWrites)
        assertEquals(0, prefs.historyWrites)
    }

    @Test fun pastEditsCreateHistoryWithoutChangingTodayAndKeepOtherBuckets() {
        val prefs = FakePrefs(today)
        val editor = PunchEditor(prefs, clock)
        val past = today.minusDays(1)
        val originalState = prefs.getState()
        val morning = editor.add(past, 501, PunchBucket.MORNING) as ManualPunchResult.Added
        val evening = editor.add(past, 1110, PunchBucket.EVENING) as ManualPunchResult.Added
        assertEquals(past.atTime(8, 21).atZone(zone).toInstant().toEpochMilli(), morning.punch.timeMillis)
        assertTrue(editor.remove(past, morning.punch))
        assertEquals(listOf(evening.punch), prefs.getDayRecord(past)?.allPunches())
        assertEquals(originalState, prefs.getState())
        assertEquals(0, prefs.stateWrites)
    }

    @Test fun futureBusinessDatesAndInvalidMinutesAreRejectedWithoutWrites() {
        val prefs = FakePrefs(today)
        val editor = PunchEditor(prefs, clock)
        assertEquals(ManualPunchResult.FutureDate, editor.add(today.plusDays(1), 0, PunchBucket.OTHER))
        assertEquals(ManualPunchResult.InvalidMinute, editor.add(today, -1, PunchBucket.OTHER))
        assertEquals(ManualPunchResult.InvalidMinute, editor.add(today, 1440, PunchBucket.OTHER))
        assertEquals(0, prefs.stateWrites + prefs.historyWrites)
    }

    @Test fun midnightMonthLeapAndRolloverMinuteMappingIsExact() {
        val later = Clock.fixed(LocalDateTime.of(2027, 1, 2, 12, 0).atZone(zone).toInstant(), zone)
        for (date in listOf(LocalDate.of(2024, 2, 29), LocalDate.of(2026, 9, 30), today)) {
            for (minute in listOf(0, 29, 30, 150, 179, 180, 1439)) {
                val editor = PunchEditor(FakePrefs(LocalDate.of(2027, 1, 2)), later)
                val result = editor.add(date, minute, PunchBucket.OTHER) as ManualPunchResult.Added
                val expectedDate = if (minute < 180) date.plusDays(1) else date
                assertEquals(expectedDate.atStartOfDay().plusMinutes(minute.toLong()).atZone(zone)
                    .toInstant().toEpochMilli(), result.punch.timeMillis)
            }
        }
    }

    @Test fun ninetySecondDedupMatchesRecorderAndIsBucketScoped() {
        val prefs = FakePrefs(today)
        val editor = PunchEditor(prefs, clock)
        val first = editor.add(today, 501, PunchBucket.MORNING) as ManualPunchResult.Added
        assertEquals(ManualPunchResult.Duplicate, editor.add(today, 502, PunchBucket.MORNING))
        assertTrue(editor.add(today, 503, PunchBucket.MORNING) is ManualPunchResult.Added)
        assertTrue(editor.add(today, 501, PunchBucket.EVENING) is ManualPunchResult.Added)
        val recorder = PunchRecorder(prefs, clock)
        assertFalse(recorder.markPunched(PunchBucket.MORNING, first.punch.timeMillis + 89_999).added)
        assertTrue(recorder.markPunched(PunchBucket.OTHER, first.punch.timeMillis).added)
        assertFalse(recorder.markPunched(PunchBucket.OTHER, first.punch.timeMillis - 89_999).added)
        assertTrue(recorder.markPunched(PunchBucket.OTHER, first.punch.timeMillis + 90_000).added)
    }

    @Test fun deleteRequiresExactTimestampAndBucketAndUndoRestoresOnlyThatPunch() {
        val prefs = FakePrefs(today)
        val editor = PunchEditor(prefs, clock)
        val punch = (editor.add(today, 501, PunchBucket.MORNING) as ManualPunchResult.Added).punch
        editor.add(today, 503, PunchBucket.MORNING)
        assertFalse(editor.remove(today, punch.copy(timeMillis = punch.timeMillis + 1)))
        assertFalse(editor.remove(today, punch.copy(bucket = PunchBucket.OTHER)))
        assertTrue(editor.remove(today, punch))
        assertFalse(editor.remove(today, punch))
        editor.add(today, 1110, PunchBucket.EVENING)
        assertTrue(restoreDeletedItem(DeletedItem.PunchEntry(today, punch), prefs, editor))
        assertEquals(2, prefs.getState().morningPunchTimes.size)
        assertEquals(1, prefs.getState().eveningPunchTimes.size)
        assertFalse(editor.restore(today, punch))
        assertEquals(DayRecord.from(prefs.getState()), prefs.getDayRecord(today))
    }

    @Test fun punchUndoAfterRolloverRestoresHistoryWithoutReplacingNewToday() {
        val prefs = FakePrefs(today)
        val editor = PunchEditor(prefs, clock)
        val punch = (editor.add(today, 501, PunchBucket.MORNING) as ManualPunchResult.Added).punch
        editor.remove(today, punch)
        val nextClock = Clock.fixed(now.withHour(3).withMinute(0).atZone(zone).toInstant(), zone)
        PunchRecorder(prefs, nextClock).ensureStateFresh()
        val newState = prefs.getState()
        assertTrue(PunchEditor(prefs, nextClock).restore(today, punch))
        assertEquals(newState, prefs.getState())
        assertEquals(listOf(punch), prefs.getDayRecord(today)?.allPunches())
    }

    @Test fun leaveUndoPreservesIdAndOtherLeaves() {
        val prefs = FakePrefs(today)
        val leave = LeavePeriod("original-id", today, today.plusDays(2), LeaveType.OTHER)
        val other = leave.copy(id = "new-id", start = today.plusDays(3), end = today.plusDays(4))
        prefs.saveLeaves(listOf(other))
        assertTrue(restoreDeletedItem(DeletedItem.Leave(leave), prefs, PunchEditor(prefs, clock)))
        assertEquals(listOf(leave, other), prefs.getLeaves())
        assertFalse(restoreDeletedItem(DeletedItem.Leave(leave), prefs, PunchEditor(prefs, clock)))
    }

    @Test fun messagesAreMonotonicAndStaleIdsCannotClearOrUndoNewDeletion() {
        val feedback = UserFeedback()
        val deleted = DeletedItem.PunchEntry(today, Punch(1L, PunchBucket.MORNING))
        val first = feedback.post("删除", deleted = deleted)
        val secondItem = deleted.copy(punch = Punch(2L, PunchBucket.OTHER))
        val second = feedback.post("再次删除", deleted = secondItem)
        assertTrue(second.id > first.id)
        assertEquals("撤销", second.actionLabel)
        feedback.shown(first.id)
        assertEquals(second, feedback.message)
        assertNull(feedback.takeAction(first.id))
        assertEquals(secondItem, feedback.takeAction(second.id))
        assertNull(feedback.message)
        assertNull(feedback.takeAction(second.id))
        val third = feedback.post("普通提示")
        assertTrue(third.id > second.id)
        assertNull(third.actionLabel)
        feedback.shown(third.id)
        assertNull(feedback.message)
    }

    @Test fun errorsAndTimeoutClearUndoAndSetSchedulingIssue() {
        val feedback = UserFeedback()
        val deletion = DeletedItem.PunchEntry(today, Punch(1L, PunchBucket.OTHER))
        val message = feedback.post("已删除", deleted = deletion)
        feedback.shown(message.id)
        assertNull(feedback.takeAction(message.id))
        assertTrue(feedback.post("失败", isError = true).isError)
        assertNull(ScheduleFeedback.issue(ScheduleResult.Scheduled))
        assertNull(ScheduleFeedback.issue(ScheduleResult.Skipped("休息")))
        assertEquals("缺少权限: SCHEDULE_EXACT_ALARM", ScheduleFeedback.issue(ScheduleResult.PermissionMissing("SCHEDULE_EXACT_ALARM")))
        assertEquals("失败原因", ScheduleFeedback.issue(ScheduleResult.Failed("失败原因")))
        assertEquals("部分排程失败: 缺少权限: P；失败原因", ScheduleFeedback.issue(ScheduleResult.Partial(
            listOf(ScheduleResult.PermissionMissing("P"), ScheduleResult.Failed("失败原因")))))
        assertEquals(ScheduleFeedback.EXACT_PERMISSION_ISSUE, ScheduleFeedback.issueOnRefresh(null, false))
        assertNull(ScheduleFeedback.issueOnRefresh(ScheduleFeedback.EXACT_PERMISSION_ISSUE, true))
        assertEquals("失败原因", ScheduleFeedback.issueOnRefresh("失败原因", true))
    }

    @Test fun successfulSettingsAreQuietActiveOperationsNotifyAndFailuresAreErrors() {
        for (result in listOf(ScheduleResult.Scheduled, ScheduleResult.Skipped("无工作日"))) {
            assertNull(ScheduleFeedback.notification(result))
            assertEquals(ScheduleNotice("闹钟已重新排程", false),
                ScheduleFeedback.notification(result, "闹钟已重新排程"))
            assertEquals(ScheduleNotice("已添加休假", false), ScheduleFeedback.notification(result, "已添加休假"))
            assertNull(ScheduleFeedback.issue(result))
        }
        for (result in listOf(ScheduleResult.PermissionMissing("P"), ScheduleResult.Failed("失败"),
            ScheduleResult.Partial(listOf(ScheduleResult.Failed("失败"))))) {
            val notice = ScheduleFeedback.notification(result, "成功")!!
            assertTrue(notice.isError)
            assertEquals(ScheduleFeedback.issue(result), notice.text)
        }
    }

    @Test fun refreshMergesIntoLatestInteractionFieldsAndUsesCurrentMonthOverview() {
        val perms = PermissionState(true, true, true, true, true, true, true)
        val data = MainDataSnapshot(now, PunchSettings.default(), PunchState.empty(today), emptyMap(),
            emptyList(), perms, "钱包", AppCandidate("captured", "应用"), ScheduleCalculator(zone))
        val current = MainUiState(today = today, state = PunchState.empty(today),
            displayedMonth = YearMonth.of(2027, 2), selectedDate = today.minusDays(10),
            userMessage = UserMessage(9, "新提示"), lastTestResult = CalibrationTestResult.NotDetected("wallet"),
            calibrationCandidates = listOf(AppCandidate("recent", "最近应用")))
        val overview = MonthOverview.calculate(current.displayedMonth, today, data.settings, data.history, data.leaves)
        val merged = data.merge(current, overview)
        assertTrue(merged.loaded)
        assertEquals(today, merged.today)
        assertEquals(current.displayedMonth, merged.displayedMonth)
        assertEquals(current.selectedDate, merged.selectedDate)
        assertEquals(current.userMessage, merged.userMessage)
        assertEquals(current.lastTestResult, merged.lastTestResult)
        assertEquals(listOf("captured", "recent"), merged.calibrationCandidates.map { it.packageName })
        assertEquals("钱包", merged.walletAppLabel)
        assertEquals(overview.statuses, merged.monthStatuses)
        assertEquals(overview.summary, merged.monthSummary)
        assertEquals(SettingsLimits(150, 30), merged.limits)
    }

    @Test fun calibrationRequeryCandidatesMergeAheadOfExistingAndDedupByPackage() {
        val perms = PermissionState(true, true, true, true, true, true, true)
        // 回前台重查到的候选要并入列表:无障碍捕获的包名在最前,既有候选保留,同包名去重。
        val data = MainDataSnapshot(now, PunchSettings.default(), PunchState.empty(today), emptyMap(),
            emptyList(), perms, null, AppCandidate("captured", null), ScheduleCalculator(zone),
            recentCandidates = listOf(AppCandidate("wallet", "钱包"), AppCandidate("recent", null)))
        val current = MainUiState(today = today, state = PunchState.empty(today),
            calibrationCandidates = listOf(AppCandidate("recent", "最近应用"), AppCandidate("stale", null)))
        val merged = data.merge(current, MonthOverview.calculate(
            current.displayedMonth, today, data.settings, data.history, data.leaves))
        assertEquals(listOf("captured", "wallet", "recent", "stale"),
            merged.calibrationCandidates.map { it.packageName })
    }

    @Test fun ensureFreshWritesOnceAndListenerStyleRefreshConverges() {
        val prefs = FakePrefs(today.minusDays(1))
        val recorder = PunchRecorder(prefs, clock)
        repeat(5) { recorder.ensureStateFresh() }
        assertEquals(1, prefs.stateWrites)
        assertEquals(today, prefs.getState().stateDate)
    }
}

private class FakePrefs(date: LocalDate) : Prefs {
    private var settings = PunchSettings.default()
    private var state = PunchState.empty(date)
    private val history = mutableMapOf<LocalDate, DayRecord>()
    private var leaves = emptyList<LeavePeriod>()
    var stateWrites = 0
    var historyWrites = 0
    override fun getSettings() = settings
    override fun updateSettings(transform: (PunchSettings) -> PunchSettings) { settings = transform(settings) }
    override fun getState() = state
    override fun saveState(state: PunchState) { this.state = state; history[state.stateDate] = DayRecord.from(state); stateWrites++ }
    override fun resetDailyState(date: LocalDate) { saveState(PunchState.empty(date)) }
    override fun getHistory(): Map<LocalDate, DayRecord> = history.toMap()
    override fun getDayRecord(date: LocalDate) = history[date]
    override fun saveDayRecord(record: DayRecord) { history[record.date] = record; historyWrites++ }
    override fun getLeaves() = leaves
    override fun saveLeaves(leaves: List<LeavePeriod>) { this.leaves = leaves }
    override fun getCalibrationCapture() = CalibrationCapture.inactive()
    override fun startCalibrationCapture(untilMillis: Long) = Unit
    override fun saveCalibrationPackage(packageName: String, atMillis: Long) = Unit
    override fun clearCalibrationCapture() = Unit
    override fun getWidgetCaptureArmedUntil() = 0L
    override fun setWidgetCaptureArmedUntil(untilMillis: Long) = Unit
    var currentLaunchManagementConfirmed = false
    override fun isLaunchManagementConfirmed() = currentLaunchManagementConfirmed
    override fun setLaunchManagementConfirmed(confirmed: Boolean) { currentLaunchManagementConfirmed = confirmed }
}
