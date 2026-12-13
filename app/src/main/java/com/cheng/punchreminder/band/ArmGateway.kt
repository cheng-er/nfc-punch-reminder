package com.cheng.punchreminder.band

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import com.cheng.punchreminder.alarm.AlarmScheduler
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.service.CaptureService
import com.cheng.punchreminder.widget.PunchWidget
import com.cheng.punchreminder.widget.PunchWidgetProvider

class ArmGateway(
    private val context: Context,
    private val prefs: SharedPrefs
) : BandArmGateway {
    override fun arm(nowMillis: Long): ArmResult {
        return arm(nowMillis, startPollingService = true)
    }

    fun arm(nowMillis: Long, startPollingService: Boolean): ArmResult {
        val appContext = context.applicationContext
        val armedUntilMillis = nowMillis + PunchWidgetProvider.ARM_MILLIS

        prefs.setWidgetCaptureArmedUntil(armedUntilMillis)
        val scheduleResult = AlarmScheduler(appContext, prefs).scheduleWidgetCaptureCheck(armedUntilMillis)
        val result = ArmGatewayDecision.fromScheduleResult(armedUntilMillis, scheduleResult)
        if (result is ArmResult.Failed) {
            prefs.setWidgetCaptureArmedUntil(0L)
            PunchWidget.refresh(appContext)
            return result
        }

        if (startPollingService) {
            runCatching {
                ContextCompat.startForegroundService(
                    appContext,
                    CaptureService.pollExistingArmIntent(appContext)
                )
            }.onFailure { error ->
                Log.w(TAG, "Failed to start capture polling service after band arm", error)
            }
        }
        PunchWidget.refresh(appContext)
        return result
    }

    private companion object {
        const val TAG = "ArmGateway"
    }
}
