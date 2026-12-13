package com.cheng.punchreminder.alarm

import com.cheng.punchreminder.data.Slot
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmTestActionTest {
    @Test
    fun testAlarmUsesMorningAlarmPath() {
        assertEquals(Slot.MORNING, AlarmTestAction.slot)
        assertEquals("测试闹铃已启动", AlarmTestAction.message)
    }

    @Test
    fun testAlarmIsForcedPastStartRecheck() {
        assertTrue(AlarmTestAction.force)
    }

    @Test
    fun businessAlarmPathsDoNotForceStart() {
        // 截止广播与补响不强制,必须经过开播前复核;且都带上判定时的业务日。
        for (path in listOf("DeadlineReceiver.kt", "MissedAlarmChecker.kt")) {
            val source = alarmSource(path)
            assertTrue(path, source.contains("startAlarm(slot, businessDate = "))
            assertFalse(path, source.contains("force"))
        }
        assertTrue(alarmSource("AlarmTestAction.kt").contains("startAlarm(slot, force = force)"))
    }

    private fun alarmSource(name: String): String {
        val relativePath = "src/main/java/com/cheng/punchreminder/alarm/$name"
        return listOf(File(relativePath), File("app/$relativePath"))
            .firstOrNull { it.isFile }
            ?.readText()
            ?: error("$relativePath not found")
    }
}
