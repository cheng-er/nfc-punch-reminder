package com.cheng.punchreminder.accessibility

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WalletPackageFilterTest {
    @Test
    fun blankPackageListensWithoutAnOsPackageFilter() {
        assertNull(WalletPackageFilter.packageNames(""))
        assertNull(WalletPackageFilter.packageNames("   "))
    }

    @Test
    fun configuredPackageIsTheOnlyOsLevelFilter() {
        assertArrayEquals(
            arrayOf("com.hihonor.wallet"),
            WalletPackageFilter.packageNames("com.hihonor.wallet")
        )
    }
}
