package com.cheng.punchreminder.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.cheng.punchreminder.R
import com.cheng.punchreminder.alarm.AlarmNotifier
import com.cheng.punchreminder.alarm.AlarmScheduler
import com.cheng.punchreminder.band.ArmGateway
import com.cheng.punchreminder.band.ArmResult
import com.cheng.punchreminder.data.DiagnosticLog
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.detection.UsageDetector
import com.cheng.punchreminder.ui.MainActivity
import com.cheng.punchreminder.widget.PunchWidget
import com.cheng.punchreminder.widget.PunchWidgetProvider
import java.time.Clock

class CaptureService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var armStartMillis = 0L
    private var armedUntilMillis = 0L
    private var running = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            val shouldContinue = pollOnce()
            if (shouldContinue) {
                handler.postDelayed(this, POLL_INTERVAL_MS)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startCapture(intent)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(pollRunnable)
        super.onDestroy()
    }

    private fun startCapture(intent: Intent?) {
        val now = System.currentTimeMillis()
        startForeground(NOTIFICATION_ID, buildNotification())

        val prefs = SharedPrefs(this)
        val armResult = if (
            intent?.action == ACTION_POLL_EXISTING_ARM &&
            prefs.getWidgetCaptureArmedUntil() > now
        ) {
            ArmResult.Ok(prefs.getWidgetCaptureArmedUntil())
        } else {
            ArmGateway(this, prefs).arm(now, startPollingService = false)
        }

        when (armResult) {
            is ArmResult.Ok -> {
                armedUntilMillis = armResult.armedUntilMillis
                armStartMillis = armedUntilMillis - PunchWidgetProvider.ARM_MILLIS
                running = true
                DiagnosticLog(this).append("capture", "启动识别，窗口至 $armedUntilMillis")
            }
            is ArmResult.Failed -> {
                DiagnosticLog(this).append("capture", "识别启动失败：${armResult.msg}")
                stopCapture(clearArmed = false)
                return
            }
        }

        handler.removeCallbacks(pollRunnable)
        handler.post(pollRunnable)
    }

    private fun pollOnce(): Boolean {
        if (!running) {
            return false
        }

        val prefs = SharedPrefs(this)
        if (prefs.getWidgetCaptureArmedUntil() != armedUntilMillis) {
            stopCapture(clearArmed = false)
            return false
        }

        val now = System.currentTimeMillis()
        val result = recordUsageEvents(prefs, now)
        val stopped = CapturePoller.shouldStop(now, armedUntilMillis, result.added)
        if (stopped) {
            DiagnosticLog(this).append(
                "capture", if (result.added) "命中后停止识别" else "识别窗口超时，未命中"
            )
            stopCapture(clearArmed = true)
        }
        result.refreshWidgetIfNeeded(captureEnded = stopped) { PunchWidget.refresh(this) }
        return !stopped
    }

    private fun recordUsageEvents(prefs: SharedPrefs, nowMillis: Long): CaptureApplyResult {
        val settings = prefs.getSettings()
        val usageDetector = UsageDetector(this)
        if (settings.walletPackage.isBlank() || !usageDetector.hasUsageAccess()) {
            return CaptureApplyResult()
        }

        val clock = Clock.systemDefaultZone()
        val recorder = PunchRecorder(prefs, clock)
        val eventTimes = usageDetector.foregroundEventTimes(
            packageName = settings.walletPackage,
            startMillis = armStartMillis,
            endMillis = nowMillis
        )
        val records = CapturePoller.recordsToApply(
            eventTimes = eventTimes,
            zone = clock.zone,
            settings = settings,
            isWorkday = recorder::isWorkday,
            isOnLeave = recorder::isOnLeave
        )

        val result = CaptureRecordApplier.apply(records, recorder) {
            // 新增后兜底闹钟无需再到点触发(数据锁外的回调)。
            AlarmScheduler(this, prefs).cancelWidgetCaptureCheck()
        }
        result.lastAdded?.let { record ->
            DiagnosticLog(this).append("capture", "命中 ${record.bucket.label()} ${record.eventAt}")
            val notifier = AlarmNotifier(this)
            notifier.cancelAlarm()   // 响铃期间刷卡成功 → 自动停铃;未响铃时安全 no-op
            notifier.showPunched(record.bucket, record.eventAt)
        }
        return result
    }

    private fun stopCapture(clearArmed: Boolean) {
        running = false
        handler.removeCallbacks(pollRunnable)
        if (clearArmed) {
            SharedPrefs(this).setWidgetCaptureArmedUntil(0L)
        }
        @Suppress("DEPRECATION")
        stopForeground(true)
        stopSelf()
    }

    private fun buildNotification(): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            REQUEST_OPEN_MAIN,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            AlarmScheduler.pendingIntentFlags()
        )
        return NotificationCompat.Builder(this, AlarmNotifier.CHANNEL_CAPTURE)
            .setSmallIcon(R.drawable.ic_stat_punch)
            .setContentTitle("正在识别刷卡")
            .setContentText("请刷卡，成功后自动停止")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        const val POLL_INTERVAL_MS = 2_500L
        private const val NOTIFICATION_ID = 20_008
        private const val REQUEST_OPEN_MAIN = 20_009

        fun intent(context: Context): Intent {
            return Intent(context, CaptureService::class.java)
        }

        fun pollExistingArmIntent(context: Context): Intent {
            return Intent(context, CaptureService::class.java)
                .setAction(ACTION_POLL_EXISTING_ARM)
        }

        private const val ACTION_POLL_EXISTING_ARM = "com.cheng.punchreminder.action.POLL_EXISTING_ARM"
    }
}
