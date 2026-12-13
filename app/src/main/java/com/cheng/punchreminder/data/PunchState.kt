package com.cheng.punchreminder.data

import java.time.LocalDate

data class PunchState(
    val stateDate: LocalDate,
    val morningPunchTimes: List<Long>,
    val eveningPunchTimes: List<Long>,
    val otherPunchTimes: List<Long> = emptyList()
) {
    val morningPunched: Boolean get() = morningPunchTimes.isNotEmpty()
    val morningPunchTime: Long get() = morningPunchTimes.minOrNull() ?: 0L
    val eveningPunched: Boolean get() = eveningPunchTimes.isNotEmpty()
    val eveningPunchTime: Long get() = eveningPunchTimes.maxOrNull() ?: 0L

    companion object {
        fun empty(date: LocalDate): PunchState {
            return PunchState(
                stateDate = date,
                morningPunchTimes = emptyList(),
                eveningPunchTimes = emptyList(),
                otherPunchTimes = emptyList()
            )
        }
    }
}
