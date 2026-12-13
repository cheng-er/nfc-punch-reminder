package com.cheng.punchreminder.data

/** 不刷卡的原因。 */
enum class LeaveType {
    LEAVE,   // 休假
    OTHER;   // 其他

    fun label(): String = when (this) {
        LEAVE -> "休假"
        OTHER -> "其他"
    }

    companion object {
        fun fromName(value: String?): LeaveType = entries.firstOrNull { it.name == value } ?: LEAVE
    }
}
