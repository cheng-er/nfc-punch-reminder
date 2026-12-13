package com.cheng.punchreminder.data

data class CalibrationCapture(
    val activeUntilMillis: Long,
    val detectedPackage: String,
    val detectedAtMillis: Long
) {
    fun isActive(nowMillis: Long): Boolean = activeUntilMillis > nowMillis

    companion object {
        fun inactive(): CalibrationCapture {
            return CalibrationCapture(
                activeUntilMillis = 0L,
                detectedPackage = "",
                detectedAtMillis = 0L
            )
        }
    }
}
