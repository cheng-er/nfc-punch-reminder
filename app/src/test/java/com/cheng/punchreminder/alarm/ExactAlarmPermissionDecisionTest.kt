package com.cheng.punchreminder.alarm

import android.app.AlarmManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExactAlarmPermissionDecisionTest {
    @Test
    fun reschedulesOnlyForGrantedExactAlarmPermissionChange() {
        assertTrue(
            ExactAlarmPermissionDecision.shouldReschedule(
                action = AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
                canScheduleExactAlarms = true
            )
        )
        assertFalse(
            ExactAlarmPermissionDecision.shouldReschedule(
                action = AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
                canScheduleExactAlarms = false
            )
        )
        assertFalse(
            ExactAlarmPermissionDecision.shouldReschedule(
                action = "unexpected",
                canScheduleExactAlarms = true
            )
        )
    }
}
