package com.cheng.punchreminder.band

sealed interface ArmResult {
    data class Ok(val armedUntilMillis: Long) : ArmResult
    data class Failed(val msg: String) : ArmResult
}
