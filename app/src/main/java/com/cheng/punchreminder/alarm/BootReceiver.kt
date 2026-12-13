package com.cheng.punchreminder.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cheng.punchreminder.data.DiagnosticLog
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.widget.PunchWidget

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            DiagnosticLog(context).append("boot", "开机：重排闹钟并检查补响")
            val prefs = SharedPrefs(context)
            AlarmScheduler(context, prefs).scheduleAll()
            PunchWidget.refresh(context)
            MissedAlarmDispatcher.startDueAlarmIfAny(context, prefs)
        }
    }
}
