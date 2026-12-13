package com.cheng.punchreminder.band

fun interface BandArmGateway {
    fun arm(nowMillis: Long): ArmResult
}
