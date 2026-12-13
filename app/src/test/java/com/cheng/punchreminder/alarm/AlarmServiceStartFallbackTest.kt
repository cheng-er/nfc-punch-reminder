package com.cheng.punchreminder.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class AlarmServiceStartFallbackTest {
    @Test
    fun startExceptionIsCaughtAndInvokesFallbackOnce() {
        var failures = 0
        var caught: Exception? = null

        AlarmService.startForegroundServiceOrNotify(
            start = { throw IllegalStateException("bg start restricted") },
            onFailure = { error ->
                failures++
                caught = error
            }
        )

        assertEquals(1, failures)
        assertEquals("bg start restricted", caught?.message)
    }

    @Test
    fun anyExceptionTypeIsCaughtIncludingForegroundServiceStartNotAllowedShape() {
        // ForegroundServiceStartNotAllowedException 需要 Android API;这里验证 catch 覆盖任意 Exception 子类。
        val thrown = object : Exception("simulated FGS-not-allowed") {}
        var caught: Exception? = null

        AlarmService.startForegroundServiceOrNotify(
            start = { throw thrown },
            onFailure = { caught = it }
        )

        assertEquals("simulated FGS-not-allowed", caught?.message)
    }

    @Test
    fun successfulStartDoesNotInvokeFallback() {
        var starts = 0

        AlarmService.startForegroundServiceOrNotify(
            start = { starts++ },
            onFailure = { fail("启动成功时不应回调兜底") }
        )

        assertEquals(1, starts)
    }
}
