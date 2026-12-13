package com.cheng.punchreminder.data

import java.time.LocalDate

interface Prefs {
    /** 同一偏好文件的复合读写共用锁,避免后台刷新与记录操作交错。 */
    val dataLock: Any get() = this
    fun getSettings(): PunchSettings
    fun updateSettings(transform: (PunchSettings) -> PunchSettings)
    fun getState(): PunchState
    fun saveState(state: PunchState)
    fun resetDailyState(date: LocalDate)
    fun getHistory(): Map<LocalDate, DayRecord>
    fun getDayRecord(date: LocalDate): DayRecord?
    /** 仅写历史;当天状态与历史的路由由 updateDayRecord 统一负责。 */
    fun saveDayRecord(record: DayRecord)

    /** 路由只以已存stateDate为准,处理业务日today不参与当日状态与历史的选择。 */
    fun updateDayRecord(date: LocalDate, today: LocalDate, transform: (DayRecord) -> DayRecord): DayRecord =
        synchronized(dataLock) {
            val currentState = getState().takeIf { it.stateDate == date }
            val original = if (currentState != null) DayRecord.from(currentState)
                else getDayRecord(date) ?: DayRecord(date, emptyList(), emptyList())
            require(original.date == date)
            val next = transform(original)
            require(next.date == date)
            if (next != original) {
                if (currentState != null) {
                    saveState(PunchState(date, next.morningPunchTimes, next.eveningPunchTimes, next.otherPunchTimes))
                } else {
                    saveDayRecord(next)
                }
            }
            next
        }
    fun getLeaves(): List<LeavePeriod>
    fun saveLeaves(leaves: List<LeavePeriod>)
    fun getCalibrationCapture(): CalibrationCapture
    fun startCalibrationCapture(untilMillis: Long)
    fun saveCalibrationPackage(packageName: String, atMillis: Long)
    fun clearCalibrationCapture()
    fun getWidgetCaptureArmedUntil(): Long
    fun setWidgetCaptureArmedUntil(untilMillis: Long)
    /** 用户是否已确认在系统"启动管理"里放行后台运行。 */
    fun isLaunchManagementConfirmed(): Boolean
    fun setLaunchManagementConfirmed(confirmed: Boolean)
}
