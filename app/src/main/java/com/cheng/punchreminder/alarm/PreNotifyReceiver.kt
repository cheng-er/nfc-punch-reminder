package com.cheng.punchreminder.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cheng.punchreminder.data.DiagnosticLog
import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.data.WorkSchedule
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.widget.PunchWidget
import java.time.Clock
import java.time.LocalDate

class PreNotifyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slot = Slot.fromName(intent.getStringExtra(AlarmScheduler.EXTRA_SLOT)) ?: return
        val prefs = SharedPrefs(context)
        val clock = Clock.systemDefaultZone()
        val scheduler = AlarmScheduler(context, prefs, clock)

        // 判定在数据锁内单次采样时钟完成(V61-R3-1);组件刷新在锁外。
        val result = PreNotifyCheck.evaluate(slot, prefs, clock)
        DiagnosticLog(context).append(
            "prenotify",
            "${slot.label()}提前提醒：" +
                if (result.remind) "通知(提前 ${result.minutesBeforeDeadline} 分钟)" else "不通知" +
                "，业务日 ${result.businessDate}"
        )
        if (result.rolledOver) PunchWidget.refresh(context)
        if (result.remind) {
            AlarmNotifier(context).showPreReminder(slot, result.minutesBeforeDeadline)
        }
        scheduler.schedulePreNotify(slot)
    }
}

/** 提前提醒一次判定的结果;[rolledOver] 为 true 时调用方须在锁外刷新组件。 */
data class PreNotifyEvaluation(
    val remind: Boolean,
    val minutesBeforeDeadline: Int,
    val businessDate: LocalDate,
    val rolledOver: Boolean
)

object PreNotifyCheck {
    /**
     * 在数据锁内只采样一次时钟,ensureStateFresh、判定日期与已刷检查共用同一时刻;不刷新组件。
     * 判定日期用业务日(03:00 前算前一天),与 ensureStateFresh / 存储的 stateDate 同一口径;
     * 原实现用日历日 LocalDate.now,在 00:00-03:00 之间会与状态错开一天。
     */
    fun evaluate(slot: Slot, prefs: Prefs, clock: Clock): PreNotifyEvaluation = synchronized(prefs.dataLock) {
        val fixed = JudgeClock.sample(clock)
        val recorder = PunchRecorder(prefs, fixed)
        val rolledOver = recorder.ensureStateFresh()
        val today = JudgeClock.businessDate(fixed)
        PreNotifyEvaluation(
            remind = recorder.isWorkday(today) && !recorder.isOnLeave(today) && !recorder.isPunched(slot),
            minutesBeforeDeadline = WorkSchedule.preNotifyMin(prefs.getSettings(), slot),
            businessDate = today,
            rolledOver = rolledOver
        )
    }
}
