package com.cheng.punchreminder.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DayRecordTest {
    private val date = LocalDate.of(2026, 6, 22)

    @Test
    fun completionRequiresAtLeastOnePunchInBothSlots() {
        assertFalse(DayRecord(date, emptyList(), emptyList()).isComplete)
        assertFalse(DayRecord(date, listOf(1_000L), emptyList()).isComplete)
        assertFalse(DayRecord(date, emptyList(), emptyList(), otherPunchTimes = listOf(1_500L)).isComplete)
        assertTrue(DayRecord(date, listOf(1_000L), listOf(2_000L)).isComplete)
    }

    @Test
    fun fromStatePreservesAllPunchTimes() {
        val state = PunchState(
            stateDate = date,
            morningPunchTimes = listOf(3_000L, 1_000L),
            eveningPunchTimes = listOf(6_000L, 9_000L),
            otherPunchTimes = listOf(4_000L)
        )

        val record = DayRecord.from(state)

        assertEquals(listOf(3_000L, 1_000L), record.morningPunchTimes)
        assertEquals(listOf(6_000L, 9_000L), record.eveningPunchTimes)
        assertEquals(listOf(4_000L), record.otherPunchTimes)
        assertEquals(1_000L, record.morningPunchTime)
        assertEquals(9_000L, record.eveningPunchTime)
    }

    @Test
    fun allPunchesMergesBucketsByTime() {
        val record = DayRecord(
            date = date,
            morningPunchTimes = listOf(3_000L),
            eveningPunchTimes = listOf(9_000L),
            otherPunchTimes = listOf(5_000L, 4_000L)
        )

        assertEquals(
            listOf(
                Punch(timeMillis = 3_000L, bucket = PunchBucket.MORNING),
                Punch(timeMillis = 4_000L, bucket = PunchBucket.OTHER),
                Punch(timeMillis = 5_000L, bucket = PunchBucket.OTHER),
                Punch(timeMillis = 9_000L, bucket = PunchBucket.EVENING)
            ),
            record.allPunches()
        )
    }
}
