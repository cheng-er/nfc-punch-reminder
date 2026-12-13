package com.cheng.punchreminder.accessibility

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityPackageRefreshSourceTest {
    @Test
    fun serviceRefreshesAndReleasesWalletPackagePreferenceListener() {
        val source = serviceSource().readText()

        assertTrue(source.contains("registerOnSharedPreferenceChangeListener(packageChangeListener)"))
        assertTrue(source.contains("unregisterOnSharedPreferenceChangeListener(packageChangeListener)"))
        assertTrue(source.contains("WALLET_PACKAGE_PREF_KEY"))
        assertTrue(source.contains("restrictToWalletPackage()"))
    }

    private fun serviceSource(): File {
        val relative = "src/main/java/com/cheng/punchreminder/accessibility/CardAccessibilityService.kt"
        return listOf(File(relative), File("app/$relative"))
            .firstOrNull { it.isFile }
            ?: error("CardAccessibilityService.kt not found")
    }
}
