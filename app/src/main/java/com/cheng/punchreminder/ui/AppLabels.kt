package com.cheng.punchreminder.ui

import android.content.pm.PackageManager

object AppLabels {
    fun label(packageManager: PackageManager, packageName: String): String? =
        resolve(packageName) { name ->
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(name, 0)).toString()
        }

    internal fun resolve(packageName: String, lookup: (String) -> String?): String? {
        if (packageName.isBlank()) return null
        return try {
            lookup(packageName)?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }
}
