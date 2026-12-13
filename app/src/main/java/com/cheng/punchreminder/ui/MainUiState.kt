package com.cheng.punchreminder.ui

import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.LeaveType
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.Slot
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

// 本文件是前后端约定:字段/类型的增删改须经设计方同意。

data class PermissionState(
    val hasUsageAccess: Boolean,
    val canScheduleExactAlarms: Boolean,
    val hasPostNotifications: Boolean,
    val canUseFullScreenIntent: Boolean,
    val isIgnoringBatteryOptimizations: Boolean,
    val isAccessibilityEnabled: Boolean,
    val canDrawOverlays: Boolean,
    /** 用户已确认在荣耀"启动管理"里放行后台运行(系统无法查询,只能靠用户确认)。 */
    val launchManagementConfirmed: Boolean = false
)

sealed interface CalibrationTestResult {
    data class Detected(val packageName: String) : CalibrationTestResult
    data class NotDetected(val packageName: String) : CalibrationTestResult
    data class CannotTest(val reason: String) : CalibrationTestResult
}

/** 今天(业务日)属于哪类日子,决定首页头卡的文案。 */
sealed interface TodayKind {
    data object Workday : TodayKind
    data object RestDay : TodayKind
    data class OnLeave(val type: LeaveType) : TodayKind
}

/** 下一次真正会触发的提醒(已考虑工作日与休假)。 */
data class NextReminder(val slot: Slot, val at: LocalDateTime)

/** 当前显示月份的统计,口径与 [MainUiState.monthStatuses] 一致。leave 含 LEAVE 与 OTHER。 */
data class MonthSummary(val done: Int, val partial: Int, val missed: Int, val leave: Int)

/** 提前提醒可设的上限(分钟),来自 ScheduleSettingsPolicy;下限恒为 0。 */
data class SettingsLimits(val morningPreNotifyMax: Int, val eveningPreNotifyMax: Int)

/** 校准候选应用;label 查不到时为 null,界面回退显示包名。 */
data class AppCandidate(val packageName: String, val label: String?)

/** 待确认的备份导入预览数字(解析成功、尚未执行合并)。 */
data class ImportPreview(val days: Int, val punches: Int, val leaves: Int)

/** 一次性提示。界面展示后调 [MainActions.onMessageShown];有 actionLabel 时点击调 [MainActions.onMessageAction]。 */
data class UserMessage(
    val id: Long,
    val text: String,
    val isError: Boolean = false,
    val actionLabel: String? = null
)

data class MainUiState(
    /** 首次后台加载完成前为 false,界面可显示占位。 */
    val loaded: Boolean = false,
    /** 业务日(03:00 前算前一天)。界面一律用它代替 LocalDate.now()。 */
    val today: LocalDate = LocalDate.now(),
    val todayKind: TodayKind = TodayKind.Workday,
    val settings: PunchSettings = PunchSettings.default(),
    val state: PunchState = PunchState.empty(LocalDate.now()),
    val permissionState: PermissionState = PermissionState(
        hasUsageAccess = false,
        canScheduleExactAlarms = false,
        hasPostNotifications = false,
        canUseFullScreenIntent = false,
        isIgnoringBatteryOptimizations = false,
        isAccessibilityEnabled = false,
        canDrawOverlays = false
    ),
    val history: Map<LocalDate, DayRecord> = emptyMap(),
    val leaves: List<LeavePeriod> = emptyList(),
    val displayedMonth: YearMonth = YearMonth.now(),
    val selectedDate: LocalDate = LocalDate.now(),
    /** displayedMonth 内每一天的状态,整月算一次。 */
    val monthStatuses: Map<LocalDate, CalendarDayStatus> = emptyMap(),
    val monthSummary: MonthSummary = MonthSummary(done = 0, partial = 0, missed = 0, leave = 0),
    /** null = 没有工作日,不会再提醒。 */
    val nextReminder: NextReminder? = null,
    val limits: SettingsLimits = SettingsLimits(morningPreNotifyMax = 0, eveningPreNotifyMax = 0),
    /** 当前钱包包名对应的应用名;未校准或查不到时为 null。 */
    val walletAppLabel: String? = null,
    val calibrationCandidates: List<AppCandidate> = emptyList(),
    val lastTestResult: CalibrationTestResult? = null,
    /** 最近一次排程的持续性问题(缺权限/失败);排程成功即为 null。首页醒目展示。 */
    val scheduleIssue: String? = null,
    /** 非 null = 有待确认的备份导入,界面弹确认对话框。 */
    val importPreview: ImportPreview? = null,
    val userMessage: UserMessage? = null
)
