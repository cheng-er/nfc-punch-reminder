package com.cheng.punchreminder.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cheng.punchreminder.data.DiagnosticLog
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.widget.PunchWidget
import java.time.Clock

class DeadlineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slot = Slot.fromName(intent.getStringExtra(AlarmScheduler.EXTRA_SLOT)) ?: return
        val prefs = SharedPrefs(context)
        val clock = Clock.systemDefaultZone()
        val scheduler = AlarmScheduler(context, prefs, clock)
        val notifier = AlarmNotifier(context)

        // 判定在数据锁内单次采样时钟完成(V61-R3-1);组件刷新在锁外。
        val result = DeadlineCheck.evaluate(slot, prefs, clock)
        DiagnosticLog(context).append(
            "deadline",
            "${slot.label()}到点判定：" +
                if (result.action == DeadlineAction.START_ALARM) "响铃" else "不响" +
                "，业务日 ${result.businessDate}"
        )
        if (result.rolledOver) PunchWidget.refresh(context)
        when (result.action) {
            DeadlineAction.START_ALARM -> notifier.startAlarm(slot, businessDate = result.businessDate)
            DeadlineAction.NONE -> Unit
        }
        scheduler.scheduleDeadline(slot)
    }
}
