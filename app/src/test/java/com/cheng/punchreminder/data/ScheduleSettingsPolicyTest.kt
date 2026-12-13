package com.cheng.punchreminder.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleSettingsPolicyTest {
    @Test
    fun deadlinesStayInsideNonOverlappingCaptureWindows() {
        val tooEarly = ScheduleSettingsPolicy.normalize(
            PunchSettings.default().copy(
                morningDeadlineMin = 0,
                eveningDeadlineMin = 0
            )
        )
        val tooLateMorning = ScheduleSettingsPolicy.normalize(
            PunchSettings.default().copy(morningDeadlineMin = 23 * 60 + 59)
        )

        assertEquals(361, tooEarly.morningDeadlineMin)
        assertEquals(1080, tooEarly.eveningDeadlineMin)
        assertEquals(1080 - 1, tooLateMorning.morningDeadlineMin)
    }

    @Test
    fun leadTimesCannotMoveBeforeTheirCaptureWindows() {
        val settings = ScheduleSettingsPolicy.normalize(
            PunchSettings.default().copy(
                morningDeadlineMin = 7 * 60,
                morningPreNotifyMin = 180,
                eveningDeadlineMin = 18 * 60 + 30,
                eveningPreNotifyMin = 180
            )
        )

        assertEquals(60, settings.morningPreNotifyMin)
        assertEquals(30, settings.eveningPreNotifyMin)
    }

    @Test
    fun sundayMorningWindowAlsoCapsTheSharedMorningLeadTime() {
        val settings = ScheduleSettingsPolicy.normalize(
            PunchSettings.default().copy(
                morningDeadlineMin = 17 * 60,
                morningPreNotifyMin = 999
            )
        )

        assertEquals(510, settings.morningPreNotifyMin)
    }

    @Test
    fun approvedDefaultsRemainUnchanged() {
        assertEquals(PunchSettings.default(), ScheduleSettingsPolicy.normalize(PunchSettings.default()))
    }
}
