package com.cheng.punchreminder.alarm

import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.detection.PunchRecorder
import java.time.Clock
import java.time.LocalDate

/**
 * 开播前复核的结果。[rolledOver] 表示复核里的 ensureStateFresh 真的翻天了:
 * 调用方(持有 Context)须在数据锁外刷新桌面组件(W1;锁顺序"组件锁 -> 数据锁")。
 */
data class AlarmStartCheck(val ring: Boolean, val rolledOver: Boolean)

/** 复核不通过的 START 如何收尾(见 [AlarmStartGuard.onRejected])。 */
enum class RejectedStart {
    /** 服务已在前台响别的铃:不再 startForeground,也不 stopSelf,保持现有铃声。 */
    KEEP_CURRENT_ALARM,

    /** 服务未在响:先 startForeground 兑现 startForegroundService 的承诺,再立即移除前台并停止。 */
    PROMOTE_THEN_STOP
}

/**
 * 开播前复核(V61-R2-1)。
 *
 * 补响 dispatcher 在数据锁外判定,判定与发 START 之间可能插入"刷卡写入 + STOP";
 * 因此 [AlarmService] 在真正开始响铃前,按**当前**存储再判一次。规则不另写,
 * 直接复用 [DeadlineDecision](工作日 / 休假 / 已刷)。
 *
 * [businessDate] 是发出判定那一刻的业务日:翻天(03:00)后才到达的旧 START 与当前业务日不一致,一律不响;
 * 未携带(测试闹铃、旧 intent)时跳过日期检查。
 *
 * 只在数据锁内短暂读取(ensureStateFresh 可能写入翻天后的状态),本身不刷新桌面组件;
 * 是否翻天经 [AlarmStartCheck.rolledOver] 带回,由调用方在锁外刷新。
 * 不依赖 Android,可用内存 Prefs + 固定时钟测试。
 */
object AlarmStartGuard {
    fun recheck(
        slot: Slot,
        force: Boolean,
        prefs: Prefs,
        clock: Clock,
        businessDate: LocalDate? = null
    ): AlarmStartCheck {
        if (force) {
            // 测试闹铃:不复核,也不读写数据。
            return AlarmStartCheck(ring = true, rolledOver = false)
        }
        return synchronized(prefs.dataLock) {
            // V61-R3-1:取得数据锁后只采样一次时钟。ensureStateFresh、业务日、isPunched(内部还会
            // ensureStateFresh)/ isWorkday / isOnLeave 共用这一时刻,复核途中跨过 03:00 也不会混用两天。
            val fixed = JudgeClock.sample(clock)
            val recorder = PunchRecorder(prefs, fixed)
            val rolledOver = recorder.ensureStateFresh()
            val today = JudgeClock.businessDate(fixed)
            val ring = (businessDate == null || businessDate == today) &&
                DeadlineDecision.actionFor(
                    slot = slot,
                    isWorkday = recorder.isWorkday(today),
                    isOnLeave = recorder.isOnLeave(today),
                    isPunched = recorder.isPunched(slot)
                ) == DeadlineAction.START_ALARM
            AlarmStartCheck(ring = ring, rolledOver = rolledOver)
        }
    }

    /** 只要结论、不关心翻天时的简写(测试与内存重放用)。 */
    fun shouldRing(
        slot: Slot,
        force: Boolean,
        prefs: Prefs,
        clock: Clock,
        businessDate: LocalDate? = null
    ): Boolean = recheck(slot, force, prefs, clock, businessDate).ring

    fun onRejected(isRinging: Boolean): RejectedStart =
        if (isRinging) RejectedStart.KEEP_CURRENT_ALARM else RejectedStart.PROMOTE_THEN_STOP
}
