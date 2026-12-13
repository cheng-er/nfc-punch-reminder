package com.cheng.punchreminder.alarm

import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.testing.MemoryPrefs
import com.cheng.punchreminder.testing.StepClock
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V61-R3-1:一次判定内部只采样一次时钟。步进时钟模拟判定执行期间自然时间跨过 03:00
 * (02:59:59.998 -> .999 -> 03:00:00.001),各判定路径都必须只读一次时钟,
 * 判定所用业务日与存储的 stateDate 一致,真的翻天时才报告 rolledOver。
 */
class SingleClockSampleTest {
    private val friday = LocalDate.of(2026, 6, 19)
    private val saturday = LocalDate.of(2026, 6, 20)

    /** 周五业务日:上班、下班都已刷。 */
    private fun fridayAllPunched() = MemoryPrefs(
        PunchState(stateDate = friday, morningPunchTimes = listOf(1L), eveningPunchTimes = listOf(2L))
    )

    // ---- AlarmStartGuard(终验反例本身) ----

    @Test
    fun guardRejectsPunchedStaleStartWhenRecheckStraddlesThreeAm() {
        val prefs = fridayAllPunched()
        val clock = StepClock.acrossThreeAm()

        val check = AlarmStartGuard.recheck(Slot.EVENING, force = false, prefs = prefs, clock = clock, businessDate = friday)

        assertEquals(AlarmStartCheck(ring = false, rolledOver = false), check)
        assertEquals(friday, prefs.getState().stateDate)
        assertTrue(prefs.getState().eveningPunched)
        assertEquals(1, clock.reads)
    }

    @Test
    fun guardWithoutBusinessDateAlsoJudgesOnOneSample() {
        val prefs = fridayAllPunched()
        val clock = StepClock.acrossThreeAm()

        assertEquals(
            AlarmStartCheck(ring = false, rolledOver = false),
            AlarmStartGuard.recheck(Slot.EVENING, force = false, prefs = prefs, clock = clock)
        )
        assertEquals(friday, prefs.getState().stateDate)
        assertEquals(1, clock.reads)
    }

    @Test
    fun guardReportsRealRolloverAndRejectsYesterdaysStart() {
        val prefs = fridayAllPunched()
        val clock = StepClock.afterThreeAm()

        val check = AlarmStartGuard.recheck(Slot.EVENING, force = false, prefs = prefs, clock = clock, businessDate = friday)

        assertEquals(AlarmStartCheck(ring = false, rolledOver = true), check)
        assertEquals(saturday, prefs.getState().stateDate)
        assertEquals(1, clock.reads)
    }

    @Test
    fun guardJudgesNewDayConsistentlyAfterRealRollover() {
        // 不带日期的旧 intent:翻到周六,周六(默认是工作日)下班未刷 -> 响,且报告翻天。
        val prefs = fridayAllPunched()
        val clock = StepClock.afterThreeAm()

        assertEquals(
            AlarmStartCheck(ring = true, rolledOver = true),
            AlarmStartGuard.recheck(Slot.EVENING, force = false, prefs = prefs, clock = clock)
        )
        assertEquals(saturday, prefs.getState().stateDate)
        assertFalse(prefs.getState().eveningPunched)
        assertEquals(1, clock.reads)
    }

    // ---- DeadlineReceiver 的判定 ----

    @Test
    fun deadlineCheckStraddlingThreeAmUsesOneDay() {
        val prefs = fridayAllPunched()
        val clock = StepClock.acrossThreeAm()

        val result = DeadlineCheck.evaluate(Slot.EVENING, prefs, clock)

        assertEquals(DeadlineEvaluation(DeadlineAction.NONE, businessDate = friday, rolledOver = false), result)
        assertEquals(prefs.getState().stateDate, result.businessDate)
        assertEquals(1, clock.reads)
    }

    @Test
    fun deadlineCheckReportsRealRollover() {
        val prefs = fridayAllPunched()
        val clock = StepClock.afterThreeAm()

        val result = DeadlineCheck.evaluate(Slot.EVENING, prefs, clock)

        assertEquals(DeadlineEvaluation(DeadlineAction.START_ALARM, businessDate = saturday, rolledOver = true), result)
        assertEquals(prefs.getState().stateDate, result.businessDate)
        assertEquals(1, clock.reads)
    }

    // ---- PreNotifyReceiver 的判定 ----

    @Test
    fun preNotifyCheckStraddlingThreeAmUsesOneDay() {
        val prefs = fridayAllPunched()
        val clock = StepClock.acrossThreeAm()

        val result = PreNotifyCheck.evaluate(Slot.EVENING, prefs, clock)

        assertFalse(result.remind)
        assertFalse(result.rolledOver)
        assertEquals(friday, result.businessDate)
        assertEquals(prefs.getState().stateDate, result.businessDate)
        assertEquals(1, clock.reads)
    }

    @Test
    fun preNotifyCheckReportsRealRollover() {
        val prefs = fridayAllPunched()
        val clock = StepClock.afterThreeAm()

        val result = PreNotifyCheck.evaluate(Slot.EVENING, prefs, clock)

        assertTrue(result.remind)
        assertTrue(result.rolledOver)
        assertEquals(saturday, result.businessDate)
        assertEquals(prefs.getState().stateDate, result.businessDate)
        assertEquals(1, clock.reads)
    }

    // ---- MissedAlarmDispatcher 的判定 ----

    @Test
    fun missedAlarmEvaluationStraddlingThreeAmUsesOneDay() {
        val prefs = fridayAllPunched()
        val clock = StepClock.acrossThreeAm()

        val result = MissedAlarmDispatcher.evaluate(prefs, clock)

        assertEquals(MissedAlarmEvaluation(slot = null, businessDate = friday, rolledOver = false), result)
        assertEquals(prefs.getState().stateDate, result.businessDate)
        assertEquals(1, clock.reads)
    }

    @Test
    fun missedAlarmEvaluationReportsRealRollover() {
        val prefs = fridayAllPunched()
        val clock = StepClock.afterThreeAm()

        val result = MissedAlarmDispatcher.evaluate(prefs, clock)

        assertNull(result.slot)
        assertEquals(saturday, result.businessDate)
        assertTrue(result.rolledOver)
        assertEquals(prefs.getState().stateDate, result.businessDate)
        assertEquals(1, clock.reads)
    }
}
