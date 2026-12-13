package com.cheng.punchreminder.widget

import com.cheng.punchreminder.alarm.JudgeClock
import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.ui.classifyToday
import java.time.Clock

/**
 * 组件发布的串行通道:整段"读最新数据 → 算卡面 → 发布"在一把进程级的组件专用锁里同步执行,
 * 因此每次发布都基于拿到锁那一刻的最新数据,旧的读取不可能在新的发布之后才发出去。
 *
 * 锁顺序只能是"组件锁 → 数据锁"([Prefs.dataLock] 只在 [read] 内部短暂持有)。
 * 这把锁**不能**复用 `Prefs.dataLock`;调用方也不能在持有 `dataLock` 时进入本通道,否则会死锁。
 */
internal object WidgetPublishChannel {
    private val lock = Any()

    fun <T> publish(read: () -> T, publish: (T) -> Unit) {
        synchronized(lock) {
            publish(read())
        }
    }
}

/** 从存储读出当前应显示的卡面(会先做一次只前进的翻天)。纯数据逻辑,不碰 Android 组件 API。 */
internal object WidgetFaceReader {
    fun current(prefs: Prefs, clock: Clock): PunchWidgetFace = synchronized(prefs.dataLock) {
        val fixed = JudgeClock.sample(clock)
        PunchRecorder(prefs, fixed).ensureStateFresh()
        val nowMillis = fixed.millis()
        val today = JudgeClock.businessDate(fixed)
        val state = prefs.getState()
        return PunchWidgetFace.of(
            todayKind = classifyToday(today, prefs.getSettings(), prefs.getLeaves()),
            morningPunched = state.morningPunched,
            eveningPunched = state.eveningPunched,
            capturing = PunchWidgetFace.isCapturing(nowMillis, prefs.getWidgetCaptureArmedUntil())
        )
    }
}
