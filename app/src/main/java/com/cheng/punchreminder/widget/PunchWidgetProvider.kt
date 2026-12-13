package com.cheng.punchreminder.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import com.cheng.punchreminder.R
import com.cheng.punchreminder.alarm.AlarmScheduler
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.service.CaptureService
import java.time.Clock

class PunchWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        publish(context.applicationContext, manager, appWidgetIds)
    }

    companion object {
        const val ARM_MILLIS = 3 * 60 * 1000L

        /** 经 [WidgetPublishChannel] 串行发布同一张卡面到 [appWidgetIds]。调用方不得持有 dataLock。 */
        internal fun publish(appContext: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
            if (appWidgetIds.isEmpty()) return
            WidgetPublishChannel.publish(
                read = { WidgetFaceReader.current(SharedPrefs(appContext), Clock.systemDefaultZone()) },
                publish = { face ->
                    appWidgetIds.forEach { appWidgetId ->
                        val views = RemoteViews(appContext.packageName, R.layout.widget_punch).apply {
                            applyFace(face)
                            setOnClickPendingIntent(R.id.widget_root, capturePendingIntent(appContext))
                        }
                        manager.updateAppWidget(appWidgetId, views)
                    }
                }
            )
        }

        /** 只切换可见性、文字和背景资源;颜色与倾斜角度都写在布局 / 资源里,随深浅色解析。 */
        private fun RemoteViews.applyFace(face: PunchWidgetFace) {
            val pair = face.stamps as? PunchWidgetFace.Stamps.Pair
            setViewVisibility(R.id.widget_stamps, visibleIf(pair != null))
            val brandUnstamped = face.unstampedTone == PunchWidgetFace.UnstampedTone.BRAND
            setViewVisibility(R.id.widget_stamp_morning_on, visibleIf(pair?.morningStamped == true))
            setViewVisibility(R.id.widget_stamp_morning_off, visibleIf(pair?.morningStamped != true && !brandUnstamped))
            setViewVisibility(R.id.widget_stamp_morning_capturing, visibleIf(pair?.morningStamped != true && brandUnstamped))
            setViewVisibility(R.id.widget_stamp_evening_on, visibleIf(pair?.eveningStamped == true))
            setViewVisibility(R.id.widget_stamp_evening_off, visibleIf(pair?.eveningStamped != true && !brandUnstamped))
            setViewVisibility(R.id.widget_stamp_evening_capturing, visibleIf(pair?.eveningStamped != true && brandUnstamped))
            setViewVisibility(R.id.widget_stamp_rest, visibleIf(face.stamps == PunchWidgetFace.Stamps.Rest))
            setViewVisibility(R.id.widget_stamp_leave, visibleIf(face.stamps == PunchWidgetFace.Stamps.Leave))

            val hintIds = mapOf(
                PunchWidgetFace.HintTone.NEUTRAL to R.id.widget_hint,
                PunchWidgetFace.HintTone.BRAND to R.id.widget_hint_brand,
                PunchWidgetFace.HintTone.LEAVE to R.id.widget_hint_leave
            )
            hintIds.forEach { (tone, id) ->
                setViewVisibility(id, visibleIf(tone == face.hintTone))
                if (tone == face.hintTone) setTextViewText(id, face.hint)
            }
            setViewVisibility(R.id.widget_hint_dot, visibleIf(face.capturing))
            setInt(
                R.id.widget_root,
                "setBackgroundResource",
                if (face.capturing) R.drawable.widget_bg_capturing else R.drawable.widget_bg
            )
        }

        private fun visibleIf(visible: Boolean): Int = if (visible) View.VISIBLE else View.GONE

        private fun capturePendingIntent(context: Context): PendingIntent {
            return PendingIntent.getForegroundService(
                context,
                REQUEST_ARM_CAPTURE,
                CaptureService.intent(context),
                AlarmScheduler.pendingIntentFlags()
            )
        }

        private const val REQUEST_ARM_CAPTURE = 30_001
    }
}

object PunchWidget {
    /**
     * 同步刷新所有桌面组件:在组件专用锁([WidgetPublishChannel])里读最新数据、算卡面、发布。
     *
     * **锁顺序约束**:只能"组件锁 → 数据锁"。调用方**绝不能**在持有 `Prefs.dataLock`
     * (例如 `synchronized(prefs.dataLock) { ... }` 内部)时调用本方法,否则可能与另一个正在发布的线程互相等待而死锁。
     */
    fun refresh(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val ids = manager.getAppWidgetIds(ComponentName(appContext, PunchWidgetProvider::class.java))
        PunchWidgetProvider.publish(appContext, manager, ids)
    }
}
