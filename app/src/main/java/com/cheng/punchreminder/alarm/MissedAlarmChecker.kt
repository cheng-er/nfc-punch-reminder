package com.cheng.punchreminder.alarm

import android.content.Context
import com.cheng.punchreminder.data.DiagnosticLog
import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.data.WorkSchedule
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.widget.PunchWidget
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

object MissedAlarmChecker {
    fun dueSlots(
        now: LocalDateTime,
        settings: PunchSettings,
        state: PunchState,
        isWorkday: (LocalDate) -> Boolean,
        isOnLeave: (LocalDate) -> Boolean
    ): List<Slot> {
        val minute = now.hour * 60 + now.minute
        val businessDate = WorkSchedule.businessDate(now.toLocalDate(), minute)
        if (!isWorkday(businessDate) || isOnLeave(businessDate)) {
            return emptyList()
        }

        return Slot.entries.filter { slot ->
            !state.isPunched(slot) && isInCatchUpWindow(settings, businessDate, minute, slot)
        }
    }

    private fun isInCatchUpWindow(
        settings: PunchSettings,
        date: LocalDate,
        minute: Int,
        slot: Slot
    ): Boolean {
        val alarmMinute = WorkSchedule.alarmMinute(settings, slot, date)
        return when (slot) {
            Slot.MORNING -> minute in alarmMinute..WorkSchedule.deadlineMinute(settings, slot, date)
            Slot.EVENING -> minute >= alarmMinute
        }
    }

    private fun PunchState.isPunched(slot: Slot): Boolean {
        return when (slot) {
            Slot.MORNING -> morningPunched
            Slot.EVENING -> eveningPunched
        }
    }
}

/** 补响一次判定的结果:[slot] 为 null 表示无需补响;[rolledOver] 为 true 时调用方须在锁外刷新组件。 */
data class MissedAlarmEvaluation(
    val slot: Slot?,
    val businessDate: LocalDate,
    val rolledOver: Boolean
)

object MissedAlarmDispatcher {
    fun startDueAlarmIfAny(
        context: Context,
        prefs: Prefs,
        clock: Clock = Clock.systemDefaultZone()
    ): Boolean {
        val result = evaluate(prefs, clock)
        // evaluate 已返回、数据锁已释放,再刷新组件(锁顺序"组件锁 -> 数据锁")。
        if (result.rolledOver) PunchWidget.refresh(context)
        val slot = result.slot ?: return false
        DiagnosticLog(context).append("missed", "补响 ${slot.label()}，业务日 ${result.businessDate}")
        AlarmNotifier(context).startAlarm(slot, businessDate = result.businessDate)
        return true
    }

    /**
     * 在数据锁内只采样一次时钟(V61-R3-1):ensureStateFresh、dueSlots 的 now 与随 START
     * 携带的业务日是同一时刻。不刷新组件。
     */
    fun evaluate(prefs: Prefs, clock: Clock): MissedAlarmEvaluation = synchronized(prefs.dataLock) {
        val fixed = JudgeClock.sample(clock)
        val recorder = PunchRecorder(prefs, fixed)
        val rolledOver = recorder.ensureStateFresh()
        val slots = MissedAlarmChecker.dueSlots(
            now = LocalDateTime.now(fixed),
            settings = prefs.getSettings(),
            state = prefs.getState(),
            isWorkday = recorder::isWorkday,
            isOnLeave = recorder::isOnLeave
        )
        MissedAlarmEvaluation(
            slot = slots.firstOrNull(),
            businessDate = JudgeClock.businessDate(fixed),
            rolledOver = rolledOver
        )
    }
}
