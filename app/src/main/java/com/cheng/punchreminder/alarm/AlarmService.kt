package com.cheng.punchreminder.alarm

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.content.ContextCompat
import com.cheng.punchreminder.data.DiagnosticLog
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.widget.PunchWidget
import java.time.Clock
import java.time.LocalDate

/**
 * 前台服务,专门负责"响铃"。
 *
 * 把响铃从 AlarmActivity 里抽出来的原因:在 Android 10+/荣耀 MagicOS 上,
 * 从后台广播直接拉起 Activity 会被拦截,Android 14 的全屏通知又默认不授予普通应用;
 * 一旦 Activity 起不来,绑在 onCreate 里的响铃就永远不会执行,只剩一条没声音的通知。
 *
 * 改为:广播到点 -> 启动本前台服务播放声音 + 发带全屏 intent 的通知;
 * AlarmActivity 只负责展示与"停止"。即使 Activity 没弹出,声音和通知动作按钮也都在。
 */
class AlarmService : Service() {
    private val player by lazy { AlarmPlayer(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var mirrorSlot: Slot? = null

    // 响铃期间周期性重发"手环镜像通知":每次重发都会被小米运动健康转发,手环随之再震一次,
    // 直到闹铃被停止。只在未刷卡响铃时存在(AlarmService 仅由未刷判定拉起)。
    private val mirrorRunnable = object : Runnable {
        override fun run() {
            val slot = mirrorSlot ?: return
            AlarmNotifier(this@AlarmService).showAlarmMirror(slot)
            handler.postDelayed(this, MIRROR_REPOST_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val command = AlarmServiceCommand.from(
            action = intent?.action,
            slotName = intent?.getStringExtra(AlarmScheduler.EXTRA_SLOT),
            hasIntent = intent != null,
            force = intent?.getBooleanExtra(EXTRA_FORCE, false) ?: false,
            businessEpochDay = intent
                ?.takeIf { it.hasExtra(EXTRA_BUSINESS_DATE) }
                ?.getLongExtra(EXTRA_BUSINESS_DATE, 0L)
        )
        when (command) {
            AlarmServiceCommand.Stop -> {
                DiagnosticLog(this).append("alarm", "停止响铃")
                stopEverything()
            }

            AlarmServiceCommand.Ignore -> {
                DiagnosticLog(this).append("alarm", "忽略无效 START")
                discardStart(startId)
            }

            is AlarmServiceCommand.Start -> {
                // 开播前复核(V61-R2-1):补响判定与本 START 之间可能已经刷卡并 STOP,
                // 按当前存储再判一次;测试闹铃(force)不复核。
                val check = AlarmStartGuard.recheck(
                    slot = command.slot,
                    force = command.force,
                    prefs = SharedPrefs(this),
                    clock = Clock.systemDefaultZone(),
                    businessDate = command.businessDate
                )
                DiagnosticLog(this).append(
                    "alarm",
                    "START ${command.slot.label()} force=${command.force} → " +
                        if (check.ring) "响铃" else "复核不响"
                )
                if (check.ring) startAlarm(command.slot) else discardStart(startId)
                // W1:复核里真的翻天了就刷新组件。放在 startAlarm / discardStart 之后:两者都先兑现
                // startForeground,刷新(可能等组件锁 / 慢 Binder)不挤占 startForegroundService 的时限;
                // recheck 已返回、数据锁已释放,符合"组件锁 -> 数据锁"。服务可能已 stopSelf,用 applicationContext。
                if (check.rolledOver) PunchWidget.refresh(applicationContext)
            }
        }

        return START_NOT_STICKY
    }

    private val isRinging: Boolean get() = mirrorSlot != null

    /**
     * 不响铃的 START(复核不通过 / 无效命令)的收尾。
     *
     * 本服务一律经 startForegroundService 拉起:系统要求随后必须 startForeground,
     * 否则到时 ANR;在此之前就停止服务,系统(Android 9+ ActiveServices.bringDownServiceLocked)
     * 同样会以 "did not then call Service.startForeground()" 让进程崩溃。
     * 因此未在响时先用静默通知 startForeground,再立即移除前台并按 startId 停止。
     * 已在前台响铃时系统不再要求 startForeground,保持现有铃声,不 stopSelf。
     */
    private fun discardStart(startId: Int) {
        when (AlarmStartGuard.onRejected(isRinging)) {
            RejectedStart.KEEP_CURRENT_ALARM -> Unit
            RejectedStart.PROMOTE_THEN_STOP -> {
                try {
                    promoteToForeground(AlarmNotifier(this).buildDiscardedStartNotification())
                } catch (_: IllegalStateException) {
                    // 只可能是非 startForegroundService 拉起(无前台义务)且处于后台时被拒,
                    // 例如 ForegroundServiceStartNotAllowedException;此时直接停止即可。
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
    }

    private fun startAlarm(slot: Slot) {
        promoteToForeground(AlarmNotifier(this).buildAlarmNotification(slot))

        // 响铃到最长时长自动停止时,顺带停掉前台服务,避免服务与常驻通知滞留。
        player.start(SharedPrefs(this).getSettings().alarmStrong) { stopEverything() }

        // 手环镜像:立即发一条,并周期重发直至停止。
        mirrorSlot = slot
        handler.removeCallbacks(mirrorRunnable)
        handler.post(mirrorRunnable)
    }

    private fun promoteToForeground(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                AlarmNotifier.ALARM_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(AlarmNotifier.ALARM_NOTIFICATION_ID, notification)
        }
    }

    private fun stopEverything() {
        mirrorSlot = null
        handler.removeCallbacks(mirrorRunnable)
        AlarmNotifier(this).cancelAlarmMirror()
        player.stop()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        mirrorSlot = null
        handler.removeCallbacks(mirrorRunnable)
        player.stop()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.cheng.punchreminder.action.STOP_ALARM"
        const val MIRROR_REPOST_INTERVAL_MS = 30_000L

        /** 为 true 时跳过开播前复核;只有测试闹铃(AlarmTestAction)传 true。 */
        const val EXTRA_FORCE = "com.cheng.punchreminder.extra.FORCE_ALARM"

        /** 发出 START 判定那一刻的业务日(epochDay);复核时与当前业务日不一致则不响。 */
        const val EXTRA_BUSINESS_DATE = "com.cheng.punchreminder.extra.BUSINESS_DATE"

        fun start(context: Context, slot: Slot, force: Boolean = false, businessDate: LocalDate? = null) {
            val intent = Intent(context, AlarmService::class.java)
                .putExtra(AlarmScheduler.EXTRA_SLOT, slot.name)
                .putExtra(EXTRA_FORCE, force)
            if (businessDate != null) {
                intent.putExtra(EXTRA_BUSINESS_DATE, businessDate.toEpochDay())
            }
            // 后台启动前台服务可能被系统拒绝(ForegroundServiceStartNotAllowedException 等);
            // 启动失败时降级为"高优先级 + 全屏 intent"通知,让到点提醒不至于完全无声。
            startForegroundServiceOrNotify(
                start = { ContextCompat.startForegroundService(context, intent) },
                onFailure = { error ->
                    DiagnosticLog(context).append(
                        "alarm", "启动前台服务失败（${error.javaClass.simpleName}）：${error.message}"
                    )
                    AlarmNotifier(context).showServiceStartFailure()
                }
            )
        }

        /** 可注入的启动封装:单测用假启动函数覆盖"启动抛异常 → 不崩溃且走兜底回调"。 */
        internal fun startForegroundServiceOrNotify(start: () -> Unit, onFailure: (Exception) -> Unit) {
            try {
                start()
            } catch (error: Exception) {
                onFailure(error)
            }
        }

        fun stop(context: Context) {
            try {
                context.startService(
                    Intent(context, AlarmService::class.java).setAction(ACTION_STOP)
                )
            } catch (_: Exception) {
                // 服务可能已停止,或处于后台启动限制下;忽略即可。
            }
        }
    }
}
