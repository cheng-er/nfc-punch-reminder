package com.cheng.punchreminder.alarm

import android.content.Context
import com.cheng.punchreminder.data.Slot

object AlarmTestAction {
    val slot: Slot = Slot.MORNING
    const val message: String = "测试闹铃已启动"

    /** 测试闹铃必须响:跳过开播前复核(已刷 / 休息日 / 休假都照响)。 */
    const val force: Boolean = true

    fun start(context: Context) {
        AlarmNotifier(context).startAlarm(slot, force = force)
    }
}
