package com.cheng.punchreminder.ui

import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.data.Punch
import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.data.WorkSchedule
import com.cheng.punchreminder.detection.PunchRecorder
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

sealed interface ManualPunchResult {
    data class Added(val punch: Punch) : ManualPunchResult
    data object Duplicate : ManualPunchResult
    data object FutureDate : ManualPunchResult
    data object InvalidMinute : ManualPunchResult
}

class PunchEditor(private val prefs: Prefs, private val clock: Clock) {
    fun add(date: LocalDate, minuteOfDay: Int, bucket: PunchBucket): ManualPunchResult = synchronized(prefs.dataLock) {
        val operationClock = Clock.fixed(clock.instant(), clock.zone)
        val today = businessToday(LocalDateTime.now(operationClock))
        if (date.isAfter(today)) return ManualPunchResult.FutureDate
        if (minuteOfDay !in 0..1439) return ManualPunchResult.InvalidMinute
        val calendarDate = if (minuteOfDay < WorkSchedule.DAY_ROLLOVER_MIN) date.plusDays(1) else date
        val punch = Punch(calendarDate.atStartOfDay().plusMinutes(minuteOfDay.toLong())
            .atZone(operationClock.zone).toInstant().toEpochMilli(), bucket)
        if (date == today) PunchRecorder(prefs, operationClock).ensureStateFresh()
        var duplicate = false
        prefs.updateDayRecord(date, today) { record ->
            record.updateTimes(bucket) { times ->
                duplicate = PunchRecorder.isDuplicate(times, punch.timeMillis)
                if (duplicate) times else (times + punch.timeMillis).sorted()
            }
        }
        if (duplicate) ManualPunchResult.Duplicate else ManualPunchResult.Added(punch)
    }

    fun remove(date: LocalDate, punch: Punch): Boolean = edit(date, punch) { times ->
        times.filterNot { it == punch.timeMillis }
    }

    /** 撤销按精确时间戳恢复,保留删除之后新增的其他记录。 */
    fun restore(date: LocalDate, punch: Punch): Boolean = edit(date, punch) { times ->
        if (punch.timeMillis in times) times else (times + punch.timeMillis).sorted()
    }

    private fun edit(date: LocalDate, punch: Punch, transform: (List<Long>) -> List<Long>): Boolean =
        synchronized(prefs.dataLock) {
            val operationClock = Clock.fixed(clock.instant(), clock.zone)
            val today = businessToday(LocalDateTime.now(operationClock))
            if (date.isAfter(today)) return false
            if (date == today) PunchRecorder(prefs, operationClock).ensureStateFresh()
            var changed = false
            prefs.updateDayRecord(date, today) { record ->
                record.updateTimes(punch.bucket) { times ->
                    transform(times).also { changed = it != times }
                }
            }
            changed
        }

    private fun DayRecord.updateTimes(bucket: PunchBucket, transform: (List<Long>) -> List<Long>): DayRecord =
        when (bucket) {
            PunchBucket.MORNING -> copy(morningPunchTimes = transform(morningPunchTimes))
            PunchBucket.EVENING -> copy(eveningPunchTimes = transform(eveningPunchTimes))
            PunchBucket.OTHER -> copy(otherPunchTimes = transform(otherPunchTimes))
        }
}
