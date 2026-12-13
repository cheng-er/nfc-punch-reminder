package com.cheng.punchreminder.alarm

import com.cheng.punchreminder.data.Slot
import java.time.LocalDate

sealed interface AlarmServiceCommand {
    /**
     * [force] 为 true 时跳过开播前复核(仅测试闹铃使用)。
     * [businessDate] 是发出判定那一刻的业务日;为 null(测试闹铃或旧 intent)时跳过日期检查。
     */
    data class Start(
        val slot: Slot,
        val force: Boolean = false,
        val businessDate: LocalDate? = null
    ) : AlarmServiceCommand
    data object Stop : AlarmServiceCommand
    data object Ignore : AlarmServiceCommand

    companion object {
        fun from(
            action: String?,
            slotName: String?,
            hasIntent: Boolean,
            force: Boolean = false,
            businessEpochDay: Long? = null
        ): AlarmServiceCommand {
            if (!hasIntent) {
                return Ignore
            }
            if (action == AlarmService.ACTION_STOP) {
                return Stop
            }
            val businessDate = businessEpochDay?.let(LocalDate::ofEpochDay)
            return Slot.fromName(slotName)?.let { Start(it, force, businessDate) } ?: Ignore
        }
    }
}
