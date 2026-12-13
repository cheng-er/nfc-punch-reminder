package com.cheng.punchreminder.alarm

import com.cheng.punchreminder.data.Slot
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmServiceCommandTest {
    @Test
    fun fromReturnsIgnoreWhenIntentIsMissing() {
        val command = AlarmServiceCommand.from(action = null, slotName = null, hasIntent = false)

        assertEquals(AlarmServiceCommand.Ignore, command)
    }

    @Test
    fun fromReturnsStopForStopAction() {
        val command = AlarmServiceCommand.from(
            action = AlarmService.ACTION_STOP,
            slotName = null,
            hasIntent = true
        )

        assertEquals(AlarmServiceCommand.Stop, command)
    }

    @Test
    fun fromReturnsIgnoreWhenSlotIsInvalid() {
        val command = AlarmServiceCommand.from(action = null, slotName = "BAD_SLOT", hasIntent = true)

        assertEquals(AlarmServiceCommand.Ignore, command)
    }

    @Test
    fun fromReturnsStartWhenSlotIsValid() {
        val command = AlarmServiceCommand.from(action = null, slotName = "EVENING", hasIntent = true)

        assertEquals(AlarmServiceCommand.Start(Slot.EVENING), command)
    }

    @Test
    fun fromParsesForceFlagForStart() {
        val command = AlarmServiceCommand.from(
            action = null,
            slotName = "MORNING",
            hasIntent = true,
            force = true
        )

        assertEquals(AlarmServiceCommand.Start(Slot.MORNING, force = true), command)
        assertTrue((command as AlarmServiceCommand.Start).force)
    }

    @Test
    fun startIsNotForcedByDefault() {
        val command = AlarmServiceCommand.from(action = null, slotName = "MORNING", hasIntent = true)

        assertFalse((command as AlarmServiceCommand.Start).force)
        assertFalse(AlarmServiceCommand.Start(Slot.EVENING).force)
    }

    @Test
    fun forceFlagDoesNotChangeStopOrIgnore() {
        assertEquals(
            AlarmServiceCommand.Stop,
            AlarmServiceCommand.from(action = AlarmService.ACTION_STOP, slotName = "MORNING", hasIntent = true, force = true)
        )
        assertEquals(
            AlarmServiceCommand.Ignore,
            AlarmServiceCommand.from(action = null, slotName = "BAD_SLOT", hasIntent = true, force = true)
        )
    }

    @Test
    fun fromParsesBusinessDateFromEpochDay() {
        val friday = LocalDate.of(2026, 6, 19)
        val command = AlarmServiceCommand.from(
            action = null,
            slotName = "EVENING",
            hasIntent = true,
            businessEpochDay = friday.toEpochDay()
        )

        assertEquals(AlarmServiceCommand.Start(Slot.EVENING, businessDate = friday), command)
    }

    @Test
    fun startWithoutBusinessDateHasNoDate() {
        val command = AlarmServiceCommand.from(action = null, slotName = "EVENING", hasIntent = true)

        assertNull((command as AlarmServiceCommand.Start).businessDate)
    }
}
