package com.cheng.punchreminder.alarm

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class ExactAlarmPermissionManifestTest {
    @Test
    fun exactAlarmPermissionsAreScopedByAndroidVersion() {
        val manifest = manifest()
        val permissions = manifest.getElementsByTagName("uses-permission")
        val schedule = permissions.elements().first {
            it.androidAttr("name") == "android.permission.SCHEDULE_EXACT_ALARM"
        }
        val use = permissions.elements().first {
            it.androidAttr("name") == "android.permission.USE_EXACT_ALARM"
        }

        assertEquals("32", schedule.androidAttr("maxSdkVersion"))
        assertEquals("", use.androidAttr("maxSdkVersion"))
    }

    @Test
    fun permissionChangeReceiverIsPrivateAndListensForGrantChanges() {
        val receivers = manifest().getElementsByTagName("receiver")
        val receiver = receivers.elements().first {
            it.androidAttr("name") == ".alarm.ExactAlarmPermissionReceiver"
        }
        val actions = receiver.getElementsByTagName("action")
        val actionNames = actions.elements().map { it.androidAttr("name") }

        assertEquals("false", receiver.androidAttr("exported"))
        assertTrue(actionNames.contains("android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"))
    }

    private fun manifest() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
    }.newDocumentBuilder().parse(manifestFile())

    private fun manifestFile(): File {
        return listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml"))
            .firstOrNull { it.isFile }
            ?: error("AndroidManifest.xml not found")
    }

    private fun org.w3c.dom.NodeList.elements(): List<Element> {
        return (0 until length).map { item(it) as Element }
    }

    private fun Element.androidAttr(name: String): String {
        return getAttributeNS("http://schemas.android.com/apk/res/android", name)
    }
}
