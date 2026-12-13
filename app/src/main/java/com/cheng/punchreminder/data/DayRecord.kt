package com.cheng.punchreminder.data

import java.time.LocalDate

/** 某一天的刷卡记录(用于历史/日程表展示)。 */
data class DayRecord(
    val date: LocalDate,
    val morningPunchTimes: List<Long>,
    val eveningPunchTimes: List<Long>,
    val otherPunchTimes: List<Long> = emptyList()
) {
    val morningPunched: Boolean get() = morningPunchTimes.isNotEmpty()
    val morningPunchTime: Long get() = morningPunchTimes.minOrNull() ?: 0L
    val eveningPunched: Boolean get() = eveningPunchTimes.isNotEmpty()
    val eveningPunchTime: Long get() = eveningPunchTimes.maxOrNull() ?: 0L
    val hasAny: Boolean get() = morningPunched || eveningPunched || otherPunchTimes.isNotEmpty()

    val isComplete: Boolean get() = morningPunched && eveningPunched

    fun allPunches(): List<Punch> {
        return buildList {
            morningPunchTimes.forEach { add(Punch(timeMillis = it, bucket = PunchBucket.MORNING)) }
            otherPunchTimes.forEach { add(Punch(timeMillis = it, bucket = PunchBucket.OTHER)) }
            eveningPunchTimes.forEach { add(Punch(timeMillis = it, bucket = PunchBucket.EVENING)) }
        }.sortedBy { it.timeMillis }
    }

    companion object {
        fun from(state: PunchState): DayRecord = DayRecord(
            date = state.stateDate,
            morningPunchTimes = state.morningPunchTimes,
            eveningPunchTimes = state.eveningPunchTimes,
            otherPunchTimes = state.otherPunchTimes
        )
    }
}
