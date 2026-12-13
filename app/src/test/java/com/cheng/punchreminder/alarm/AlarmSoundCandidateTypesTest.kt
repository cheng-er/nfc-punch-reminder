package com.cheng.punchreminder.alarm

import android.media.RingtoneManager
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmSoundCandidateTypesTest {
    @Test
    fun triesAlarmNotificationAndRingtoneInOrder() {
        assertEquals(
            listOf(
                RingtoneManager.TYPE_ALARM,
                RingtoneManager.TYPE_NOTIFICATION,
                RingtoneManager.TYPE_RINGTONE
            ),
            AlarmSoundCandidateTypes.ordered()
        )
    }
}
