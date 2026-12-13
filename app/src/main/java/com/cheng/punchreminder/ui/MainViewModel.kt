package com.cheng.punchreminder.ui

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cheng.punchreminder.alarm.AlarmScheduler
import com.cheng.punchreminder.alarm.AlarmTestAction
import com.cheng.punchreminder.alarm.MissedAlarmDispatcher
import com.cheng.punchreminder.alarm.ScheduleCalculator
import com.cheng.punchreminder.alarm.ScheduleResult
import com.cheng.punchreminder.data.BackupDocument
import com.cheng.punchreminder.data.BackupParseResult
import com.cheng.punchreminder.data.CalibrationCapture
import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.DiagnosticLog
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.LeaveType
import com.cheng.punchreminder.data.PUNCH_PREFS_FILE_NAME
import com.cheng.punchreminder.data.Punch
import com.cheng.punchreminder.data.PunchBackup
import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.data.isUiDataPreference
import com.cheng.punchreminder.detection.CalibrationDetector
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.detection.UsageDetector
import com.cheng.punchreminder.permissions.Permissions
import com.cheng.punchreminder.widget.PunchWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID

class MainViewModel(application: Application) : AndroidViewModel(application), MainActions {
    private val appContext = application.applicationContext
    private val clock = Clock.systemDefaultZone()
    private val prefs = SharedPrefs(appContext)
    private val permissions = Permissions(appContext)
    private val usageDetector = UsageDetector(appContext)
    private val calibrationDetector = CalibrationDetector(usageDetector)
    private val scheduler = AlarmScheduler(appContext, prefs)
    private val punchEditor = PunchEditor(prefs, clock)
    private val scheduleCalculator = ScheduleCalculator(clock.zone)
    private val feedback = UserFeedback()
    private val observedPrefs = appContext.getSharedPreferences(PUNCH_PREFS_FILE_NAME, Context.MODE_PRIVATE)
    private var debounceJob: Job? = null
    private var timedRefreshJob: Job? = null
    private var refreshSequence = 0L
    private var calibrationSequence = 0L
    // SharedPreferences 仅弱引用监听器,必须持有字段并在 onCleared 注销。
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (isUiDataPreference(key)) {
            debounceJob?.cancel()
            debounceJob = viewModelScope.launch {
                delay(300)
                requestRefresh(checkDueAlarms = false)
            }
        }
    }

    private val initialToday = businessToday(LocalDateTime.now(clock))
    var uiState by mutableStateOf(MainUiState(
        today = initialToday,
        state = PunchState.empty(initialToday),
        displayedMonth = YearMonth.from(initialToday),
        selectedDate = initialToday
    ))
        private set

    init {
        observedPrefs.registerOnSharedPreferenceChangeListener(preferenceListener)
        refresh()
    }

    override fun refresh() {
        requestRefresh(checkDueAlarms = true)
    }

    private fun requestRefresh(checkDueAlarms: Boolean) {
        val sequence = ++refreshSequence
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                val refreshClock: Clock
                val settings: PunchSettings
                val state: PunchState
                val history: Map<LocalDate, DayRecord>
                val leaves: List<LeavePeriod>
                val capture: CalibrationCapture
                val rolledOver: Boolean
                synchronized(prefs.dataLock) {
                    refreshClock = Clock.fixed(clock.instant(), clock.zone)
                    rolledOver = PunchRecorder(prefs, refreshClock).ensureStateFresh()
                    settings = prefs.getSettings()
                    state = prefs.getState()
                    history = prefs.getHistory()
                    leaves = prefs.getLeaves()
                    capture = prefs.getCalibrationCapture()
                }
                // 在数据锁外调用:它在翻天时会刷新组件,组件锁必须先于数据锁获取。
                if (checkDueAlarms) MissedAlarmDispatcher.startDueAlarmIfAny(appContext, prefs, refreshClock)
                if (rolledOver) PunchWidget.refresh(appContext)
                // 校准窗口仍有效(未选包或校准进行中都算)时,回到前台自动重查候选;窗口过期不查。
                val recentCandidates = if (capture.isActive(refreshClock.millis())) {
                    calibrationDetector.recentCandidates(windowMillis = CALIBRATION_WINDOW_MILLIS)
                        .map { AppCandidate(it, AppLabels.label(appContext.packageManager, it)) }
                } else {
                    emptyList()
                }
                MainDataSnapshot(
                    now = LocalDateTime.now(refreshClock),
                    settings = settings,
                    state = state,
                    history = history,
                    leaves = leaves,
                    permissionState = readPermissions(),
                    walletAppLabel = AppLabels.label(appContext.packageManager, settings.walletPackage),
                    capturedCandidate = capture.detectedPackage.takeIf { it.isNotBlank() }?.let {
                        AppCandidate(it, AppLabels.label(appContext.packageManager, it))
                    },
                    calculator = scheduleCalculator,
                    recentCandidates = recentCandidates
                )
            }
            // 月份可能在 IO 期间被用户切换;按合并那一刻的月份计算,旧请求不能覆盖新数据。
            while (sequence == refreshSequence) {
                val month = uiState.displayedMonth
                val overview = withContext(Dispatchers.IO) {
                    MonthOverview.calculate(month, snapshot.today, snapshot.settings, snapshot.history, snapshot.leaves)
                }
                if (sequence != refreshSequence) return@launch
                if (month == uiState.displayedMonth) {
                    uiState = snapshot.merge(uiState, overview)
                    scheduleTimedRefresh(snapshot.now)
                    break
                }
            }
        }
    }

    /** snapshotNow 是刚合并快照的采样时刻;uiState.nextReminder 此时正是该快照的结果。 */
    private fun scheduleTimedRefresh(snapshotNow: LocalDateTime) {
        timedRefreshJob?.cancel()
        val delayMillis = timedRefreshDelay(snapshotNow, LocalDateTime.now(clock), uiState.nextReminder).toMillis()
        timedRefreshJob = viewModelScope.launch {
            delay(delayMillis)
            requestRefresh(checkDueAlarms = false)
        }
    }

    private fun readPermissions() = PermissionState(
        hasUsageAccess = permissions.hasUsageAccess(),
        canScheduleExactAlarms = permissions.canScheduleExactAlarms(),
        hasPostNotifications = permissions.hasPostNotifications(),
        canUseFullScreenIntent = permissions.canUseFullScreenIntent(),
        isIgnoringBatteryOptimizations = permissions.isIgnoringBatteryOptimizations(),
        isAccessibilityEnabled = permissions.isAccessibilityEnabled(),
        canDrawOverlays = permissions.canDrawOverlays(),
        launchManagementConfirmed = prefs.isLaunchManagementConfirmed()
    )

    override fun onCleared() {
        observedPrefs.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        debounceJob?.cancel()
        timedRefreshJob?.cancel()
        super.onCleared()
    }

    override fun updateMorningDeadline(minutes: Int) = updateSettingsAndSchedule {
        it.copy(morningDeadlineMin = minutes.coerceIn(0, 1439))
    }

    override fun updateEveningDeadline(minutes: Int) = updateSettingsAndSchedule {
        it.copy(eveningDeadlineMin = minutes.coerceIn(0, 1439))
    }

    override fun toggleWorkday(day: Int) {
        val days = prefs.getSettings().workdays
        if (day in days && days.size == 1) {
            postMessage("至少保留一个工作日")
            return
        }
        updateWorkdays(if (day in days) days - day else days + day)
    }

    fun updateWorkdays(days: Set<Int>) {
        updateSettingsAndSchedule {
            it.copy(workdays = days.filter { day -> day in 1..7 }.toSet().ifEmpty { it.workdays })
        }
        // 工作日变了,"今天属于哪类日子"可能随之改变。
        PunchWidget.refresh(appContext)
    }

    override fun updateAlarmStrong(enabled: Boolean) = updateSettingsAndSchedule {
        it.copy(alarmStrong = enabled)
    }

    override fun updateMorningPreNotifyMin(minutes: Int) = updateSettingsAndSchedule {
        it.copy(morningPreNotifyMin = minutes.coerceAtLeast(0))
    }

    override fun updateEveningPreNotifyMin(minutes: Int) = updateSettingsAndSchedule {
        it.copy(eveningPreNotifyMin = minutes.coerceAtLeast(0))
    }

    override fun startCalibration() {
        prefs.startCalibrationCapture(untilMillis = clock.millis() + CALIBRATION_WINDOW_MILLIS)
        val sequence = ++calibrationSequence
        uiState = uiState.copy(calibrationCandidates = emptyList(), lastTestResult = null)
        refresh()
        viewModelScope.launch {
            val candidates = withContext(Dispatchers.IO) {
                calibrationDetector.recentCandidates(windowMillis = CALIBRATION_WINDOW_MILLIS)
                    .map { AppCandidate(it, AppLabels.label(appContext.packageManager, it)) }
            }
            if (sequence == calibrationSequence) uiState = uiState.copy(calibrationCandidates = candidates)
        }
    }

    override fun selectWalletPackage(packageName: String) {
        ++calibrationSequence
        prefs.clearCalibrationCapture()
        uiState = uiState.copy(calibrationCandidates = emptyList())
        updateSettingsAndSchedule { it.copy(walletPackage = packageName) }
    }

    override fun testWalletPackage() {
        viewModelScope.launch {
            // UsageStats 查询可能走 IPC,放到 IO。
            val result = withContext(Dispatchers.IO) {
                val packageName = prefs.getSettings().walletPackage
                if (packageName.isBlank()) {
                    CalibrationTestResult.CannotTest("请先选择钱包应用")
                } else if (calibrationDetector.testPackage(packageName, windowMillis = CALIBRATION_WINDOW_MILLIS)) {
                    CalibrationTestResult.Detected(packageName)
                } else {
                    CalibrationTestResult.NotDetected(packageName)
                }
            }
            uiState = uiState.copy(lastTestResult = result)
        }
    }

    override fun rescheduleAlarms() {
        val result = scheduler.scheduleAll()
        refresh()
        handleScheduleResult(result, successMessage = "闹钟已重新排程")
    }

    override fun testAlarm() {
        AlarmTestAction.start(appContext)
        postMessage(AlarmTestAction.message)
    }

    override fun prevMonth() {
        updateMonth(uiState.copy(displayedMonth = uiState.displayedMonth.minusMonths(1)))
    }

    override fun nextMonth() {
        updateMonth(uiState.copy(displayedMonth = uiState.displayedMonth.plusMonths(1)))
    }

    override fun selectDate(date: LocalDate) {
        uiState = uiState.copy(selectedDate = date)
    }

    override fun goToToday() {
        val today = businessToday(LocalDateTime.now(clock))
        updateMonth(uiState.copy(today = today, displayedMonth = YearMonth.from(today), selectedDate = today))
        refresh()
    }

    private fun updateMonth(current: MainUiState) {
        val overview = MonthOverview.calculate(current.displayedMonth, current.today,
            current.settings, current.history, current.leaves)
        uiState = current.copy(monthStatuses = overview.statuses, monthSummary = overview.summary)
    }

    override fun addLeave(start: LocalDate, end: LocalDate, type: LeaveType) {
        if (end.isBefore(start)) {
            postMessage("结束日期不能早于开始日期", isError = true)
            return
        }
        val next = prefs.getLeaves() + LeavePeriod(
            id = UUID.randomUUID().toString(),
            start = start,
            end = end,
            type = type
        )
        saveLeavesAndSchedule(next.sortedWith(compareBy<LeavePeriod> { it.start }.thenBy { it.end }),
            successMessage = "已添加休假")
    }

    override fun removeLeave(id: String) {
        val leaves = prefs.getLeaves()
        val deleted = leaves.firstOrNull { it.id == id } ?: return
        saveLeavesAndSchedule(leaves.filterNot { it.id == id }, successMessage = "已删除休假",
            deleted = DeletedItem.Leave(deleted))
    }

    override fun addManualPunch(date: LocalDate, minuteOfDay: Int, bucket: PunchBucket) {
        when (punchEditor.add(date, minuteOfDay, bucket)) {
            is ManualPunchResult.Added -> {
                refreshPunchChange(date)
                postMessage("已补记 ${bucket.label()} ${TimeFormatters.minuteOfDay(minuteOfDay)}")
            }
            ManualPunchResult.Duplicate -> postMessage("已有相近记录")
            ManualPunchResult.FutureDate -> postMessage("不能补记未来日期", isError = true)
            ManualPunchResult.InvalidMinute -> postMessage("刷卡时间无效", isError = true)
        }
    }

    override fun removePunch(date: LocalDate, punch: Punch) {
        if (punchEditor.remove(date, punch)) {
            refreshPunchChange(date)
            postMessage("已删除刷卡", deleted = DeletedItem.PunchEntry(date, punch))
        }
    }

    private fun refreshPunchChange(date: LocalDate) {
        if (date == businessToday(LocalDateTime.now(clock))) PunchWidget.refresh(appContext)
        refresh()
    }

    override fun onMessageShown(id: Long) {
        feedback.shown(id)
        uiState = uiState.copy(userMessage = feedback.message)
    }

    override fun onMessageAction(id: Long) {
        val deleted = feedback.takeAction(id) ?: return
        uiState = uiState.copy(userMessage = feedback.message)
        if (restoreDeletedItem(deleted, prefs, punchEditor)) {
            when (deleted) {
                is DeletedItem.Leave -> {
                    PunchWidget.refresh(appContext)
                    val result = scheduler.scheduleAll()
                    refresh()
                    handleScheduleResult(result)
                }
                is DeletedItem.PunchEntry -> refreshPunchChange(deleted.date)
            }
        }
    }

    override fun confirmLaunchManagement() {
        prefs.setLaunchManagementConfirmed(true)
        refresh()
    }

    private var pendingImport: BackupDocument? = null

    override fun exportBackup(write: (String) -> Boolean) {
        viewModelScope.launch {
            val written = withContext(Dispatchers.IO) {
                val json = PunchBackup.export(prefs, clock.millis())
                runCatching { write(json) }.getOrDefault(false)
            }
            DiagnosticLog(appContext).append("backup", if (written) "导出备份成功" else "导出备份写入失败")
            if (written) postMessage("已导出") else postMessage("导出失败", isError = true)
        }
    }

    override fun previewImport(text: String?) {
        if (text == null) {
            postMessage("无法读取备份文件", isError = true)
            return
        }
        viewModelScope.launch {
            when (val result = withContext(Dispatchers.IO) { PunchBackup.parse(text) }) {
                is BackupParseResult.Invalid -> postMessage("无法导入：${result.reason}", isError = true)
                is BackupParseResult.Ok -> {
                    pendingImport = result.document
                    uiState = uiState.copy(
                        importPreview = ImportPreview(
                            days = result.document.dayCount,
                            punches = result.document.punchCount,
                            leaves = result.document.leaveCount
                        )
                    )
                }
            }
        }
    }

    override fun confirmImport() {
        val document = pendingImport ?: return
        pendingImport = null
        uiState = uiState.copy(importPreview = null)
        viewModelScope.launch {
            // import 在数据锁内一次完成;之后的排程与组件刷新都在锁外。
            val summary = withContext(Dispatchers.IO) {
                PunchBackup.import(prefs, document, businessToday(LocalDateTime.now(clock)))
            }
            DiagnosticLog(appContext).append(
                "backup",
                "导入备份：新增 ${summary.addedDays} 天记录、${summary.addedPunches} 次刷卡、" +
                    "${summary.addedLeaves} 条休假"
            )
            PunchWidget.refresh(appContext)
            val result = scheduler.scheduleAll()
            refresh()
            handleScheduleResult(
                result,
                successMessage = "已导入：新增 ${summary.addedDays} 天记录、" +
                    "${summary.addedPunches} 次刷卡、${summary.addedLeaves} 条休假"
            )
        }
    }

    override fun cancelImport() {
        pendingImport = null
        uiState = uiState.copy(importPreview = null)
    }

    private fun postMessage(text: String, isError: Boolean = false, deleted: DeletedItem? = null) {
        uiState = uiState.copy(userMessage = feedback.post(text, isError, deleted))
    }

    private fun saveLeavesAndSchedule(leaves: List<LeavePeriod>, successMessage: String, deleted: DeletedItem? = null) {
        prefs.saveLeaves(leaves)
        PunchWidget.refresh(appContext)
        val result = scheduler.scheduleAll()
        refresh()
        handleScheduleResult(result, successMessage, deleted)
    }

    private fun updateSettingsAndSchedule(transform: (PunchSettings) -> PunchSettings) {
        prefs.updateSettings(transform)
        val result = scheduler.scheduleAll()
        refresh()
        handleScheduleResult(result)
    }

    private fun handleScheduleResult(result: ScheduleResult, successMessage: String? = null, deleted: DeletedItem? = null) {
        val issue = ScheduleFeedback.issue(result)
        uiState = uiState.copy(scheduleIssue = issue)
        ScheduleFeedback.notification(result, successMessage)?.let { notice ->
            postMessage(notice.text, isError = notice.isError, deleted = deleted)
        }
    }

    private companion object {
        const val CALIBRATION_WINDOW_MILLIS = 2 * 60 * 1000L
    }
}
