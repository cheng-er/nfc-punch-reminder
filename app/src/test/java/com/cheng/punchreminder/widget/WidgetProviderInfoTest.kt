package com.cheng.punchreminder.widget

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class WidgetProviderInfoTest {
    @Test
    fun punchWidgetIsDeclaredAsOneByOneCell() {
        val element = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
            .newDocumentBuilder()
            .parse(widgetInfoFile())
            .documentElement

        assertEquals("1", element.androidAttr("targetCellWidth"))
        assertEquals("1", element.androidAttr("targetCellHeight"))
        assertEquals("40dp", element.androidAttr("minWidth"))
        assertEquals("40dp", element.androidAttr("minHeight"))
        assertEquals("40dp", element.androidAttr("minResizeWidth"))
        assertEquals("40dp", element.androidAttr("minResizeHeight"))
        assertEquals("none", element.androidAttr("resizeMode"))
    }

    private fun widgetInfoFile(): File {
        return listOf(
            File("src/main/res/xml/punch_widget_info.xml"),
            File("app/src/main/res/xml/punch_widget_info.xml")
        ).firstOrNull { it.isFile }
            ?: error("punch_widget_info.xml not found")
    }

    private fun Element.androidAttr(name: String): String {
        return getAttributeNS("http://schemas.android.com/apk/res/android", name)
    }
}
