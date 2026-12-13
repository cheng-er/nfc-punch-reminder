package com.cheng.punchreminder.alarm

import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.detection.PunchRecorder
import java.time.Clock
import java.time.LocalDate

enum class DeadlineAction {
    NONE,
    START_ALARM
}

object DeadlineDecision {
    fun actionFor(
        slot: Slot,
        isWorkday: Boolean,
        isOnLeave: Boolean,
        isPunched: Boolean
    ): DeadlineAction {
        if (!isWorkday || isOnLeave || isPunched) {
            return DeadlineAction.NONE
        }
        return when (slot) {
            Slot.MORNING,
            Slot.EVENING -> DeadlineAction.START_ALARM
        }
    }
}

/** 截止广播一次判定的结果:[businessDate] 随 START 带给服务;[rolledOver] 为 true 时调用方须在锁外刷新组件。 */
data class DeadlineEvaluation(
    val action: DeadlineAction,
    val businessDate: LocalDate,
    val rolledOver: Boolean
)

object DeadlineCheck {
    /**
     * 在数据锁内只采样一次时钟(V61-R3-1):ensureStateFresh、业务日与工作日 / 休假 / 已刷判定
     * 共用同一时刻。不刷新组件(锁顺序"组件锁 -> 数据锁")。
     */
    fun evaluate(slot: Slot, prefs: Prefs, clock: Clock): DeadlineEvaluation = synchronized(prefs.dataLock) {
        val fixed = JudgeClock.sample(clock)
        val recorder = PunchRecorder(prefs, fixed)
        val rolledOver = recorder.ensureStateFresh()
        val today = JudgeClock.businessDate(fixed)
        DeadlineEvaluation(
            action = DeadlineDecision.actionFor(
                slot = slot,
                isWorkday = recorder.isWorkday(today),
                isOnLeave = recorder.isOnLeave(today),
                isPunched = recorder.isPunched(slot)
            ),
            businessDate = today,
            rolledOver = rolledOver
        )
    }
}
