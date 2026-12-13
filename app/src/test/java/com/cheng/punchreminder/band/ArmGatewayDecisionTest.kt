package com.cheng.punchreminder.band

import com.cheng.punchreminder.alarm.ScheduleResult
import org.junit.Assert.assertEquals
import org.junit.Test

class ArmGatewayDecisionTest {
    @Test
    fun scheduledResultKeepsArmedWindow() {
        val result = ArmGatewayDecision.fromScheduleResult(
            armedUntilMillis = 42_000L,
            scheduleResult = ScheduleResult.Scheduled
        )

        assertEquals(ArmResult.Ok(42_000L), result)
    }

    @Test
    fun scheduleFailureUsesWidgetArmFailureMessage() {
        val result = ArmGatewayDecision.fromScheduleResult(
            armedUntilMillis = 42_000L,
            scheduleResult = ScheduleResult.PermissionMissing("SCHEDULE_EXACT_ALARM")
        )

        assertEquals(
            ArmResult.Failed("识别排程失败，请检查精确闹钟权限"),
            result
        )
    }
}
