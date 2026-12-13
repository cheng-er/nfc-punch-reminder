package com.cheng.punchreminder.ui

import com.cheng.punchreminder.alarm.ScheduleResult
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.data.Punch
import java.time.LocalDate

sealed interface DeletedItem {
    data class Leave(val period: LeavePeriod) : DeletedItem
    data class PunchEntry(val date: LocalDate, val punch: Punch) : DeletedItem
}

class UserFeedback {
    private var sequence = 0L
    private var deletedItem: DeletedItem? = null
    var message: UserMessage? = null
        private set

    fun post(text: String, isError: Boolean = false, deleted: DeletedItem? = null): UserMessage {
        deletedItem = deleted
        return UserMessage(++sequence, text, isError, if (deleted != null) "撤销" else null).also { message = it }
    }

    fun shown(id: Long) {
        if (message?.id == id) {
            message = null
            deletedItem = null
        }
    }

    fun takeAction(id: Long): DeletedItem? {
        if (message?.id != id) return null
        val result = deletedItem
        shown(id)
        return result
    }
}

data class ScheduleNotice(val text: String, val isError: Boolean)

object ScheduleFeedback {
    const val EXACT_PERMISSION_ISSUE = "缺少精确闹钟权限，提醒可能不准时"
    fun notification(result: ScheduleResult, successMessage: String? = null): ScheduleNotice? {
        val problem = issue(result)
        return if (problem != null) ScheduleNotice(problem, isError = true)
            else successMessage?.let { ScheduleNotice(it, isError = false) }
    }

    fun issue(result: ScheduleResult): String? = when (result) {
        ScheduleResult.Scheduled, is ScheduleResult.Skipped -> null
        else -> scheduleMessage(result)
    }

    fun issueOnRefresh(current: String?, canScheduleExactAlarms: Boolean): String? = when {
        !canScheduleExactAlarms -> EXACT_PERMISSION_ISSUE
        current == EXACT_PERMISSION_ISSUE -> null
        else -> current
    }

    private fun scheduleMessage(result: ScheduleResult): String = when (result) {
        ScheduleResult.Scheduled -> "闹钟已排程"
        is ScheduleResult.Skipped -> "已跳过: ${result.reason}"
        is ScheduleResult.Partial -> result.failures.joinToString(prefix = "部分排程失败: ", separator = "；") { scheduleMessage(it) }
        is ScheduleResult.PermissionMissing -> "缺少权限: ${result.permission}"
        is ScheduleResult.Failed -> result.reason
    }
}

fun restoreDeletedItem(item: DeletedItem, prefs: Prefs, editor: PunchEditor): Boolean = synchronized(prefs.dataLock) {
    when (item) {
        is DeletedItem.PunchEntry -> editor.restore(item.date, item.punch)
        is DeletedItem.Leave -> {
            val leaves = prefs.getLeaves()
            if (leaves.any { it.id == item.period.id }) false else {
                prefs.saveLeaves((leaves + item.period).sortedWith(compareBy<LeavePeriod> { it.start }.thenBy { it.end }))
                true
            }
        }
    }
}
