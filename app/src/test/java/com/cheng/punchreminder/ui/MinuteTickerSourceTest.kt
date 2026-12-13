package com.cheng.punchreminder.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Test

class MinuteTickerSourceTest {
    @Test fun tickerDoesNotReadSeparateLiveClocksForDisplayAndWait() {
        val source = File("src/main/java/com/cheng/punchreminder/ui/CommonComponents.kt").readText()
        val ticker = source.substringAfter("internal fun rememberMinuteTicker()")
            .substringBefore("/**")
        assertFalse("显示和等待必须复用一个 Instant", ticker.contains("System.currentTimeMillis()"))
        assertFalse("显示不能另读实时时钟", ticker.contains("LocalDateTime.now()"))
    }
}
