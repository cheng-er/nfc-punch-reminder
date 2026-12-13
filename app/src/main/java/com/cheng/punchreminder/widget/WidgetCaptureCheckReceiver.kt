package com.cheng.punchreminder.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cheng.punchreminder.alarm.AlarmNotifier
import com.cheng.punchreminder.data.DiagnosticLog
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.detection.UsageDetector
import com.cheng.punchreminder.service.CaptureApplyResult
import com.cheng.punchreminder.service.CapturePoller
import com.cheng.punchreminder.service.CaptureRecordApplier
import java.time.Clock

class WidgetCaptureCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val prefs = SharedPrefs(appContext)
        val storedArmedUntil = prefs.getWidgetCaptureArmedUntil()
        val armedUntil = intent.getLongExtra(EXTRA_ARMED_UNTIL, storedArmedUntil)
        if (!WidgetCaptureCheckPlanner.shouldProcess(armedUntil, storedArmedUntil)) {
            DiagnosticLog(appContext).append(
                "check", "兜底检查跳过：armed=$armedUntil，当前 $storedArmedUntil"
            )
            return
        }

        val settings = prefs.getSettings()
        val usageDetector = UsageDetector(appContext)
        val eventTimes = if (settings.walletPackage.isNotBlank() && usageDetector.hasUsageAccess()) {
            usageDetector.foregroundEventTimes(
                packageName = settings.walletPackage,
                startMillis = armedUntil - PunchWidgetProvider.ARM_MILLIS,
                endMillis = armedUntil
            )
        } else {
            emptyList()
        }

        var result = CaptureApplyResult()
        if (eventTimes.isNotEmpty()) {
            val clock = Clock.systemDefaultZone()
            val recorder = PunchRecorder(prefs, clock)
            val records = CapturePoller.recordsToApply(
                eventTimes = eventTimes,
                zone = clock.zone,
                settings = settings,
                isWorkday = recorder::isWorkday,
                isOnLeave = recorder::isOnLeave
            )
            result = CaptureRecordApplier.apply(records, recorder)
            result.lastAdded?.let { record ->
                val notifier = AlarmNotifier(appContext)
                notifier.cancelAlarm()   // 兜底补记成功也停铃(响铃期间);未响铃时安全 no-op
                notifier.showPunched(record.bucket, record.eventAt)
            }
        }
        DiagnosticLog(appContext).append(
            "check", "兜底检查：事件 ${eventTimes.size} 个，${if (result.added) "新增" else "无新增"}"
        )

        prefs.setWidgetCaptureArmedUntil(0L)
        result.refreshWidgetIfNeeded(captureEnded = true) { PunchWidget.refresh(appContext) }
    }

    companion object {
        const val EXTRA_ARMED_UNTIL = "extra_armed_until"
    }
}
