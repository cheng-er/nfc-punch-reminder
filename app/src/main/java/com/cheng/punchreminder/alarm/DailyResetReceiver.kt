package com.cheng.punchreminder.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cheng.punchreminder.data.DiagnosticLog
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.widget.PunchWidget

class DailyResetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        DiagnosticLog(context).append("reset", "每日重置（03:00）：翻天、清识别窗口并重排")
        val prefs = SharedPrefs(context)
        PunchRecorder(prefs).ensureStateFresh()
        prefs.setWidgetCaptureArmedUntil(0L)
        PunchWidget.refresh(context)
        AlarmScheduler(context, prefs).scheduleAll()
    }
}
