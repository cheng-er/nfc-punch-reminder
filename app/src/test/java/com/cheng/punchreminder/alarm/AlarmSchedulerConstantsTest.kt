package com.cheng.punchreminder.alarm

import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmSchedulerConstantsTest {
    @Test
    fun dailyResetRunsBeforeLayerTwoMorningWindow() {
        assertEquals(180, AlarmScheduler.RESET_MINUTE_OF_DAY)
    }
}
