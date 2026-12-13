package com.cheng.punchreminder.service

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class CaptureServiceManifestTest {
    @Test
    fun captureServiceIsRegisteredAsPrivateSpecialUseForegroundService() {
        val manifest = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
            .newDocumentBuilder()
            .parse(manifestFile())

        val services = manifest.getElementsByTagName("service")
        val service = (0 until services.length)
            .map { services.item(it) as Element }
            .firstOrNull { it.androidAttr("name") == ".service.CaptureService" }
            ?: error("CaptureService not found")

        assertEquals("false", service.androidAttr("exported"))
        assertEquals("specialUse", service.androidAttr("foregroundServiceType"))
        assertTrue(
            (0 until service.childNodes.length)
                .map { service.childNodes.item(it) }
                .filterIsInstance<Element>()
                .any {
                    it.tagName == "property" &&
                        it.androidAttr("name") == "android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" &&
                        it.androidAttr("value") == "punch_capture"
                }
        )
    }

    private fun manifestFile(): File {
        return listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        ).firstOrNull { it.isFile }
            ?: error("AndroidManifest.xml not found")
    }

    private fun Element.androidAttr(name: String): String {
        return getAttributeNS("http://schemas.android.com/apk/res/android", name)
    }
}
