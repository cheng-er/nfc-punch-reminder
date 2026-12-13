package com.cheng.punchreminder.data

data class PunchSettings(
    val walletPackage: String,
    val morningDeadlineMin: Int,
    val eveningDeadlineMin: Int,
    val workdays: Set<Int>,
    val alarmStrong: Boolean,
    val morningPreNotifyMin: Int,
    val eveningPreNotifyMin: Int
) {
    companion object {
        const val DEFAULT_WALLET_PACKAGE = "com.hihonor.wallet"

        fun default(): PunchSettings {
            return PunchSettings(
                walletPackage = DEFAULT_WALLET_PACKAGE,
                morningDeadlineMin = 8 * 60 + 30,
                eveningDeadlineMin = 18 * 60 + 30,
                workdays = setOf(1, 2, 3, 4, 5, 6, 7),
                alarmStrong = true,
                morningPreNotifyMin = 5,
                eveningPreNotifyMin = 0
            )
        }
    }
}
