package com.cheng.punchreminder.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.cheng.punchreminder.data.DiagnosticLog
import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.data.WorkSchedule
import com.cheng.punchreminder.widget.WidgetCaptureCheckReceiver
import java.time.Clock
import java.time.LocalDateTime

class AlarmScheduler(
    private val context: Context,
    private val prefs: Prefs,
    private val clock: Clock = Clock.systemDefaultZone()
) {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)
    private val calculator = ScheduleCalculator(clock.zone)

    fun scheduleAll(): ScheduleResult {
        cancelAll()
        val results = buildList {
            add(scheduleDeadline(Slot.MORNING))
            add(scheduleDeadline(Slot.EVENING))
            // 上班不再排独立轻提醒:响铃检查本身已提前到 8:25(alarmMinute),轻提醒与其重复。
            add(schedulePreNotify(Slot.EVENING))
            add(scheduleDailyReset())
        }
        return ScheduleResult.combine(results).also { result ->
            DiagnosticLog(appContext).append("schedule", "重新排程：$result")
        }
    }

    fun scheduleDeadline(slot: Slot): ScheduleResult {
        // Android 12+ 的 setAlarmClock() 需要 SCHEDULE_EXACT_ALARM 或 USE_EXACT_ALARM。
        // 这里直接尝试排程并把 SecurityException 转成明确结果,避免权限状态与实际调用之间的竞态。
        val triggerAt = nextEligibleOccurrenceMillis(slot)
        val operation = deadlinePendingIntent(slot)
        val showIntent = AlarmNotifier.mainActivityPendingIntent(appContext, requestCode = REQUEST_SHOW_MAIN)

        return try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerAt, showIntent),
                operation
            )
            ScheduleResult.Scheduled
        } catch (_: SecurityException) {
            ScheduleResult.PermissionMissing("SCHEDULE_EXACT_ALARM")
        }
    }

    fun schedulePreNotify(slot: Slot): ScheduleResult {
        // 上班的提前量已并入响铃时刻(alarmMinute),不再有独立轻提醒;防御:清掉可能残留的旧排程。
        if (slot == Slot.MORNING) {
            cancelPreNotify(slot)
            return ScheduleResult.Skipped("morning alarm already fires early")
        }
        val settings = prefs.getSettings()
        val preNotifyMin = WorkSchedule.preNotifyMin(settings, slot)
        if (preNotifyMin <= 0) {
            cancelPreNotify(slot)
            return ScheduleResult.Skipped("${slot.name} preNotifyMin is 0")
        }

        val triggerAt = nextPreNotifyOccurrenceMillis(slot, preNotifyMin)

        return try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(
                    triggerAt,
                    AlarmNotifier.mainActivityPendingIntent(appContext, requestCode = REQUEST_SHOW_MAIN_PRE_NOTIFY)
                ),
                preNotifyPendingIntent(slot)
            )
            ScheduleResult.Scheduled
        } catch (_: SecurityException) {
            ScheduleResult.PermissionMissing("SCHEDULE_EXACT_ALARM")
        }
    }

    fun scheduleDailyReset(): ScheduleResult {
        val triggerAt = nextOccurrenceMillis(RESET_MINUTE_OF_DAY)
        return try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(
                    triggerAt,
                    AlarmNotifier.mainActivityPendingIntent(appContext, requestCode = REQUEST_SHOW_MAIN_RESET)
                ),
                PendingIntent.getBroadcast(
                    appContext,
                    REQUEST_DAILY_RESET,
                    Intent(appContext, DailyResetReceiver::class.java),
                    pendingIntentFlags()
                )
            )
            ScheduleResult.Scheduled
        } catch (_: SecurityException) {
            ScheduleResult.PermissionMissing("SCHEDULE_EXACT_ALARM")
        }
    }

    fun scheduleWidgetCaptureCheck(armedUntilMillis: Long): ScheduleResult {
        val showIntent = AlarmNotifier.mainActivityPendingIntent(appContext, requestCode = REQUEST_SHOW_MAIN_WIDGET)
        val operation = PendingIntent.getBroadcast(
            appContext,
            REQUEST_WIDGET_CAPTURE_CHECK,
            widgetCaptureCheckIntent()
                .putExtra(WidgetCaptureCheckReceiver.EXTRA_ARMED_UNTIL, armedUntilMillis),
            pendingIntentFlags()
        )
        return try {
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(armedUntilMillis, showIntent),
                operation
            )
            ScheduleResult.Scheduled
        } catch (_: SecurityException) {
            ScheduleResult.PermissionMissing("SCHEDULE_EXACT_ALARM")
        }
    }

    fun cancelAll() {
        Slot.entries.forEach { slot ->
            alarmManager.cancel(deadlinePendingIntent(slot))
        }
        alarmManager.cancel(
            PendingIntent.getBroadcast(
                appContext,
                REQUEST_DAILY_RESET,
                Intent(appContext, DailyResetReceiver::class.java),
                pendingIntentFlags()
            )
        )
        Slot.entries.forEach { slot ->
            cancelPreNotify(slot)
        }
    }

    /** 识别成功后撤掉排过的组件兜底闹钟;PendingIntent 与排程时同一 requestCode / component / flags。 */
    fun cancelWidgetCaptureCheck() {
        alarmManager.cancel(
            PendingIntent.getBroadcast(
                appContext,
                REQUEST_WIDGET_CAPTURE_CHECK,
                widgetCaptureCheckIntent(),
                pendingIntentFlags()
            )
        )
    }

    private fun widgetCaptureCheckIntent(): Intent {
        return Intent(appContext, WidgetCaptureCheckReceiver::class.java)
    }

    private fun nextEligibleOccurrenceMillis(slot: Slot): Long {
        val settings = prefs.getSettings()
        return calculator.nextEligibleDateTime(
            now = LocalDateTime.now(clock),
            workdays = settings.workdays
        ) { date ->
            // 响铃检查用 alarmMinute:上班提前到 8:25(8:30 到点才响就来不及刷),下班仍 18:30。
            WorkSchedule.alarmMinute(settings, slot, date)
        }.atZone(clock.zone).toInstant().toEpochMilli()
    }

    private fun nextPreNotifyOccurrenceMillis(slot: Slot, preNotifyMin: Int): Long {
        val settings = prefs.getSettings()
        return calculator.nextEligibleDateTime(
            now = LocalDateTime.now(clock),
            workdays = settings.workdays
        ) { date ->
            ScheduleCalculator.preNotifyMinute(
                deadlineMinute = WorkSchedule.deadlineMinute(settings, slot, date),
                preNotifyMin = preNotifyMin
            )
        }.atZone(clock.zone).toInstant().toEpochMilli()
    }

    private fun nextOccurrenceMillis(minuteOfDay: Int): Long {
        return calculator.nextDailyMillis(
            now = LocalDateTime.now(clock),
            minuteOfDay = minuteOfDay
        )
    }

    private fun deadlinePendingIntent(slot: Slot): PendingIntent {
        val requestCode = when (slot) {
            Slot.MORNING -> REQUEST_MORNING_DEADLINE
            Slot.EVENING -> REQUEST_EVENING_DEADLINE
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCode,
            Intent(appContext, DeadlineReceiver::class.java).putExtra(EXTRA_SLOT, slot.name),
            pendingIntentFlags()
        )
    }

    private fun preNotifyPendingIntent(slot: Slot): PendingIntent {
        val requestCode = when (slot) {
            Slot.MORNING -> REQUEST_MORNING_PRE_NOTIFY
            Slot.EVENING -> REQUEST_EVENING_PRE_NOTIFY
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCode,
            Intent(appContext, PreNotifyReceiver::class.java).putExtra(EXTRA_SLOT, slot.name),
            pendingIntentFlags()
        )
    }

    private fun cancelPreNotify(slot: Slot) {
        alarmManager.cancel(preNotifyPendingIntent(slot))
    }

    companion object {
        const val EXTRA_SLOT = "extra_slot"

        const val RESET_MINUTE_OF_DAY = WorkSchedule.DAY_ROLLOVER_MIN
        private const val REQUEST_MORNING_DEADLINE = 10_001
        private const val REQUEST_EVENING_DEADLINE = 10_002
        private const val REQUEST_DAILY_RESET = 10_003
        private const val REQUEST_SHOW_MAIN = 10_004
        private const val REQUEST_SHOW_MAIN_RESET = 10_005
        private const val REQUEST_MORNING_PRE_NOTIFY = 10_006
        private const val REQUEST_EVENING_PRE_NOTIFY = 10_007
        private const val REQUEST_SHOW_MAIN_PRE_NOTIFY = 10_008
        private const val REQUEST_WIDGET_CAPTURE_CHECK = 10_009
        private const val REQUEST_SHOW_MAIN_WIDGET = 10_010

        fun pendingIntentFlags(): Int {
            return PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        }
    }
}

sealed interface ScheduleResult {
    data object Scheduled : ScheduleResult
    data class Partial(val failures: List<ScheduleResult>) : ScheduleResult
    data class Skipped(val reason: String) : ScheduleResult
    data class PermissionMissing(val permission: String) : ScheduleResult
    data class Failed(val reason: String) : ScheduleResult

    companion object {
        fun combine(results: List<ScheduleResult>): ScheduleResult {
            val failures = results.filter {
                it != Scheduled && it !is Skipped
            }
            return if (failures.isEmpty()) Scheduled else Partial(failures)
        }
    }
}
