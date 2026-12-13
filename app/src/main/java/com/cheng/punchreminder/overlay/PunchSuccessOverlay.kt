package com.cheng.punchreminder.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 刷卡识别成功时,在所有应用上层弹出一个短暂的"刷卡成功"浮层。
 * 需要"显示在其他应用上层"(SYSTEM_ALERT_WINDOW)权限;未授权则返回 false,调用方回退到通知。
 */
object PunchSuccessOverlay {
    private const val SHOW_DURATION_MILLIS = 2500L
    private const val FADE_MILLIS = 200L

    fun show(context: Context, title: String, subtitle: String): Boolean {
        if (!Settings.canDrawOverlays(context)) return false
        val appContext = context.applicationContext
        val windowManager = appContext.getSystemService(WindowManager::class.java) ?: return false
        val density = appContext.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val iconView = View(appContext).apply {
            background = SuccessCheckDrawable(strokeWidth = dp(2).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                marginEnd = dp(14)
            }
        }
        val titleView = TextView(appContext).apply {
            text = title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.DEFAULT_BOLD
        }
        val subtitleView = TextView(appContext).apply {
            text = subtitle
            setTextColor(Color.parseColor("#E6FFFFFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        val texts = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            addView(titleView)
            addView(subtitleView)
        }
        val container = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(22), dp(14))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#F21F7A4D"))
            }
            addView(iconView)
            addView(texts)
            alpha = 0f
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(120)
        }

        return try {
            windowManager.addView(container, params)
            container.animate().alpha(1f).setDuration(FADE_MILLIS).start()
            val handler = Handler(Looper.getMainLooper())
            // 总时长仍为 2.5 秒:最后 200ms 淡出,到点无论动画是否完成都移除。
            handler.postDelayed({
                container.animate().alpha(0f).setDuration(FADE_MILLIS).start()
            }, SHOW_DURATION_MILLIS - FADE_MILLIS)
            handler.postDelayed({
                try {
                    windowManager.removeView(container)
                } catch (_: Exception) {
                    // 已被移除,忽略。
                }
            }, SHOW_DURATION_MILLIS)
            true
        } catch (_: Exception) {
            false
        }
    }

    /** 白色圆圈 + 对勾,纯代码绘制,不依赖图片资源。 */
    private class SuccessCheckDrawable(private val strokeWidth: Float) : Drawable() {
        private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1F7A4D")
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val path = Path()

        override fun draw(canvas: Canvas) {
            val b = bounds
            val size = minOf(b.width(), b.height()).toFloat()
            val cx = b.exactCenterX()
            val cy = b.exactCenterY()
            canvas.drawCircle(cx, cy, size / 2f, circlePaint)
            checkPaint.strokeWidth = strokeWidth * 1.4f
            path.reset()
            path.moveTo(cx - size * 0.22f, cy + size * 0.01f)
            path.lineTo(cx - size * 0.06f, cy + size * 0.17f)
            path.lineTo(cx + size * 0.24f, cy - size * 0.15f)
            canvas.drawPath(path, checkPaint)
        }

        override fun setAlpha(alpha: Int) {
            circlePaint.alpha = alpha
            checkPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            circlePaint.colorFilter = colorFilter
            checkPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
