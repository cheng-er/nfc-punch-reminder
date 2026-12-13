package com.cheng.punchreminder.band

import com.cheng.punchreminder.alarm.ScheduleResult

object ArmGatewayDecision {
    const val SCHEDULE_FAILED_MSG = "识别排程失败，请检查精确闹钟权限"

    fun fromScheduleResult(
        armedUntilMillis: Long,
        scheduleResult: ScheduleResult
    ): ArmResult {
        return if (scheduleResult == ScheduleResult.Scheduled) {
            ArmResult.Ok(armedUntilMillis)
        } else {
            ArmResult.Failed(SCHEDULE_FAILED_MSG)
        }
    }
}
