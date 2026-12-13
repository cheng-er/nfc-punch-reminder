package com.cheng.punchreminder.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsJsonTest {
    @Test
    fun historyRoundTripKeepsAllPunchTimes() {
        val date = LocalDate.of(2026, 6, 22)
        val records = mapOf(
            date to DayRecord(
                date = date,
                morningPunchTimes = listOf(3_000L, 1_000L),
                eveningPunchTimes = listOf(6_000L, 9_000L),
                otherPunchTimes = listOf(4_000L)
            )
        )

        val json = PrefsJson.historyToJson(records)
        val parsed = PrefsJson.historyFromJson(json)

        assertEquals(records, parsed)
        assertEquals(1_000L, parsed.getValue(date).morningPunchTime)
        assertEquals(9_000L, parsed.getValue(date).eveningPunchTime)
        assertEquals(listOf(4_000L), parsed.getValue(date).otherPunchTimes)
    }

    @Test
    fun historyFromLegacyJsonMigratesSinglePunchTimes() {
        val parsed = PrefsJson.historyFromJson(
            """{"2026-06-22":{"mp":true,"mt":1000,"ep":true,"et":9000}}"""
        )

        val record = parsed.getValue(LocalDate.of(2026, 6, 22))
        assertEquals(listOf(1_000L), record.morningPunchTimes)
        assertEquals(listOf(9_000L), record.eveningPunchTimes)
        assertTrue(record.otherPunchTimes.isEmpty())
    }

    @Test
    fun historyFromInvalidJsonReturnsEmptyMap() {
        assertTrue(PrefsJson.historyFromJson("{bad-json").isEmpty())
    }

    @Test
    fun leavesRoundTripKeepsDatesAndTypes() {
        val leaves = listOf(
            LeavePeriod(
                id = "period-1",
                start = LocalDate.of(2026, 10, 1),
                end = LocalDate.of(2026, 10, 7),
                type = LeaveType.LEAVE
            ),
            LeavePeriod(
                id = "period-2",
                start = LocalDate.of(2026, 11, 2),
                end = LocalDate.of(2026, 11, 2),
                type = LeaveType.OTHER
            )
        )

        val json = PrefsJson.leavesToJson(leaves)
        val parsed = PrefsJson.leavesFromJson(json)

        assertEquals(leaves, parsed)
    }

    @Test
    fun leavesFromInvalidJsonReturnsEmptyList() {
        assertTrue(PrefsJson.leavesFromJson("[bad-json").isEmpty())
    }
}
