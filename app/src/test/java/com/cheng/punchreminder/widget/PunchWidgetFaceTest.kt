package com.cheng.punchreminder.widget

import com.cheng.punchreminder.data.LeaveType
import com.cheng.punchreminder.ui.TodayKind
import com.cheng.punchreminder.widget.PunchWidgetFace.HintTone
import com.cheng.punchreminder.widget.PunchWidgetFace.Stamps
import com.cheng.punchreminder.widget.PunchWidgetFace.UnstampedTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PunchWidgetFaceTest {
    @Test
    fun workdayNothingPunchedShowsTwoUnstampedAndTapHint() {
        val face = PunchWidgetFace.of(TodayKind.Workday, morningPunched = false, eveningPunched = false, capturing = false)

        assertEquals(Stamps.Pair(morningStamped = false, eveningStamped = false), face.stamps)
        assertEquals("点击识别", face.hint)
        assertEquals(HintTone.NEUTRAL, face.hintTone)
        assertFalse(face.capturing)
    }

    @Test
    fun workdayMorningOnlyStampsMorning() {
        val face = PunchWidgetFace.of(TodayKind.Workday, morningPunched = true, eveningPunched = false, capturing = false)

        assertEquals(Stamps.Pair(morningStamped = true, eveningStamped = false), face.stamps)
        assertEquals("点击识别", face.hint)
    }

    @Test
    fun workdayEveningOnlyStampsEveningAndStillAsksToTap() {
        val face = PunchWidgetFace.of(TodayKind.Workday, morningPunched = false, eveningPunched = true, capturing = false)

        assertEquals(Stamps.Pair(morningStamped = false, eveningStamped = true), face.stamps)
        assertEquals("点击识别", face.hint)
        assertEquals(HintTone.NEUTRAL, face.hintTone)
    }

    @Test
    fun workdayBothPunchedShowsDoneInBrandColor() {
        val face = PunchWidgetFace.of(TodayKind.Workday, morningPunched = true, eveningPunched = true, capturing = false)

        assertEquals(Stamps.Pair(morningStamped = true, eveningStamped = true), face.stamps)
        assertEquals("今日完成", face.hint)
        assertEquals(HintTone.BRAND, face.hintTone)
    }

    @Test
    fun restDayShowsBigRestStamp() {
        val face = PunchWidgetFace.of(TodayKind.RestDay, morningPunched = false, eveningPunched = false, capturing = false)

        assertEquals(Stamps.Rest, face.stamps)
        assertEquals("今天休息", face.hint)
        assertEquals(HintTone.NEUTRAL, face.hintTone)
    }

    @Test
    fun restDayIgnoresPunchesForStamps() {
        val face = PunchWidgetFace.of(TodayKind.RestDay, morningPunched = true, eveningPunched = true, capturing = false)

        assertEquals(Stamps.Rest, face.stamps)
        assertEquals("今天休息", face.hint)
    }

    @Test
    fun leaveShowsBigLeaveStampForEveryLeaveType() {
        LeaveType.entries.forEach { type ->
            val face = PunchWidgetFace.of(TodayKind.OnLeave(type), morningPunched = false, eveningPunched = false, capturing = false)

            assertEquals(Stamps.Leave, face.stamps)
            assertEquals("休假中", face.hint)
            assertEquals(HintTone.LEAVE, face.hintTone)
        }
    }

    @Test
    fun capturingOverridesHintButKeepsStampsOnWorkday() {
        val face = PunchWidgetFace.of(TodayKind.Workday, morningPunched = true, eveningPunched = false, capturing = true)

        assertEquals(Stamps.Pair(morningStamped = true, eveningStamped = false), face.stamps)
        assertEquals("识别中", face.hint)
        assertEquals(HintTone.BRAND, face.hintTone)
        assertTrue(face.capturing)
    }

    @Test
    fun capturingOverridesDoneHint() {
        val face = PunchWidgetFace.of(TodayKind.Workday, morningPunched = true, eveningPunched = true, capturing = true)

        assertEquals("识别中", face.hint)
        assertTrue(face.capturing)
    }

    @Test
    fun capturingAppliesOnRestAndLeaveDaysToo() {
        val rest = PunchWidgetFace.of(TodayKind.RestDay, morningPunched = false, eveningPunched = false, capturing = true)
        val leave = PunchWidgetFace.of(TodayKind.OnLeave(LeaveType.LEAVE), morningPunched = false, eveningPunched = false, capturing = true)

        assertEquals(Stamps.Rest, rest.stamps)
        assertEquals("识别中", rest.hint)
        assertTrue(rest.capturing)
        assertEquals(Stamps.Leave, leave.stamps)
        assertEquals("识别中", leave.hint)
        assertEquals(HintTone.BRAND, leave.hintTone)
        assertTrue(leave.capturing)
    }

    @Test
    fun unstampedStampsAreFaintWhenNotCapturing() {
        listOf(TodayKind.Workday, TodayKind.RestDay, TodayKind.OnLeave(LeaveType.LEAVE)).forEach { kind ->
            val face = PunchWidgetFace.of(kind, morningPunched = true, eveningPunched = false, capturing = false)
            assertEquals(UnstampedTone.FAINT, face.unstampedTone)
        }
    }

    @Test
    fun unstampedStampsTurnBrandWhileCapturing() {
        val face = PunchWidgetFace.of(TodayKind.Workday, morningPunched = true, eveningPunched = false, capturing = true)

        assertEquals(UnstampedTone.BRAND, face.unstampedTone)
        assertEquals(Stamps.Pair(morningStamped = true, eveningStamped = false), face.stamps)
    }

    @Test
    fun defaultFaceIsWorkdayNothingPunched() {
        assertEquals(
            PunchWidgetFace.of(TodayKind.Workday, morningPunched = false, eveningPunched = false, capturing = false),
            PunchWidgetFace.DEFAULT
        )
    }

    @Test
    fun capturingWindowIncludesArmedUntilAndExcludesExpiredOrUnset() {
        assertFalse(PunchWidgetFace.isCapturing(nowMillis = 0L, armedUntilMillis = 0L))
        assertFalse(PunchWidgetFace.isCapturing(nowMillis = 1_000L, armedUntilMillis = 999L))
        assertTrue(PunchWidgetFace.isCapturing(nowMillis = 1_000L, armedUntilMillis = 1_000L))
        assertTrue(PunchWidgetFace.isCapturing(nowMillis = 1_000L, armedUntilMillis = 2_000L))
    }
}
