package com.cheng.punchreminder.widget

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** v0.6.1 起组件改为"工卡印章";本测试断言新结构(有意替换 v0.5.4 的双圆点 + "点我抓包"设计)。 */
class WidgetLayoutTest {
    private val root: Element by lazy { parse(projectFile("src/main/res/layout/widget_punch.xml")) }
    private val strings: Map<String, String> by lazy {
        val res = parse(projectFile("src/main/res/values/strings.xml"))
        val nodes = res.getElementsByTagName("string")
        (0 until nodes.length).map { nodes.item(it) as Element }
            .associate { it.getAttribute("name") to it.textContent }
    }

    @Test
    fun layoutHasAllKeyViews() {
        val ids = elements().mapNotNull { it.androidAttr("id").takeIf(String::isNotEmpty) }
            .map { it.removePrefix("@+id/") }.toSet()

        val expected = setOf(
            "widget_root", "widget_hole", "widget_stamp_area", "widget_stamps",
            "widget_stamp_morning_off", "widget_stamp_morning_on", "widget_stamp_morning_capturing",
            "widget_stamp_evening_off", "widget_stamp_evening_on", "widget_stamp_evening_capturing",
            "widget_stamp_rest", "widget_stamp_leave",
            "widget_hint_dot", "widget_hint", "widget_hint_brand", "widget_hint_leave"
        )
        assertTrue("missing: ${expected - ids}", ids.containsAll(expected))
        assertEquals("@+id/widget_root", root.androidAttr("id"))
    }

    @Test
    fun noTextIsSmallerThanTenSp() {
        val sizes = elements().filter { it.tagName == "TextView" }.map { it.androidAttr("textSize") }

        assertTrue(sizes.isNotEmpty())
        sizes.forEach { size ->
            assertTrue("textSize must be in sp: $size", size.endsWith("sp"))
            assertTrue("textSize < 10sp: $size", size.removeSuffix("sp").toFloat() >= 10f)
        }
        listOf("widget_hint", "widget_hint_brand", "widget_hint_leave").forEach { id ->
            assertEquals("10sp", byId(id).androidAttr("textSize"))
        }
    }

    @Test
    fun layoutNoLongerMentionsPacketCapture() {
        assertFalse(projectFile("src/main/res/layout/widget_punch.xml").readText().contains("抓包"))
        elements().map { it.androidAttr("text") }.filter { it.isNotEmpty() }.forEach { text ->
            assertFalse(resolve(text).contains("抓包"))
        }
    }

    @Test
    fun stampedViewsHaveFixedTiltAndUnstampedAreUpright() {
        assertEquals("-12", byId("widget_stamp_morning_on").androidAttr("rotation"))
        assertEquals("9", byId("widget_stamp_evening_on").androidAttr("rotation"))
        assertEquals("-8", byId("widget_stamp_rest").androidAttr("rotation"))
        assertEquals("-8", byId("widget_stamp_leave").androidAttr("rotation"))
        assertEquals("", byId("widget_stamp_morning_off").androidAttr("rotation"))
        assertEquals("", byId("widget_stamp_evening_off").androidAttr("rotation"))
        assertEquals("", byId("widget_stamp_morning_capturing").androidAttr("rotation"))
        assertEquals("", byId("widget_stamp_evening_capturing").androidAttr("rotation"))
    }

    @Test
    fun stampsUseSystemSerifFontAndExpectedText() {
        listOf(
            "widget_stamp_morning_off" to "上", "widget_stamp_morning_on" to "上",
            "widget_stamp_evening_off" to "下", "widget_stamp_evening_on" to "下",
            "widget_stamp_morning_capturing" to "上", "widget_stamp_evening_capturing" to "下",
            "widget_stamp_rest" to "休", "widget_stamp_leave" to "假"
        ).forEach { (id, text) ->
            assertEquals("serif", byId(id).androidAttr("fontFamily"))
            assertEquals(text, resolve(byId(id).androidAttr("text")))
        }
    }

    @Test
    fun defaultPreviewShowsBothUnstampedAndTapHint() {
        listOf("widget_stamp_morning_on", "widget_stamp_evening_on", "widget_stamp_rest", "widget_stamp_leave",
            "widget_stamp_morning_capturing", "widget_stamp_evening_capturing",
            "widget_hint_dot", "widget_hint_brand", "widget_hint_leave").forEach { id ->
            assertEquals("$id should be hidden by default", "gone", byId(id).androidAttr("visibility"))
        }
        listOf("widget_stamp_morning_off", "widget_stamp_evening_off", "widget_hint").forEach { id ->
            assertTrue("$id should be visible by default", byId(id).androidAttr("visibility") in setOf("", "visible"))
        }
        assertEquals(PunchWidgetFace.HINT_TAP, resolve(byId("widget_hint").androidAttr("text")))
    }

    @Test
    fun stampAreaWrapsVisibleStampsWithFiveDpHintGap() {
        assertEquals("wrap_content", byId("widget_stamp_area").androidAttr("layout_height"))
        assertEquals("wrap_content", byId("widget_stamps").androidAttr("layout_height"))
        listOf("widget_stamp_morning_off", "widget_stamp_morning_on", "widget_stamp_morning_capturing",
            "widget_stamp_evening_off", "widget_stamp_evening_on", "widget_stamp_evening_capturing").forEach { id ->
            assertEquals("25dp", byId(id).androidAttr("layout_height"))
            assertEquals("25dp", byId(id).androidAttr("layout_width"))
        }
        listOf("widget_stamp_rest", "widget_stamp_leave").forEach { id ->
            assertEquals("30dp", byId(id).androidAttr("layout_height"))
            assertEquals("30dp", byId(id).androidAttr("layout_width"))
        }
        assertEquals("5dp", byId("widget_hint_row").androidAttr("layout_marginTop"))
        // 印章区与提示行是同一列里的相邻兄弟,中间没有别的视图。
        val area = byId("widget_stamp_area")
        var next = area.nextSibling
        while (next != null && next !is Element) next = next.nextSibling
        assertEquals(byId("widget_hint_row"), next)
    }

    @Test
    fun capturingUnstampedViewsUseBrandDashedRing() {
        listOf("widget_stamp_morning_capturing", "widget_stamp_evening_capturing").forEach { id ->
            assertEquals("@drawable/widget_stamp_off_capturing", byId(id).androidAttr("background"))
            assertEquals("@color/widget_brand", byId(id).androidAttr("textColor"))
        }
        listOf("widget_stamp_morning_off", "widget_stamp_evening_off").forEach { id ->
            assertEquals("@drawable/widget_stamp_off", byId(id).androidAttr("background"))
            assertEquals("@color/widget_faint", byId(id).androidAttr("textColor"))
        }
    }

    private fun elements(): List<Element> {
        val all = root.getElementsByTagName("*")
        return listOf(root) + (0 until all.length).map { all.item(it) as Element }
    }

    private fun byId(id: String): Element =
        elements().firstOrNull { it.androidAttr("id") == "@+id/$id" } ?: error("view $id not found")

    private fun resolve(text: String): String =
        if (text.startsWith("@string/")) strings.getValue(text.removePrefix("@string/")) else text

    private fun parse(file: File): Element = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
    }.newDocumentBuilder().parse(file).documentElement

    private fun projectFile(relative: String): File {
        return listOf(File(relative), File("app/$relative")).firstOrNull { it.isFile }
            ?: error("$relative not found")
    }

    private fun Element.androidAttr(name: String): String {
        return getAttributeNS("http://schemas.android.com/apk/res/android", name)
    }
}
