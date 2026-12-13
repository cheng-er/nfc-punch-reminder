package com.cheng.punchreminder.data

/** Keeps configurable deadlines and lead times compatible with the fixed punch windows. */
object ScheduleSettingsPolicy {
    fun morningPreNotifyMax(settings: PunchSettings): Int = minOf(
        morningDeadline(settings) - WorkSchedule.MORNING_WINDOW_START_SEC / 60,
        WorkSchedule.SUNDAY_MORNING_DEADLINE_MIN - WorkSchedule.MORNING_WINDOW_START_SEC / 60
    )

    fun eveningPreNotifyMax(settings: PunchSettings): Int =
        eveningDeadline(settings) - WorkSchedule.EVENING_WINDOW_START_EXCLUSIVE_SEC / 60

    fun normalize(settings: PunchSettings): PunchSettings {
        return settings.copy(
            morningDeadlineMin = morningDeadline(settings),
            eveningDeadlineMin = eveningDeadline(settings),
            morningPreNotifyMin = settings.morningPreNotifyMin.coerceIn(0, morningPreNotifyMax(settings)),
            eveningPreNotifyMin = settings.eveningPreNotifyMin.coerceIn(0, eveningPreNotifyMax(settings))
        )
    }

    private fun morningDeadline(settings: PunchSettings) = settings.morningDeadlineMin.coerceIn(
        WorkSchedule.MORNING_WINDOW_START_SEC / 60 + 1, WorkSchedule.EVENING_WINDOW_START_EXCLUSIVE_SEC / 60 - 1
    )

    private fun eveningDeadline(settings: PunchSettings) = settings.eveningDeadlineMin.coerceIn(
        WorkSchedule.EVENING_WINDOW_START_EXCLUSIVE_SEC / 60, LAST_MINUTE_OF_DAY
    )

    private const val LAST_MINUTE_OF_DAY = 23 * 60 + 59
}
