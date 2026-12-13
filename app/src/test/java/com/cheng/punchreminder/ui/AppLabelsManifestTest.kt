package com.cheng.punchreminder.ui

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class AppLabelsManifestTest {
    @Test fun launcherQueriesEnableLabelsWithoutQueryAllPackages() {
        val file = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.isFile }
        val document = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(file)
        val queries = document.getElementsByTagName("queries")
        assertEquals(1, queries.length)
        val query = queries.item(0) as Element
        val ns = "http://schemas.android.com/apk/res/android"
        assertEquals("android.intent.action.MAIN", (query.getElementsByTagName("action").item(0) as Element).getAttributeNS(ns, "name"))
        assertEquals("android.intent.category.LAUNCHER", (query.getElementsByTagName("category").item(0) as Element).getAttributeNS(ns, "name"))
        val permissions = document.getElementsByTagName("uses-permission")
        for (index in 0 until permissions.length) {
            assertNotEquals("android.permission.QUERY_ALL_PACKAGES", (permissions.item(index) as Element).getAttributeNS(ns, "name"))
        }
    }
}
