package com.cheng.punchreminder.detection

import java.time.Clock

class CalibrationDetector(
    private val usageDetector: UsageDetector,
    private val clock: Clock = Clock.systemDefaultZone()
) {
    fun recentCandidates(windowMillis: Long): List<String> {
        val end = clock.millis()
        return usageDetector.recentForegroundPackages(end - windowMillis, end)
    }

    fun testPackage(packageName: String, windowMillis: Long): Boolean {
        val end = clock.millis()
        return usageDetector.hasForegroundEvent(packageName, end - windowMillis, end)
    }
}
