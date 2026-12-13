package com.cheng.punchreminder.alarm

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmPlayerSourceTest {
    @Test
    fun playbackKeepsCpuAwakeWhileAlarmIsRunning() {
        val source = alarmPlayerSource().readText()

        assertTrue(source.contains("PowerManager.PARTIAL_WAKE_LOCK"))
        assertTrue(source.contains("player.setWakeMode"))
    }

    @Test
    fun bundledAlarmSoundIsTheFinalPlaybackFallback() {
        val source = alarmPlayerSource().readText()
        val sound = bundledAlarmSound()

        assertTrue(source.contains("R.raw.punch_alarm"))
        assertTrue(source.contains("ContentResolver.SCHEME_ANDROID_RESOURCE"))
        assertTrue(sound.length() > WAV_HEADER_SIZE)
    }

    private fun alarmPlayerSource(): File {
        return projectFile("src/main/java/com/cheng/punchreminder/alarm/AlarmPlayer.kt")
    }

    private fun bundledAlarmSound(): File {
        return projectFile("src/main/res/raw/punch_alarm.wav")
    }

    private fun projectFile(relativePath: String): File {
        return listOf(File(relativePath), File("app/$relativePath"))
            .firstOrNull { it.isFile }
            ?: error("$relativePath not found")
    }

    private companion object {
        const val WAV_HEADER_SIZE = 44L
    }
}
