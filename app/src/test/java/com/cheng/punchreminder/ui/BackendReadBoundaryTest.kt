package com.cheng.punchreminder.ui

import com.cheng.punchreminder.data.isUiDataPreference
import org.junit.Assert.*
import org.junit.Test

class BackendReadBoundaryTest {
    @Test fun labelsHandleUnavailableInvisibleAndBlankPackages() {
        assertEquals("荣耀钱包", AppLabels.resolve("wallet") { "荣耀钱包" })
        assertNull(AppLabels.resolve("missing") { null })
        assertNull(AppLabels.resolve("invisible") { throw SecurityException("不可见") })
        assertNull(AppLabels.resolve("missing") { throw IllegalArgumentException("不存在") })
        assertNull(AppLabels.resolve("wallet") { "" })
        assertNull(AppLabels.resolve("") { error("空包名不能查询") })
    }

    @Test fun listenerFiltersOnlySettingsStateHistoryLeaveAndClear() {
        for (key in listOf("walletPackage", "morningDeadlineMin", "eveningDeadlineMin", "workdays",
            "alarmStrong", "morningPreNotifyMin", "eveningPreNotifyMin", "stateDate", "morningPunched",
            "morningPunchTime", "eveningPunched", "eveningPunchTime", "morningPunchTimes", "eveningPunchTimes",
            "otherPunchTimes", "history", "leaves")) assertTrue(key, isUiDataPreference(key))
        assertTrue(isUiDataPreference(null))
        for (key in listOf("widgetCaptureArmedUntil", "calibrationActiveUntil", "calibrationDetectedPackage",
            "calibrationDetectedAt", "scheduleSchemaVersion", "unknown")) assertFalse(key, isUiDataPreference(key))
    }
}
