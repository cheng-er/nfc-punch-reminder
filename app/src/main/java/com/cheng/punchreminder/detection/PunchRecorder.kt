package com.cheng.punchreminder.detection

import com.cheng.punchreminder.alarm.JudgeClock
import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.data.WorkSchedule
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/** 识别结果与同一次操作的翻天信号;调用方在数据锁外刷新组件。 */
data class SwipeDetectionResult(val bucket: PunchBucket?, val rolledOver: Boolean)

/** 入账与翻天是独立结果:即使命中去重,调用方也须在锁外处理翻天信号。 */
data class PunchWriteResult(val added: Boolean, val rolledOver: Boolean)

class PunchRecorder(
    private val prefs: Prefs,
    private val clock: Clock = Clock.systemDefaultZone()
) {
    /** 业务日翻天时开新的一天;真的翻天了返回 true(调用方据此刷新桌面组件)。 */
    fun ensureStateFresh(): Boolean = synchronized(prefs.dataLock) {
        ensureStateFresh(JudgeClock.sample(clock))
    }

    private fun ensureStateFresh(fixed: Clock): Boolean {
        val today = JudgeClock.businessDate(fixed)
        // 已存业务日只前进:携带旧时刻的请求不能清空更晚一天的状态和历史。
        return if (prefs.getState().stateDate.isBefore(today)) {
            prefs.resetDailyState(today)
            true
        } else {
            false
        }
    }

    fun onSwipeDetected(atMillis: Long): PunchBucket? = detectSwipe(atMillis).bucket

    fun detectSwipe(atMillis: Long): SwipeDetectionResult = synchronized(prefs.dataLock) {
        val fixed = JudgeClock.sample(clock)
        val rolledOver = ensureStateFresh(fixed)
        val event = Instant.ofEpochMilli(atMillis).atZone(fixed.zone)
        val eventDate = WorkSchedule.businessDate(event.toLocalDate(), event.hour * 60 + event.minute)
        if (!isWorkday(eventDate) || isOnLeave(eventDate) || prefs.getWidgetCaptureArmedUntil() < atMillis) {
            return SwipeDetectionResult(null, rolledOver)
        }
        val bucket = WorkSchedule.classifyForRecord(prefs.getSettings(), eventDate, event.toLocalTime().toSecondOfDay())
        if (updatePunch(bucket, atMillis, eventDate, JudgeClock.businessDate(fixed))) {
            prefs.setWidgetCaptureArmedUntil(0L)
            SwipeDetectionResult(bucket, rolledOver)
        } else {
            SwipeDetectionResult(null, rolledOver)
        }
    }

    /** 无障碍、轮询、最终兜底和闹铃确认共用事件业务日路由及目标日去重。 */
    fun markPunched(bucket: PunchBucket, atMillis: Long): PunchWriteResult = synchronized(prefs.dataLock) {
        val fixed = JudgeClock.sample(clock)
        val rolledOver = ensureStateFresh(fixed)
        val event = Instant.ofEpochMilli(atMillis).atZone(fixed.zone)
        val eventDate = WorkSchedule.businessDate(event.toLocalDate(), event.hour * 60 + event.minute)
        PunchWriteResult(updatePunch(bucket, atMillis, eventDate, JudgeClock.businessDate(fixed)), rolledOver)
    }

    fun markPunched(slot: Slot, atMillis: Long): PunchWriteResult {
        return markPunched(slot.toBucket(), atMillis)
    }

    fun isPunched(slot: Slot): Boolean = synchronized(prefs.dataLock) {
        ensureStateFresh()
        return isSlotPunched(prefs.getState(), slot)
    }

    fun isWorkday(date: LocalDate): Boolean {
        val settings = prefs.getSettings()
        val isoDay = date.dayOfWeek.value
        return isoDay in settings.workdays
    }

    fun leaveFor(date: LocalDate) = prefs.getLeaves().firstOrNull { it.covers(date) }

    fun isOnLeave(date: LocalDate): Boolean = leaveFor(date) != null

    /** 调用方已持有 dataLock 并完成翻天;这里不读时钟、不发布组件。 */
    private fun updatePunch(bucket: PunchBucket, atMillis: Long, eventDate: LocalDate, today: LocalDate): Boolean {
        var added = false
        prefs.updateDayRecord(eventDate, today) { record ->
            val times = when (bucket) {
                PunchBucket.MORNING -> record.morningPunchTimes
                PunchBucket.EVENING -> record.eveningPunchTimes
                PunchBucket.OTHER -> record.otherPunchTimes
            }
            if (isDuplicate(times, atMillis)) {
                record
            } else {
                added = true
                when (bucket) {
                    PunchBucket.MORNING -> record.copy(morningPunchTimes = times + atMillis)
                    PunchBucket.EVENING -> record.copy(eveningPunchTimes = times + atMillis)
                    PunchBucket.OTHER -> record.copy(otherPunchTimes = times + atMillis)
                }
            }
        }
        return added
    }

    private fun isSlotPunched(state: PunchState, slot: Slot): Boolean {
        return when (slot) {
            Slot.MORNING -> state.morningPunched
            Slot.EVENING -> state.eveningPunched
        }
    }

    companion object {
        const val DEDUP_WINDOW_MS = 90_000L

        fun isDuplicate(existing: List<Long>, atMillis: Long): Boolean =
            existing.any { kotlin.math.abs(it - atMillis) < DEDUP_WINDOW_MS }
    }
}
