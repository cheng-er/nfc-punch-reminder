package com.cheng.punchreminder.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.SharedPreferences
import android.view.accessibility.AccessibilityEvent
import com.cheng.punchreminder.alarm.AlarmNotifier
import com.cheng.punchreminder.alarm.AlarmScheduler
import com.cheng.punchreminder.data.DiagnosticLog
import com.cheng.punchreminder.data.PUNCH_PREFS_FILE_NAME
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.data.WALLET_PACKAGE_PREF_KEY
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.detection.SwipeDetectionResult
import com.cheng.punchreminder.overlay.PunchSuccessOverlay
import com.cheng.punchreminder.widget.PunchWidget
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class CardAccessibilityService : AccessibilityService() {
    private val prefs by lazy { SharedPrefs(this) }
    private val packagePrefs by lazy {
        applicationContext.getSharedPreferences(PUNCH_PREFS_FILE_NAME, Context.MODE_PRIVATE)
    }
    private val packageChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == WALLET_PACKAGE_PREF_KEY) {
            restrictToWalletPackage()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        packagePrefs.registerOnSharedPreferenceChangeListener(packageChangeListener)
        restrictToWalletPackage()
    }

    private fun restrictToWalletPackage() {
        val pkg = prefs.getSettings().walletPackage
        val info = serviceInfo ?: return
        info.packageNames = WalletPackageFilter.packageNames(pkg)
        serviceInfo = info
    }

    override fun onDestroy() {
        packagePrefs.unregisterOnSharedPreferenceChangeListener(packageChangeListener)
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }

        val settings = prefs.getSettings()
        val packageName = event.packageName?.toString().orEmpty()
        if (packageName.isNotBlank()) {
            captureCalibrationPackageIfNeeded(packageName)
        }
        if (settings.walletPackage.isBlank() || packageName != settings.walletPackage) {
            return
        }
        if (!isActivityWindow(event)) {
            return
        }

        val clock = Clock.systemDefaultZone()
        val now = clock.millis()
        // 翻天与识别共用锁内固定处理时刻;无论识别是否成功,翻天信号都由入口在锁外处理。
        val result = WalletEventEntry.handle(PunchRecorder(prefs, clock), now)
        if (result.rolledOver) PunchWidget.refresh(this)
        val slot = result.bucket ?: return
        DiagnosticLog(this).append("a11y", "命中钱包前台事件，记${slot.label()}卡")
        // 已记上:armed 已清,排好的兜底闹钟也无须再到点触发。
        AlarmScheduler(this, prefs).cancelWidgetCaptureCheck()
        // 若正处于响铃(如 8:25 未刷响铃后去刷),记录成功即自动停铃;未响铃时是安全 no-op。
        AlarmNotifier(this).cancelAlarm()
        PunchWidget.refresh(this)

        val shown = PunchSuccessOverlay.show(
            context = this,
            title = "${slot.label()}卡已记录",
            subtitle = TIME_FORMATTER.format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()))
        )
        if (!shown) {
            AlarmNotifier(this).showPunched(slot, now)
        }
    }

    override fun onInterrupt() = Unit

    private fun isActivityWindow(event: AccessibilityEvent): Boolean {
        val className = event.className?.toString().orEmpty()
        return className.contains("Activity", ignoreCase = true)
    }

    private fun captureCalibrationPackageIfNeeded(packageName: String) {
        val now = System.currentTimeMillis()
        val capture = prefs.getCalibrationCapture()
        if (!capture.isActive(now) || packageName == applicationContext.packageName) {
            return
        }
        if (capture.detectedPackage == packageName) {
            return
        }
        prefs.saveCalibrationPackage(packageName, now)
        AlarmNotifier(this).showCalibrationCaptured(packageName)
    }

    private companion object {
        val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

/** 钱包事件入口:翻天与识别在同一 dataLock 临界区、单次采样;返回翻天信号供服务在锁外刷新。 */
internal object WalletEventEntry {
    fun handle(recorder: PunchRecorder, nowMillis: Long): SwipeDetectionResult = recorder.detectSwipe(nowMillis)
}

internal object WalletPackageFilter {
    fun packageNames(packageName: String): Array<String>? {
        return if (packageName.isBlank()) null else arrayOf(packageName)
    }
}
