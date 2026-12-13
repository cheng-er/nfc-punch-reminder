package com.cheng.punchreminder.alarm

import com.cheng.punchreminder.data.Slot
import org.junit.Assert.assertEquals
import org.junit.Test

class DeadlineDecisionTest {
    @Test
    fun eveningUnpunchedStartsAlarmEvenWhenLegacyEveningJudgeIsDisabled() {
        val action = DeadlineDecision.actionFor(
            slot = Slot.EVENING,
            isWorkday = true,
            isOnLeave = false,
            isPunched = false
        )

        assertEquals(DeadlineAction.START_ALARM, action)
    }

    @Test
    fun punchedLeaveAndRestDaysDoNotStartAlarm() {
        assertEquals(
            DeadlineAction.NONE,
            DeadlineDecision.actionFor(
                slot = Slot.MORNING,
                isWorkday = true,
                isOnLeave = false,
                isPunched = true
            )
        )
        assertEquals(
            DeadlineAction.NONE,
            DeadlineDecision.actionFor(
                slot = Slot.MORNING,
                isWorkday = true,
                isOnLeave = true,
                isPunched = false
            )
        )
        assertEquals(
            DeadlineAction.NONE,
            DeadlineDecision.actionFor(
                slot = Slot.MORNING,
                isWorkday = false,
                isOnLeave = false,
                isPunched = false
            )
        )
    }
}
