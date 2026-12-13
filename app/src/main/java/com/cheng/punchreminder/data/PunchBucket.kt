package com.cheng.punchreminder.data

enum class PunchBucket {
    MORNING,
    EVENING,
    OTHER;

    fun label(): String = when (this) {
        MORNING -> "上班"
        EVENING -> "下班"
        OTHER -> "其他"
    }

    fun slotOrNull(): Slot? = when (this) {
        MORNING -> Slot.MORNING
        EVENING -> Slot.EVENING
        OTHER -> null
    }
}

data class Punch(
    val timeMillis: Long,
    val bucket: PunchBucket
)
