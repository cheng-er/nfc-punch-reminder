package com.cheng.punchreminder.permissions

import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchManagementTest {
    @Test
    fun triesHonorThenHuaweiStartupManagerThenFallsBackToAppDetails() {
        assertEquals(
            listOf(
                LaunchManagementTarget.Component(
                    "com.hihonor.systemmanager",
                    "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                ),
                LaunchManagementTarget.Component(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                ),
                LaunchManagementTarget.AppDetails("com.cheng.punchreminder")
            ),
            LaunchManagement.targets("com.cheng.punchreminder")
        )
    }

    @Test
    fun fallbackUsesTheGivenAppPackage() {
        assertEquals(
            LaunchManagementTarget.AppDetails("com.example.other"),
            LaunchManagement.targets("com.example.other").last()
        )
    }
}
