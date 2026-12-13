package com.cheng.punchreminder.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class PunchWidgetArmWindowTest {
    @Test
    fun captureWindowIsThreeMinutes() {
        assertEquals(3 * 60 * 1000L, PunchWidgetProvider.ARM_MILLIS)
    }
}
