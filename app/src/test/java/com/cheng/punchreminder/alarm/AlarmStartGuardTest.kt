package com.cheng.punchreminder.alarm

import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.LeaveType
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.testing.MemoryPrefs
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 开播前复核:按"当前"存储的数据决定旧的 START 是否还应响铃。 */
class AlarmStartGuardTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val friday = LocalDate.of(2026, 6, 19)
    private val saturday = LocalDate.of(2026, 6, 20)
    private val monday = LocalDate.of(2026, 6, 22)

    private fun clockAt(dateTime: LocalDateTime): Clock =
        Clock.fixed(dateTime.atZone(zone).toInstant(), zone)

    private fun punched(date: LocalDate, morning: Boolean = false, evening: Boolean = false) =
        PunchState(
            stateDate = date,
            morningPunchTimes = if (morning) listOf(1L) else emptyList(),
            eveningPunchTimes = if (evening) listOf(2L) else emptyList()
        )

    @Test
    fun unpunchedWorkdaySlotStillRings() {
        val prefs = MemoryPrefs(PunchState.empty(friday))

        assertTrue(
            AlarmStartGuard.shouldRing(Slot.MORNING, force = false, prefs = prefs, clock = clockAt(friday.atTime(8, 26)))
        )
    }

    @Test
    fun alreadyPunchedSlotDoesNotRing() {
        val prefs = MemoryPrefs(punched(friday, morning = true))
        val clock = clockAt(friday.atTime(8, 26))

        assertFalse(AlarmStartGuard.shouldRing(Slot.MORNING, force = false, prefs = prefs, clock = clock))
        // 只看本时段:上班已刷不挡下班。
        assertTrue(AlarmStartGuard.shouldRing(Slot.EVENING, force = false, prefs = prefs, clock = clock))
    }

    @Test
    fun leaveDayDoesNotRing() {
        val prefs = MemoryPrefs(
            state = PunchState.empty(friday),
            leaves = listOf(LeavePeriod("l1", friday, friday, LeaveType.LEAVE))
        )

        assertFalse(
            AlarmStartGuard.shouldRing(Slot.MORNING, force = false, prefs = prefs, clock = clockAt(friday.atTime(8, 26)))
        )
    }

    @Test
    fun restDayDoesNotRing() {
        val prefs = MemoryPrefs(
            state = PunchState.empty(saturday),
            settings = PunchSettings.default().copy(workdays = setOf(1, 2, 3, 4, 5))
        )

        assertFalse(
            AlarmStartGuard.shouldRing(Slot.EVENING, force = false, prefs = prefs, clock = clockAt(saturday.atTime(18, 45)))
        )
    }

    @Test
    fun beforeThreeAmStillUsesPreviousBusinessDay() {
        // 周六 00:20 仍属周五业务日:周五是工作日,下班未刷 -> 响;不能提前翻到周六。
        val settings = PunchSettings.default().copy(workdays = setOf(1, 2, 3, 4, 5))
        val unpunched = MemoryPrefs(state = PunchState.empty(friday), settings = settings)
        val clock = clockAt(saturday.atTime(0, 20))

        assertTrue(AlarmStartGuard.shouldRing(Slot.EVENING, force = false, prefs = unpunched, clock = clock))
        assertEquals(friday, unpunched.getState().stateDate)

        val eveningDone = MemoryPrefs(state = punched(friday, evening = true), settings = settings)
        assertFalse(AlarmStartGuard.shouldRing(Slot.EVENING, force = false, prefs = eveningDone, clock = clock))
    }

    @Test
    fun afterThreeAmRollsOverBeforeJudging() {
        // 周六 03:10 已是周六业务日(休息日):先 ensureStateFresh 翻天,再按休息日判定 -> 不响。
        val settings = PunchSettings.default().copy(workdays = setOf(1, 2, 3, 4, 5))
        val prefs = MemoryPrefs(state = PunchState.empty(friday), settings = settings)

        assertFalse(
            AlarmStartGuard.shouldRing(Slot.EVENING, force = false, prefs = prefs, clock = clockAt(saturday.atTime(3, 10)))
        )
        assertEquals(saturday, prefs.getState().stateDate)
    }

    @Test
    fun staleYesterdayPunchDoesNotSuppressTodaysAlarm() {
        // 存储里还是上周五"上班已刷";周一 08:26 复核必须先翻天,否则会被昨天的记录误挡。
        val prefs = MemoryPrefs(state = punched(friday, morning = true))

        assertTrue(
            AlarmStartGuard.shouldRing(Slot.MORNING, force = false, prefs = prefs, clock = clockAt(monday.atTime(8, 26)))
        )
        assertEquals(monday, prefs.getState().stateDate)
    }

    @Test
    fun forcedStartSkipsRecheckAndDoesNotTouchData() {
        val settings = PunchSettings.default().copy(workdays = setOf(1, 2, 3, 4, 5))
        val prefs = MemoryPrefs(
            state = punched(friday, morning = true, evening = true),
            settings = settings,
            leaves = listOf(LeavePeriod("l1", friday, saturday, LeaveType.LEAVE))
        )

        assertTrue(
            AlarmStartGuard.shouldRing(Slot.MORNING, force = true, prefs = prefs, clock = clockAt(saturday.atTime(8, 26)))
        )
        assertEquals(friday, prefs.getState().stateDate)
    }

    @Test
    fun rejectedStartKeepsAlarmThatIsAlreadyRinging() {
        assertEquals(RejectedStart.KEEP_CURRENT_ALARM, AlarmStartGuard.onRejected(isRinging = true))
        assertEquals(RejectedStart.PROMOTE_THEN_STOP, AlarmStartGuard.onRejected(isRinging = false))
    }

    @Test
    fun staleEveningStartFromBeforeThreeAmDoesNotRingAfterRollover() {
        // 周五 23:59 判定下班该补响(随后刷卡 + STOP),旧 START 到周六 03:10 才处理:
        // 已是周六业务日(默认设置周六也是工作日、下班未刷),不带日期时会误响,带了周五日期就必须不响。
        val prefs = MemoryPrefs(state = punched(friday, evening = true))
        val clock = clockAt(saturday.atTime(3, 10))

        assertFalse(
            AlarmStartGuard.shouldRing(Slot.EVENING, force = false, prefs = prefs, clock = clock, businessDate = friday)
        )
        assertEquals(saturday, prefs.getState().stateDate)
    }

    @Test
    fun sameBusinessDayStartIsStillRecheckedNormally() {
        val clock = clockAt(saturday.atTime(0, 20))

        assertTrue(
            AlarmStartGuard.shouldRing(
                Slot.EVENING, force = false, prefs = MemoryPrefs(PunchState.empty(friday)), clock = clock, businessDate = friday
            )
        )
        assertFalse(
            AlarmStartGuard.shouldRing(
                Slot.EVENING, force = false, prefs = MemoryPrefs(punched(friday, evening = true)), clock = clock,
                businessDate = friday
            )
        )
    }

    @Test
    fun startWithoutBusinessDateSkipsDateCheck() {
        // 旧 intent(没带业务日):只做原来的复核。
        val prefs = MemoryPrefs(state = punched(friday, evening = true))

        assertTrue(
            AlarmStartGuard.shouldRing(Slot.EVENING, force = false, prefs = prefs, clock = clockAt(saturday.atTime(3, 10)))
        )
    }

    @Test
    fun forcedStartIgnoresMismatchedBusinessDate() {
        val prefs = MemoryPrefs(state = PunchState.empty(saturday))

        assertTrue(
            AlarmStartGuard.shouldRing(
                Slot.MORNING, force = true, prefs = prefs, clock = clockAt(saturday.atTime(8, 26)), businessDate = friday
            )
        )
    }

    @Test
    fun recheckReportsRolloverSoServiceCanRefreshWidget() {
        // 周六 03:10,存储还是周五:复核里的 ensureStateFresh 真的翻天 -> rolledOver = true。
        val settings = PunchSettings.default().copy(workdays = setOf(1, 2, 3, 4, 5))
        val prefs = MemoryPrefs(state = PunchState.empty(friday), settings = settings)

        val check = AlarmStartGuard.recheck(Slot.EVENING, force = false, prefs = prefs, clock = clockAt(saturday.atTime(3, 10)))

        assertEquals(AlarmStartCheck(ring = false, rolledOver = true), check)
    }

    @Test
    fun rolloverIsReportedEvenWhenBusinessDateMismatchRejects() {
        val prefs = MemoryPrefs(state = punched(friday, evening = true))

        val check = AlarmStartGuard.recheck(
            Slot.EVENING, force = false, prefs = prefs, clock = clockAt(saturday.atTime(3, 10)), businessDate = friday
        )

        assertEquals(AlarmStartCheck(ring = false, rolledOver = true), check)
    }

    @Test
    fun noRolloverWhenStateIsAlreadyCurrent() {
        val prefs = MemoryPrefs(PunchState.empty(friday))

        assertEquals(
            AlarmStartCheck(ring = true, rolledOver = false),
            AlarmStartGuard.recheck(Slot.MORNING, force = false, prefs = prefs, clock = clockAt(friday.atTime(8, 26)))
        )
        // 同一业务日的 00:20 也不算翻天。
        assertEquals(
            false,
            AlarmStartGuard.recheck(Slot.EVENING, force = false, prefs = prefs, clock = clockAt(saturday.atTime(0, 20))).rolledOver
        )
    }

    @Test
    fun forcedRecheckNeverRollsOver() {
        val prefs = MemoryPrefs(PunchState.empty(friday))

        assertEquals(
            AlarmStartCheck(ring = true, rolledOver = false),
            AlarmStartGuard.recheck(Slot.MORNING, force = true, prefs = prefs, clock = clockAt(monday.atTime(8, 26)))
        )
        assertEquals(friday, prefs.getState().stateDate)
    }

    @Test
    fun serviceRefreshesWidgetOnRolloverOutsideDataLock() {
        // W1:真的翻天就刷新组件;锁顺序"组件锁 -> 数据锁",刷新不能在 dataLock 内,复核本身也不刷新。
        val service = alarmSource("AlarmService.kt")
        val guard = alarmSource("AlarmStartGuard.kt")
        // 刷新放在 startAlarm / discardStart(都先兑现 startForeground)之后,用 applicationContext。
        val recheckAt = service.indexOf("AlarmStartGuard.recheck(")
        val decideAt = service.indexOf("if (check.ring) startAlarm(")
        val refreshAt = service.indexOf("if (check.rolledOver) PunchWidget.refresh(applicationContext)")

        assertTrue(recheckAt >= 0 && decideAt > recheckAt && refreshAt > decideAt)
        assertFalse(service.contains("PunchWidget.refresh(this)"))
        assertFalse(service.contains("synchronized"))
        assertFalse(service.contains("dataLock"))
        assertFalse(guard.contains("PunchWidget"))
    }

    private fun alarmSource(name: String): String {
        val relativePath = "src/main/java/com/cheng/punchreminder/alarm/$name"
        return listOf(File(relativePath), File("app/$relativePath"))
            .firstOrNull { it.isFile }
            ?.readText()
            ?: error("$relativePath not found")
    }
}
