package com.cheng.punchreminder.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.cheng.punchreminder.data.SharedPrefs

class ExactAlarmPermissionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val canScheduleExactAlarms = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        if (
            !ExactAlarmPermissionDecision.shouldReschedule(
                action = intent.action,
                canScheduleExactAlarms = canScheduleExactAlarms
            )
        ) {
            return
        }

        val prefs = SharedPrefs(context)
        AlarmScheduler(context, prefs).scheduleAll()
        MissedAlarmDispatcher.startDueAlarmIfAny(context, prefs)
    }
}

object ExactAlarmPermissionDecision {
    const val ACTION_PERMISSION_STATE_CHANGED =
        "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"

    fun shouldReschedule(action: String?, canScheduleExactAlarms: Boolean): Boolean {
        return action == ACTION_PERMISSION_STATE_CHANGED &&
            canScheduleExactAlarms
    }
}
