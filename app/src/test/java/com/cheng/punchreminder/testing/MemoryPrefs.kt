package com.cheng.punchreminder.testing

import com.cheng.punchreminder.data.CalibrationCapture
import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.PunchState
import java.time.LocalDate

/** 线程安全的内存 Prefs(所有读写都在 dataLock 内),供并发回归测试使用。 */
class MemoryPrefs(
    state: PunchState,
    settings: PunchSettings = PunchSettings.default(),
    leaves: List<LeavePeriod> = emptyList(),
    armedUntil: Long = 0L
) : Prefs {
    private val lock = Any()
    override val dataLock: Any get() = lock

    private var settings = settings
    private var state = state
    private var leaves = leaves
    private var armedUntil = armedUntil
    private val history = mutableMapOf(state.stateDate to DayRecord.from(state))
    private var launchManagementConfirmed = false

    override fun getSettings(): PunchSettings = synchronized(lock) { settings }
    override fun updateSettings(transform: (PunchSettings) -> PunchSettings) = synchronized(lock) {
        settings = transform(settings)
    }
    override fun getState(): PunchState = synchronized(lock) { state }
    override fun saveState(state: PunchState) = synchronized(lock) {
        this.state = state
        history[state.stateDate] = DayRecord.from(state)
    }
    override fun resetDailyState(date: LocalDate) = synchronized(lock) {
        history[state.stateDate] = DayRecord.from(state)
        val record = history[date]
        saveState(if (record == null) PunchState.empty(date) else
            PunchState(date, record.morningPunchTimes, record.eveningPunchTimes, record.otherPunchTimes))
    }
    override fun getHistory(): Map<LocalDate, DayRecord> = synchronized(lock) { history.toMap() }
    override fun getDayRecord(date: LocalDate): DayRecord? = synchronized(lock) { history[date] }
    override fun saveDayRecord(record: DayRecord) = synchronized(lock) { history[record.date] = record }
    override fun getLeaves(): List<LeavePeriod> = synchronized(lock) { leaves }
    override fun saveLeaves(leaves: List<LeavePeriod>) = synchronized(lock) { this.leaves = leaves }
    override fun getCalibrationCapture(): CalibrationCapture = CalibrationCapture.inactive()
    override fun startCalibrationCapture(untilMillis: Long) = Unit
    override fun saveCalibrationPackage(packageName: String, atMillis: Long) = Unit
    override fun clearCalibrationCapture() = Unit
    override fun getWidgetCaptureArmedUntil(): Long = synchronized(lock) { armedUntil }
    override fun setWidgetCaptureArmedUntil(untilMillis: Long) = synchronized(lock) { armedUntil = untilMillis }
    override fun isLaunchManagementConfirmed(): Boolean = synchronized(lock) { launchManagementConfirmed }
    override fun setLaunchManagementConfirmed(confirmed: Boolean) = synchronized(lock) {
        launchManagementConfirmed = confirmed
    }
}
