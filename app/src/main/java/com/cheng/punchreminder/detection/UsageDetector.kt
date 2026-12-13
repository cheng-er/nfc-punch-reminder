package com.cheng.punchreminder.detection

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

class UsageDetector(private val context: Context) {
    private val appContext = context.applicationContext

    fun hasUsageAccess(): Boolean {
        val appOps = appContext.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                appContext.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                appContext.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun hasForegroundEvent(packageName: String, startMillis: Long, endMillis: Long): Boolean {
        return lastForegroundEventTime(packageName, startMillis, endMillis) != null
    }

    fun lastForegroundEventTime(packageName: String, startMillis: Long, endMillis: Long): Long? {
        return foregroundEventTimes(packageName, startMillis, endMillis).lastOrNull()
    }

    fun foregroundEventTimes(packageName: String, startMillis: Long, endMillis: Long): List<Long> {
        if (packageName.isBlank() || startMillis > endMillis) {
            return emptyList()
        }
        val times = mutableListOf<Long>()
        forEachEvent(startMillis, endMillis) { event ->
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && event.packageName == packageName) {
                times += event.timeStamp
            }
        }
        return times.distinct().sorted()
    }

    fun recentForegroundPackages(startMillis: Long, endMillis: Long): List<String> {
        if (startMillis > endMillis) {
            return emptyList()
        }
        val packages = linkedSetOf<String>()
        forEachEvent(startMillis, endMillis) { event ->
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                event.packageName
                    ?.takeUnless { it == appContext.packageName }
                    ?.let { packages += it }
            }
        }
        return packages.toList()
    }

    private inline fun forEachEvent(
        startMillis: Long,
        endMillis: Long,
        consume: (UsageEvents.Event) -> Unit
    ) {
        val usageStatsManager = appContext.getSystemService(UsageStatsManager::class.java)
        val events = try {
            usageStatsManager.queryEvents(startMillis, endMillis)
        } catch (_: SecurityException) {
            return
        }
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            consume(event)
        }
    }
}
