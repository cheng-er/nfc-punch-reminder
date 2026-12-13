package com.cheng.punchreminder.permissions

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** "后台运行"引导的跳转目标:先试荣耀 / 华为的启动管理页,都不行就退到本应用详情页。 */
sealed interface LaunchManagementTarget {
    data class Component(val packageName: String, val className: String) : LaunchManagementTarget
    data class AppDetails(val packageName: String) : LaunchManagementTarget
}

object LaunchManagement {
    /** 按顺序尝试的目标(纯函数)。两个启动管理页的路径待真机确认。 */
    fun targets(appPackageName: String): List<LaunchManagementTarget> = listOf(
        LaunchManagementTarget.Component(
            "com.hihonor.systemmanager",
            "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
        ),
        LaunchManagementTarget.Component(
            "com.huawei.systemmanager",
            "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
        ),
        LaunchManagementTarget.AppDetails(appPackageName)
    )

    fun LaunchManagementTarget.toIntent(): Intent = when (this) {
        is LaunchManagementTarget.Component ->
            Intent().setComponent(ComponentName(packageName, className))
        is LaunchManagementTarget.AppDetails ->
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    }
}
