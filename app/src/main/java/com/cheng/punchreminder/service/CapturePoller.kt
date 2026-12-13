package com.cheng.punchreminder.service

import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.WorkSchedule
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class CapturePollRecord(
    val bucket: PunchBucket,
    /** 保留事件时间,统一写入入口按此时间和同一时区推导事件业务日。 */
    val eventAt: Long
)

object CapturePoller {
    fun recordsToApply(
        eventTimes: List<Long>,
        zone: ZoneId,
        settings: PunchSettings,
        isWorkday: (LocalDate) -> Boolean,
        isOnLeave: (LocalDate) -> Boolean
    ): List<CapturePollRecord> {
        return eventTimes.mapNotNull { eventAt ->
            val eventTime = Instant.ofEpochMilli(eventAt).atZone(zone)
            val minute = eventTime.hour * 60 + eventTime.minute
            val date = WorkSchedule.businessDate(eventTime.toLocalDate(), minute)
            if (!isWorkday(date) || isOnLeave(date)) {
                return@mapNotNull null
            }
            CapturePollRecord(
                bucket = WorkSchedule.classifyForRecord(settings, date, eventTime.toLocalTime().toSecondOfDay()),
                eventAt = eventAt
            )
        }
    }

    fun shouldStop(nowMillis: Long, armedUntilMillis: Long, recordedAny: Boolean): Boolean {
        return recordedAny || nowMillis >= armedUntilMillis
    }
}
