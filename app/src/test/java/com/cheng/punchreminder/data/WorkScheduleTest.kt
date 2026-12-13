package com.cheng.punchreminder.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkScheduleTest {
    private val sunday = LocalDate.of(2026, 6, 21)
    private val monday = LocalDate.of(2026, 6, 22)

    @Test
    fun businessDateBeforeRolloverUsesPreviousDate() {
        assertEquals(
            LocalDate.of(2026, 6, 21),
            WorkSchedule.businessDate(LocalDate.of(2026, 6, 22), 179)
        )
    }

    @Test
    fun businessDateAtRolloverUsesCalendarDate() {
        assertEquals(
            LocalDate.of(2026, 6, 22),
            WorkSchedule.businessDate(LocalDate.of(2026, 6, 22), 180)
        )
    }

    @Test
    fun defaultSettingsCoverWholeWeek() {
        assertEquals(setOf(1, 2, 3, 4, 5, 6, 7), PunchSettings.default().workdays)
    }

    @Test
    fun weekdayMorningDeadlineIsEightThirty() {
        assertEquals(8 * 60 + 30, WorkSchedule.deadlineMinute(PunchSettings.default(), Slot.MORNING, monday))
    }

    @Test
    fun sundayMorningDeadlineIsTwoThirtyPm() {
        assertEquals(14 * 60 + 30, WorkSchedule.deadlineMinute(PunchSettings.default(), Slot.MORNING, sunday))
    }

    @Test
    fun eveningDeadlineIsUniformAcrossWeekAndUsesGlobalSetting() {
        val settings = PunchSettings.default()

        assertEquals(18 * 60 + 30, WorkSchedule.deadlineMinute(settings, Slot.EVENING, monday))
        assertEquals(18 * 60 + 30, WorkSchedule.deadlineMinute(settings, Slot.EVENING, sunday))
    }

    @Test
    fun eveningDeadlineFollowsGlobalSettingWhenChanged() {
        val settings = PunchSettings.default().copy(eveningDeadlineMin = 20 * 60)

        assertEquals(20 * 60, WorkSchedule.deadlineMinute(settings, Slot.EVENING, sunday))
        assertEquals(20 * 60, WorkSchedule.deadlineMinute(settings, Slot.EVENING, monday))
    }

    @Test
    fun classifySlotUsesWeekdayPunchWindows() {
        val settings = PunchSettings.default()

        assertNull(WorkSchedule.classifySlot(settings, monday, (359) * 60))
        assertEquals(Slot.MORNING, WorkSchedule.classifySlot(settings, monday, (360) * 60))
        assertNull(WorkSchedule.classifySlot(settings, monday, (8 * 60 + 30) * 60))
        assertNull(WorkSchedule.classifySlot(settings, monday, (8 * 60 + 31) * 60))
        assertNull(WorkSchedule.classifySlot(settings, monday, (17 * 60 + 59) * 60))
        assertNull(WorkSchedule.classifySlot(settings, monday, (18 * 60) * 60))
        assertEquals(Slot.EVENING, WorkSchedule.classifySlot(settings, monday, (23 * 60 + 59) * 60))
    }

    @Test
    fun classifySlotUsesSundayMorningWindow() {
        val settings = PunchSettings.default()

        assertEquals(Slot.MORNING, WorkSchedule.classifySlot(settings, sunday, (11 * 60 + 59) * 60))
        assertEquals(Slot.MORNING, WorkSchedule.classifySlot(settings, sunday, (12 * 60) * 60))
        assertNull(WorkSchedule.classifySlot(settings, sunday, (14 * 60 + 30) * 60))
        assertNull(WorkSchedule.classifySlot(settings, sunday, (14 * 60 + 31) * 60))
        assertNull(WorkSchedule.classifySlot(settings, sunday, (18 * 60) * 60))
    }

    @Test
    fun classifySlotUsesStrictPunchWindows() {
        val settings = PunchSettings.default()

        assertNull(WorkSchedule.classifySlot(settings, monday, (0) * 60))
        assertEquals(Slot.MORNING, WorkSchedule.classifySlot(settings, monday, (360) * 60))
        assertNull(WorkSchedule.classifySlot(settings, monday, (8 * 60 + 30) * 60))
        assertNull(WorkSchedule.classifySlot(settings, monday, (8 * 60 + 31) * 60))
        assertEquals(Slot.MORNING, WorkSchedule.classifySlot(settings, sunday, (11 * 60 + 59) * 60))
        assertEquals(Slot.MORNING, WorkSchedule.classifySlot(settings, sunday, (12 * 60) * 60))
        assertNull(WorkSchedule.classifySlot(settings, sunday, (14 * 60 + 30) * 60))
        assertNull(WorkSchedule.classifySlot(settings, sunday, (14 * 60 + 31) * 60))
        assertNull(WorkSchedule.classifySlot(settings, monday, (17 * 60 + 59) * 60))
        assertNull(WorkSchedule.classifySlot(settings, monday, (18 * 60) * 60))
        assertEquals(Slot.EVENING, WorkSchedule.classifySlot(settings, monday, (23 * 60 + 59) * 60))
    }

    @Test
    fun classifyForRecordKeepsMorningAndEveningButMapsGapsToOther() {
        val settings = PunchSettings.default()

        assertEquals(PunchBucket.OTHER, WorkSchedule.classifyForRecord(settings, monday, (0) * 60))
        assertEquals(PunchBucket.MORNING, WorkSchedule.classifyForRecord(settings, monday, (360) * 60))
        assertEquals(PunchBucket.OTHER, WorkSchedule.classifyForRecord(settings, monday, (8 * 60 + 30) * 60))
        assertEquals(PunchBucket.OTHER, WorkSchedule.classifyForRecord(settings, monday, (12 * 60) * 60))
        assertEquals(PunchBucket.OTHER, WorkSchedule.classifyForRecord(settings, monday, (17 * 60 + 59) * 60))
        assertEquals(PunchBucket.OTHER, WorkSchedule.classifyForRecord(settings, monday, (18 * 60) * 60))
    }

    @Test
    fun classifyForRecordUsesSundayMorningWindowAndMapsLateAfternoonToOther() {
        val settings = PunchSettings.default()

        assertEquals(PunchBucket.MORNING, WorkSchedule.classifyForRecord(settings, sunday, (11 * 60 + 59) * 60))
        assertEquals(PunchBucket.MORNING, WorkSchedule.classifyForRecord(settings, sunday, (12 * 60) * 60))
        assertEquals(PunchBucket.OTHER, WorkSchedule.classifyForRecord(settings, sunday, (14 * 60 + 30) * 60))
        assertEquals(PunchBucket.OTHER, WorkSchedule.classifyForRecord(settings, sunday, (14 * 60 + 31) * 60))
        assertEquals(PunchBucket.OTHER, WorkSchedule.classifyForRecord(settings, sunday, (18 * 60) * 60))
    }

    @Test
    fun morningHasPreNotifyAndEveningHasNone() {
        val settings = PunchSettings.default()

        assertEquals(5, WorkSchedule.preNotifyMin(settings, Slot.MORNING))
        assertEquals(0, WorkSchedule.preNotifyMin(settings, Slot.EVENING))
    }

    @Test
    fun morningAlarmFiresFiveMinutesBeforeDeadline() {
        val settings = PunchSettings.default()

        assertEquals(8 * 60 + 25, WorkSchedule.alarmMinute(settings, Slot.MORNING, monday))
        assertEquals(14 * 60 + 25, WorkSchedule.alarmMinute(settings, Slot.MORNING, sunday))
    }

    @Test
    fun eveningAlarmFiresAtDeadline() {
        val settings = PunchSettings.default()

        assertEquals(18 * 60 + 30, WorkSchedule.alarmMinute(settings, Slot.EVENING, monday))
        assertEquals(18 * 60 + 30, WorkSchedule.alarmMinute(settings, Slot.EVENING, sunday))
    }

    @Test
    fun morningAlarmFallsBackToDeadlineWhenLeadIsZero() {
        val settings = PunchSettings.default().copy(morningPreNotifyMin = 0)

        assertEquals(8 * 60 + 30, WorkSchedule.alarmMinute(settings, Slot.MORNING, monday))
    }
}
