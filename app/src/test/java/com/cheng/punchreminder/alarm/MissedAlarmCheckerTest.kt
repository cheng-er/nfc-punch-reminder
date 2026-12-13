package com.cheng.punchreminder.alarm

import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.Slot
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MissedAlarmCheckerTest {
    private val settings = PunchSettings.default()
    private val date = LocalDate.of(2026, 6, 22)

    @Test
    fun catchesUpMorningAlarmBetweenLeadTimeAndDeadline() {
        val slots = MissedAlarmChecker.dueSlots(
            now = LocalDateTime.of(2026, 6, 22, 8, 26),
            settings = settings,
            state = PunchState.empty(date),
            isWorkday = { true },
            isOnLeave = { false }
        )

        assertEquals(listOf(Slot.MORNING), slots)
    }

    @Test
    fun doesNotCatchUpMorningAfterDeadline() {
        val slots = MissedAlarmChecker.dueSlots(
            now = LocalDateTime.of(2026, 6, 22, 8, 31),
            settings = settings,
            state = PunchState.empty(date),
            isWorkday = { true },
            isOnLeave = { false }
        )

        assertTrue(slots.isEmpty())
    }

    @Test
    fun catchesUpEveningAlarmAfterSixThirtyUntilBusinessDayEnds() {
        val slots = MissedAlarmChecker.dueSlots(
            now = LocalDateTime.of(2026, 6, 22, 18, 45),
            settings = settings,
            state = PunchState.empty(date),
            isWorkday = { true },
            isOnLeave = { false }
        )

        assertEquals(listOf(Slot.EVENING), slots)
    }

    @Test
    fun skipsAlreadyPunchedLeaveAndRestDays() {
        val punched = PunchState(
            stateDate = date,
            morningPunchTimes = listOf(1L),
            eveningPunchTimes = listOf(2L)
        )

        assertTrue(
            MissedAlarmChecker.dueSlots(
                now = LocalDateTime.of(2026, 6, 22, 18, 45),
                settings = settings,
                state = punched,
                isWorkday = { true },
                isOnLeave = { false }
            ).isEmpty()
        )
        assertTrue(
            MissedAlarmChecker.dueSlots(
                now = LocalDateTime.of(2026, 6, 22, 18, 45),
                settings = settings,
                state = PunchState.empty(date),
                isWorkday = { true },
                isOnLeave = { true }
            ).isEmpty()
        )
        assertTrue(
            MissedAlarmChecker.dueSlots(
                now = LocalDateTime.of(2026, 6, 22, 18, 45),
                settings = settings,
                state = PunchState.empty(date),
                isWorkday = { false },
                isOnLeave = { false }
            ).isEmpty()
        )
    }
}
