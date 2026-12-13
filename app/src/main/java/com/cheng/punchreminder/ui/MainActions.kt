package com.cheng.punchreminder.ui

import com.cheng.punchreminder.data.LeaveType
import com.cheng.punchreminder.data.Punch
import com.cheng.punchreminder.data.PunchBucket
import java.time.LocalDate

/**
 * 界面可调用的业务操作(前后端约定)。由 [MainViewModel] 实现;界面层只依赖本接口。
 * 改签名须经设计方同意,前后端不得单方面修改。
 */
interface MainActions {
    fun refresh()

    // 设置
    fun updateMorningDeadline(minutes: Int)
    fun updateEveningDeadline(minutes: Int)
    fun updateMorningPreNotifyMin(minutes: Int)
    fun updateEveningPreNotifyMin(minutes: Int)
    fun toggleWorkday(day: Int)
    fun updateAlarmStrong(enabled: Boolean)
    fun testAlarm()
    fun rescheduleAlarms()

    // 校准
    fun startCalibration()
    fun selectWalletPackage(packageName: String)
    fun testWalletPackage()

    // 记录页
    fun prevMonth()
    fun nextMonth()
    /** 月历跳回本月并选中今天(业务日)。 */
    fun goToToday()
    fun selectDate(date: LocalDate)

    // 休假
    fun addLeave(start: LocalDate, end: LocalDate, type: LeaveType)
    /** 删除后发出带"撤销"动作的 [UserMessage]。 */
    fun removeLeave(id: String)

    // 手动补记 / 删除刷卡
    /** 给业务日 [date] 补记一次刷卡;[minuteOfDay] < 03:00 视为次日凌晨(仍属 [date] 这个业务日)。 */
    fun addManualPunch(date: LocalDate, minuteOfDay: Int, bucket: PunchBucket)
    /** 删除业务日 [date] 的某一次刷卡;删除后发出带"撤销"动作的 [UserMessage]。 */
    fun removePunch(date: LocalDate, punch: Punch)

    // 一次性提示
    /** 界面已展示完 [MainUiState.userMessage](含超时消失),据此清空。 */
    fun onMessageShown(id: Long)
    /** 用户点了提示上的动作按钮(目前只有"撤销")。 */
    fun onMessageAction(id: Long)

    // 后台引导
    /** 用户点了"我已设置":记住已放行后台运行。 */
    fun confirmLaunchManagement()

    // 数据备份
    /** 生成备份 JSON 并交给 [write] 落盘(后台线程);[write] 返回 false 或抛异常都提示失败。 */
    fun exportBackup(write: (String) -> Boolean)
    /** 解析备份文本(null = 文件读取失败):合法则进入确认预览([MainUiState.importPreview]),否则提示错误且不改数据。 */
    fun previewImport(text: String?)
    /** 确认预览中的导入:合并记录与休假、覆盖作息设置、重新排程闹钟并刷新组件。 */
    fun confirmImport()
    /** 放弃预览中的导入。 */
    fun cancelImport()
}

/** 跳转系统设置页的操作。由 MainActivity 实现。 */
interface SystemActions {
    fun openUsageAccess()
    fun openExactAlarm()
    fun openNotifications()
    fun openFullScreen()
    fun openBattery()
    fun openAccessibility()
    fun openOverlay()
    /** 打开荣耀/华为"启动管理";都打不开时退到本应用详情页。 */
    fun openLaunchManagement()
    /** 弹出系统"新建文档"保存备份,[suggestedName] 为默认文件名;写入经 [MainActions.exportBackup]。 */
    fun createBackupDocument(suggestedName: String)
    /** 弹出系统"打开文档"选择备份文件;读出的文本经 [MainActions.previewImport]。 */
    fun openBackupDocument()
}
