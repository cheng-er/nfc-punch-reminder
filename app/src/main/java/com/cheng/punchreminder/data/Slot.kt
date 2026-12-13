package com.cheng.punchreminder.data

enum class Slot {
    MORNING,
    EVENING;

    fun label(): String = when (this) {
        MORNING -> "上班"
        EVENING -> "下班"
    }

    fun toBucket(): PunchBucket = when (this) {
        MORNING -> PunchBucket.MORNING
        EVENING -> PunchBucket.EVENING
    }

    companion object {
        fun fromName(value: String?): Slot? = entries.firstOrNull { it.name == value }
    }
}
