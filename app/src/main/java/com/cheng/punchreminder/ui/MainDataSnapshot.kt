package com.cheng.punchreminder.ui

import com.cheng.punchreminder.alarm.ScheduleCalculator
import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.ScheduleSettingsPolicy
import java.time.LocalDate
import java.time.LocalDateTime

/** 后台计算的数据;合并时不携带后台启动时的用户交互字段。 */
class MainDataSnapshot(
    val now: LocalDateTime,
    val settings: PunchSettings,
    val state: PunchState,
    val history: Map<LocalDate, DayRecord>,
    val leaves: List<LeavePeriod>,
    val permissionState: PermissionState,
    val walletAppLabel: String?,
    val capturedCandidate: AppCandidate?,
    calculator: ScheduleCalculator,
    /** 校准窗口内重新查询到的最近前台应用(C8:回前台自动重查);窗口外为空表。 */
    val recentCandidates: List<AppCandidate> = emptyList()
) {
    val today = businessToday(now)
    private val todayKind = classifyToday(today, settings, leaves)
    private val nextReminder = NextReminderText.next(settings, now, calculator, leaves, state)
    private val limits = SettingsLimits(ScheduleSettingsPolicy.morningPreNotifyMax(settings),
        ScheduleSettingsPolicy.eveningPreNotifyMax(settings))

    fun merge(current: MainUiState, overview: MonthOverview): MainUiState = current.copy(
        loaded = true,
        today = today,
        todayKind = todayKind,
        settings = settings,
        state = state,
        permissionState = permissionState,
        history = history,
        leaves = leaves,
        monthStatuses = overview.statuses,
        monthSummary = overview.summary,
        nextReminder = nextReminder,
        limits = limits,
        walletAppLabel = walletAppLabel,
        calibrationCandidates = (listOfNotNull(capturedCandidate) + recentCandidates + current.calibrationCandidates)
            .distinctBy { it.packageName },
        scheduleIssue = ScheduleFeedback.issueOnRefresh(current.scheduleIssue, permissionState.canScheduleExactAlarms)
    )
}
