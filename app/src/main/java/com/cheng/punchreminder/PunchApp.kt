package com.cheng.punchreminder

import android.app.Application
import com.cheng.punchreminder.alarm.AlarmNotifier
import com.cheng.punchreminder.alarm.AlarmScheduler
import com.cheng.punchreminder.alarm.MissedAlarmDispatcher
import com.cheng.punchreminder.data.SharedPrefs

class PunchApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val prefs = SharedPrefs(this)
        AlarmNotifier.createChannels(this)
        AlarmScheduler(this, prefs).scheduleAll()
        MissedAlarmDispatcher.startDueAlarmIfAny(this, prefs)
    }
}
