package com.cheng.punchreminder.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PunchStateTest {
    private val date = LocalDate.of(2026, 6, 22)

    @Test
    fun emptyStateHasNoPunches() {
        val state = PunchState.empty(date)

        assertFalse(state.morningPunched)
        assertFalse(state.eveningPunched)
        assertTrue(state.otherPunchTimes.isEmpty())
        assertEquals(0L, state.morningPunchTime)
        assertEquals(0L, state.eveningPunchTime)
    }

    @Test
    fun morningSummaryUsesEarliestPunch() {
        val state = PunchState(
            stateDate = date,
            morningPunchTimes = listOf(3_000L, 1_000L, 2_000L),
            eveningPunchTimes = emptyList()
        )

        assertTrue(state.morningPunched)
        assertEquals(1_000L, state.morningPunchTime)
    }

    @Test
    fun eveningSummaryUsesLatestPunch() {
        val state = PunchState(
            stateDate = date,
            morningPunchTimes = emptyList(),
            eveningPunchTimes = listOf(6_000L, 9_000L, 7_000L)
        )

        assertTrue(state.eveningPunched)
        assertEquals(9_000L, state.eveningPunchTime)
    }
}
