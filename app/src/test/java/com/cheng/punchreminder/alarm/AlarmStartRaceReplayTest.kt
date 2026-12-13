package com.cheng.punchreminder.alarm

import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.testing.MemoryPrefs
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 重放 V61-R2-1:旧的补响检查已判定 MORNING 该响但还没发 START -> 刷卡写入 + STOP ->
 * 旧检查恢复后才发 START。用内存"服务"代替 AlarmService:命令按到达顺序在单线程
 * ("主线程")上处理,START 的处理与 AlarmService 一致:先过 [AlarmStartGuard] 再决定是否响。
 */
class AlarmStartRaceReplayTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val friday = LocalDate.of(2026, 6, 19)
    private val now = LocalDateTime.of(2026, 6, 19, 8, 26)
    private val clock = Clock.fixed(now.atZone(zone).toInstant(), zone)
    private val punchAt = clock.millis()

    /** 内存版闹铃服务:只模拟"是否在响"与命令处理顺序。 */
    private class MemoryAlarmService(
        private val prefs: MemoryPrefs,
        private val clock: Clock,
        private val guarded: Boolean = true
    ) {
        var ringing: Slot? = null
            private set
        val received = mutableListOf<String>()
        val rejected = mutableListOf<Slot>()

        fun start(slot: Slot, force: Boolean = false, businessDate: LocalDate? = null) {
            received += "START $slot"
            val ring = !guarded || AlarmStartGuard.shouldRing(slot, force, prefs, clock, businessDate)
            if (ring) {
                ringing = slot
                return
            }
            rejected += slot
            when (AlarmStartGuard.onRejected(isRinging = ringing != null)) {
                RejectedStart.KEEP_CURRENT_ALARM -> Unit
                RejectedStart.PROMOTE_THEN_STOP -> ringing = null
            }
        }

        fun stop() {
            received += "STOP"
            ringing = null
        }
    }

    private fun oldCheckerDueSlots(prefs: MemoryPrefs): List<Slot> {
        val recorder = PunchRecorder(prefs, clock)
        recorder.ensureStateFresh()
        return MissedAlarmChecker.dueSlots(
            now = LocalDateTime.now(clock),
            settings = prefs.getSettings(),
            state = prefs.getState(),
            isWorkday = recorder::isWorkday,
            isOnLeave = recorder::isOnLeave
        )
    }

    private fun replayFinalCheckInterleaving(guarded: Boolean): Pair<MemoryAlarmService, MemoryPrefs> {
        val prefs = MemoryPrefs(PunchState.empty(friday))
        val service = MemoryAlarmService(prefs, clock, guarded)
        val mainThread = Executors.newSingleThreadExecutor()
        val judged = CountDownLatch(1)
        val resume = CountDownLatch(1)
        var judgedSlots: List<Slot> = emptyList()

        val oldCheck = Thread {
            judgedSlots = oldCheckerDueSlots(prefs)
            judged.countDown()
            resume.await(5, TimeUnit.SECONDS)
            judgedSlots.firstOrNull()?.let { slot -> mainThread.submit { service.start(slot) } }
        }
        oldCheck.start()
        assertTrue(judged.await(5, TimeUnit.SECONDS))
        assertEquals(listOf(Slot.MORNING), judgedSlots)

        // 刷卡写入在 STOP 之前(PunchRecorder 的数据锁内写入,返回后才发 STOP)。
        assertTrue(PunchRecorder(prefs, clock).markPunched(Slot.MORNING, punchAt).added)
        mainThread.submit { service.stop() }.get(5, TimeUnit.SECONDS)

        resume.countDown()
        oldCheck.join(5_000)
        mainThread.shutdown()
        assertTrue(mainThread.awaitTermination(5, TimeUnit.SECONDS))
        return service to prefs
    }

    @Test
    fun staleStartArrivingAfterPunchAndStopDoesNotRing() {
        val (service, prefs) = replayFinalCheckInterleaving(guarded = true)

        assertEquals(listOf("STOP", "START MORNING"), service.received)
        assertTrue(prefs.getState().morningPunched)
        assertEquals(listOf(Slot.MORNING), service.rejected)
        assertNull(service.ringing)
    }

    @Test
    fun withoutRecheckTheSameInterleavingLeavesAlarmRinging() {
        // 对照:不复核时同一交错会留下铃声,证明上面的用例确实覆盖了 V61-R2-1。
        val (service, _) = replayFinalCheckInterleaving(guarded = false)

        assertEquals(listOf("STOP", "START MORNING"), service.received)
        assertEquals(Slot.MORNING, service.ringing)
    }

    @Test
    fun everyPlacementOfStaleStartAroundPunchAndStopEndsSilent() {
        // 刷卡写入总在 STOP 之前;旧 START 只可能落在三处:写入前 / 写入与 STOP 之间 / STOP 之后。
        for (startPosition in 0..2) {
            val prefs = MemoryPrefs(PunchState.empty(friday))
            val service = MemoryAlarmService(prefs, clock)
            assertEquals(listOf(Slot.MORNING), oldCheckerDueSlots(prefs))

            if (startPosition == 0) service.start(Slot.MORNING)
            assertTrue(PunchRecorder(prefs, clock).markPunched(Slot.MORNING, punchAt).added)
            if (startPosition == 1) service.start(Slot.MORNING)
            service.stop()
            if (startPosition == 2) service.start(Slot.MORNING)

            assertNull("startPosition=$startPosition", service.ringing)
        }
    }

    @Test
    fun rejectedStaleStartDoesNotSilenceAnotherRingingAlarm() {
        // 下班未刷正在响,此时到达一个已刷时段的旧 START:不响新的,也不掐掉正在响的。
        val prefs = MemoryPrefs(
            PunchState(stateDate = friday, morningPunchTimes = listOf(punchAt), eveningPunchTimes = emptyList())
        )
        val evening = Clock.fixed(friday.atTime(18, 45).atZone(zone).toInstant(), zone)
        val service = MemoryAlarmService(prefs, evening)

        service.start(Slot.EVENING)
        service.start(Slot.MORNING)

        assertEquals(listOf(Slot.MORNING), service.rejected)
        assertEquals(Slot.EVENING, service.ringing)
    }

    @Test
    fun staleEveningStartCrossingThreeAmDoesNotRing() {
        // 截止广播在周五 23:59 判定下班未刷(业务日=周五)并发 START;刷卡 + STOP 后,
        // 旧 START 拖到周六 03:10 才被处理:复核已翻到周六业务日,与 START 携带的周五不一致 -> 不响。
        val judgeClock = Clock.fixed(friday.atTime(23, 59).atZone(zone).toInstant(), zone)
        val prefs = MemoryPrefs(PunchState.empty(friday))
        assertTrue(AlarmStartGuard.shouldRing(Slot.EVENING, force = false, prefs = prefs, clock = judgeClock, businessDate = friday))

        assertTrue(PunchRecorder(prefs, judgeClock).markPunched(Slot.EVENING, judgeClock.millis()).added)
        val lateClock = Clock.fixed(friday.plusDays(1).atTime(3, 10).atZone(zone).toInstant(), zone)
        val service = MemoryAlarmService(prefs, lateClock)
        service.stop()
        service.start(Slot.EVENING, businessDate = friday)

        assertEquals(listOf(Slot.EVENING), service.rejected)
        assertNull(service.ringing)
    }

    @Test
    fun staleEveningStartWithinSameBusinessDayIsRecheckedAsBefore() {
        // 同一业务日(周六 00:20 仍属周五)到达:不触发日期拒绝,照旧按已刷判定。
        val sameDayClock = Clock.fixed(friday.plusDays(1).atTime(0, 20).atZone(zone).toInstant(), zone)
        val unpunched = MemoryAlarmService(MemoryPrefs(PunchState.empty(friday)), sameDayClock)
        unpunched.start(Slot.EVENING, businessDate = friday)
        assertEquals(Slot.EVENING, unpunched.ringing)

        val prefs = MemoryPrefs(PunchState.empty(friday))
        assertTrue(PunchRecorder(prefs, sameDayClock).markPunched(Slot.EVENING, sameDayClock.millis()).added)
        val punched = MemoryAlarmService(prefs, sameDayClock)
        punched.stop()
        punched.start(Slot.EVENING, businessDate = friday)
        assertNull(punched.ringing)
    }
}
