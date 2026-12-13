package com.cheng.punchreminder.alarm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.cheng.punchreminder.R
import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.ui.MainActivity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class AlarmNotifier(private val context: Context) {
    private val appContext = context.applicationContext

    fun showPunched(slot: Slot, atMillis: Long) {
        showPunched(slot.toBucket(), atMillis)
    }

    fun showPunched(bucket: PunchBucket, atMillis: Long) {
        val text = "${bucket.label()}卡已记录 ${timeText(atMillis)}"
        notify(
            id = STATUS_NOTIFICATION_ID,
            notification = NotificationCompat.Builder(appContext, CHANNEL_STATUS)
                .setSmallIcon(R.drawable.ic_stat_punch)
                .setContentTitle("刷卡已记录")
                .setContentText(text)
                .setContentIntent(mainActivityPendingIntent(appContext, REQUEST_OPEN_MAIN_FROM_STATUS))
                .setAutoCancel(true)
                .build()
        )
    }

    fun showPreReminder(slot: Slot, minutesBeforeDeadline: Int) {
        notify(
            id = PRE_REMINDER_NOTIFICATION_ID,
            // 独立高优先级渠道:提前提醒是"催办",必须带声音+震动,不能与静默状态通知混用。
            notification = NotificationCompat.Builder(appContext, CHANNEL_REMIND)
                .setSmallIcon(R.drawable.ic_stat_punch)
                .setContentTitle("${slot.label()}快到截止时间")
                .setContentText("还有 $minutesBeforeDeadline 分钟，别忘了刷卡。")
                .setContentIntent(mainActivityPendingIntent(appContext, REQUEST_OPEN_MAIN_FROM_STATUS))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
                .setAutoCancel(true)
                .build()
        )
    }

    fun showCalibrationCaptured(packageName: String) {
        notify(
            id = CALIBRATION_NOTIFICATION_ID,
            notification = NotificationCompat.Builder(appContext, CHANNEL_STATUS)
                .setSmallIcon(R.drawable.ic_stat_punch)
                .setContentTitle("识别到候选包名")
                .setContentText(packageName)
                .setContentIntent(mainActivityPendingIntent(appContext, REQUEST_OPEN_MAIN_FROM_STATUS))
                .setAutoCancel(true)
                .build()
        )
    }

    /**
     * 触发闹铃。改为启动前台 [AlarmService] 来播放声音并展示通知,
     * 不再从后台直接 startActivity(那在 Android 10+ 会被系统拦截)。
     * Activity 由通知里的全屏 intent 拉起;即便拉不起来,声音与"停止"动作仍在。
     *
     * [force] 只给测试闹铃用:跳过 [AlarmService] 的开播前复核;业务路径一律不强制。
     * [businessDate] 是发出判定那一刻的业务日,业务路径必须带上(复核时跨业务日即不响)。
     */
    fun startAlarm(slot: Slot, force: Boolean = false, businessDate: LocalDate? = null) {
        AlarmService.start(appContext, slot, force, businessDate)
    }

    /**
     * 手环镜像通知:闹铃的前台通知是 ongoing,小米运动健康这类转发工具往往不转发;
     * 因此响铃期间另发一条普通(非 ongoing、可自动消除)通知专供转发上腕,
     * 由 [AlarmService] 周期性重发,让手环跟着闹铃反复震动。手机端渠道静音,避免与铃声叠加。
     */
    fun showAlarmMirror(slot: Slot) {
        notify(
            id = MIRROR_NOTIFICATION_ID,
            notification = NotificationCompat.Builder(appContext, CHANNEL_MIRROR)
                .setSmallIcon(R.drawable.ic_stat_punch)
                .setContentTitle("未检测到${slot.label()}刷卡")
                .setContentText("请尽快刷卡！")
                .setContentIntent(mainActivityPendingIntent(appContext, REQUEST_OPEN_MAIN_FROM_STATUS))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setOnlyAlertOnce(false)
                .setAutoCancel(true)
                .build()
        )
    }

    fun cancelAlarmMirror() {
        NotificationManagerCompat.from(appContext).cancel(MIRROR_NOTIFICATION_ID)
    }

    /** 供 [AlarmService] 用作前台通知:带全屏 intent(拉起 AlarmActivity)+"停止"动作。 */
    fun buildAlarmNotification(slot: Slot): android.app.Notification {
        val fullScreenIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_OPEN_ALARM,
            Intent(appContext, AlarmActivity::class.java)
                .putExtra(AlarmScheduler.EXTRA_SLOT, slot.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            AlarmScheduler.pendingIntentFlags()
        )
        val stopIntent = PendingIntent.getService(
            appContext,
            REQUEST_STOP_ALARM,
            Intent(appContext, AlarmService::class.java).setAction(AlarmService.ACTION_STOP),
            AlarmScheduler.pendingIntentFlags()
        )
        return NotificationCompat.Builder(appContext, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_punch)
            .setContentTitle("未检测到${slot.label()}刷卡")
            .setContentText("请确认是否已经刷卡。")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenIntent, true)
            .setContentIntent(fullScreenIntent)
            .addAction(0, "停止响铃", stopIntent)
            .setOngoing(true)
            .build()
    }

    /**
     * 开播前复核不通过时的过渡前台通知:服务经 startForegroundService 拉起,必须先 startForeground
     * 才能停止;随后立即 stopForeground(REMOVE) 移除。静默、无全屏 intent,不会拉起闹铃页。
     */
    fun buildDiscardedStartNotification(): android.app.Notification {
        return NotificationCompat.Builder(appContext, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_stat_punch)
            .setContentTitle("闹铃已取消")
            .setContentText("已刷卡或今天无需刷卡。")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setSilent(true)
            .build()
    }

    /**
     * [AlarmService.start] 被系统拒绝(后台启动前台服务限制)时的兜底通知:
     * 高优先级 + 全屏 intent 拉到 [AlarmActivity],避免到点完全没动静。
     */
    fun showServiceStartFailure() {
        val openIntent = PendingIntent.getActivity(
            appContext,
            REQUEST_OPEN_ALARM_FAILURE,
            Intent(appContext, AlarmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            AlarmScheduler.pendingIntentFlags()
        )
        notify(
            id = SERVICE_START_FAILURE_NOTIFICATION_ID,
            notification = NotificationCompat.Builder(appContext, CHANNEL_ALARM)
                .setSmallIcon(R.drawable.ic_stat_punch)
                .setContentTitle("闹钟服务无法启动，请点击查看")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setFullScreenIntent(openIntent, true)
                .setContentIntent(openIntent)
                .setAutoCancel(true)
                .build()
        )
    }

    fun cancelAlarm() {
        AlarmService.stop(appContext)
        NotificationManagerCompat.from(appContext).cancel(ALARM_NOTIFICATION_ID)
    }

    private fun notify(id: Int, notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        NotificationManagerCompat.from(appContext).notify(id, notification)
    }

    private fun timeText(atMillis: Long): String {
        return FORMATTER.format(Instant.ofEpochMilli(atMillis).atZone(ZoneId.systemDefault()))
    }

    companion object {
        const val CHANNEL_STATUS = "punch_status"
        const val CHANNEL_ALARM = "punch_alarm"
        const val CHANNEL_CAPTURE = "punch_capture"
        const val CHANNEL_REMIND = "punch_remind"
        const val CHANNEL_MIRROR = "punch_mirror"

        private const val MIRROR_NOTIFICATION_ID = 20_010

        const val ALARM_NOTIFICATION_ID = 20_002

        private const val STATUS_NOTIFICATION_ID = 20_001
        private const val REQUEST_OPEN_ALARM = 20_003
        private const val REQUEST_OPEN_MAIN_FROM_STATUS = 20_004
        private const val PRE_REMINDER_NOTIFICATION_ID = 20_005
        private const val CALIBRATION_NOTIFICATION_ID = 20_006
        private const val REQUEST_STOP_ALARM = 20_007
        private const val SERVICE_START_FAILURE_NOTIFICATION_ID = 20_011
        private const val REQUEST_OPEN_ALARM_FAILURE = 20_012
        private val FORMATTER = DateTimeFormatter.ofPattern("HH:mm")

        fun createChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                return
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_STATUS,
                    context.getString(R.string.app_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALARM,
                    "刷卡闹铃",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_CAPTURE,
                    "刷卡识别",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_REMIND,
                    "刷卡提前提醒",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    enableVibration(true)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                }
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_MIRROR,
                    "手环同步提醒",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    // 手机端静音:闹铃已由 AlarmService 大声播放,此渠道只为被转发到手环。
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                }
            )
        }

        fun mainActivityPendingIntent(context: Context, requestCode: Int): PendingIntent {
            return PendingIntent.getActivity(
                context,
                requestCode,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                AlarmScheduler.pendingIntentFlags()
            )
        }
    }
}
