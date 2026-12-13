package com.cheng.punchreminder.ui

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object TimeFormatters {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun minuteOfDay(minutes: Int): String {
        return LocalTime.MIDNIGHT.plusMinutes(minutes.toLong()).format(timeFormatter)
    }

    fun epochMillis(millis: Long): String {
        if (millis <= 0L) {
            return "未记录"
        }
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(timeFormatter)
    }
}
