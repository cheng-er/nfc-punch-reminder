package com.cheng.punchreminder.band

import com.cheng.punchreminder.data.CalibrationCapture
import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.Prefs
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.PunchState
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BandMessageHandlerTest {
    @Test
    fun armSuccessDelegatesToGatewayAndReturnsArmedUntil() {
        val gateway = FakeArmGateway { nowMillis -> ArmResult.Ok(nowMillis + 180_000L) }

        val response = handle("""{"v":1,"action":"arm"}""", gateway = gateway, nowMillis = 1_000L)

        assertTrue(response.getBoolean("ok"))
        assertEquals("arm", response.getString("action"))
        assertEquals(181_000L, response.getLong("armedUntil"))
        assertEquals(listOf(1_000L), gateway.calls)
    }

    @Test
    fun armFailureReturnsDisplayableMessage() {
        val response = handle(
            """{"v":1,"action":"arm"}""",
            gateway = FakeArmGateway { ArmResult.Failed("识别排程失败，请检查精确闹钟权限") }
        )

        assertFalse(response.getBoolean("ok"))
        assertEquals("arm", response.getString("action"))
        assertEquals("识别排程失败，请检查精确闹钟权限", response.getString("msg"))
    }

    @Test
    fun queryReturnsTodayStateAndArmedUntil() {
        val prefs = FakePrefs(
            currentState = PunchState(
                stateDate = LocalDate.of(2026, 7, 5),
                morningPunchTimes = listOf(10L),
                eveningPunchTimes = emptyList(),
                otherPunchTimes = listOf(20L, 30L)
            ),
            currentWidgetCaptureArmedUntil = 99_000L
        )

        val response = handle("""{"v":1,"action":"query"}""", prefs = prefs)

        assertTrue(response.getBoolean("ok"))
        assertEquals("query", response.getString("action"))
        assertTrue(response.getBoolean("morning"))
        assertFalse(response.getBoolean("evening"))
        assertEquals(2, response.getInt("otherCount"))
        assertEquals(99_000L, response.getLong("armedUntil"))
    }

    @Test
    fun badJsonReturnsInvalidRequestWithoutThrowing() {
        val response = handle("{not json")

        assertFalse(response.getBoolean("ok"))
        assertEquals("无效请求", response.getString("msg"))
    }

    @Test
    fun unknownActionReturnsInvalidRequest() {
        val response = handle("""{"v":1,"action":"sync"}""")

        assertFalse(response.getBoolean("ok"))
        assertEquals("无效请求", response.getString("msg"))
    }

    @Test
    fun repeatedArmReturnsFreshArmedUntil() {
        val gateway = FakeArmGateway { nowMillis -> ArmResult.Ok(nowMillis + 180_000L) }

        val first = handle("""{"v":1,"action":"arm"}""", gateway = gateway, nowMillis = 1_000L)
        val second = handle("""{"v":1,"action":"arm"}""", gateway = gateway, nowMillis = 2_000L)

        assertEquals(181_000L, first.getLong("armedUntil"))
        assertEquals(182_000L, second.getLong("armedUntil"))
        assertEquals(listOf(1_000L, 2_000L), gateway.calls)
    }

    private fun handle(
        requestJson: String,
        gateway: FakeArmGateway = FakeArmGateway { ArmResult.Ok(181_000L) },
        prefs: FakePrefs = FakePrefs(),
        nowMillis: Long = 1_000L
    ): JSONObject {
        return JSONObject(BandMessageHandler.handle(requestJson, gateway, prefs, nowMillis))
    }

    private class FakeArmGateway(
        private val result: (Long) -> ArmResult
    ) : BandArmGateway {
        val calls = mutableListOf<Long>()

        override fun arm(nowMillis: Long): ArmResult {
            calls += nowMillis
            return result(nowMillis)
        }
    }

    private class FakePrefs(
        var currentSettings: PunchSettings = PunchSettings.default(),
        var currentState: PunchState = PunchState.empty(LocalDate.of(2026, 7, 5)),
        var currentCalibrationCapture: CalibrationCapture = CalibrationCapture.inactive(),
        var currentHistory: MutableMap<LocalDate, DayRecord> = mutableMapOf(),
        var currentLeaves: MutableList<LeavePeriod> = mutableListOf(),
        var currentWidgetCaptureArmedUntil: Long = 0L
    ) : Prefs {
        override fun getSettings(): PunchSettings = currentSettings

        override fun updateSettings(transform: (PunchSettings) -> PunchSettings) {
            currentSettings = transform(currentSettings)
        }

        override fun getState(): PunchState = currentState

        override fun saveState(state: PunchState) {
            currentState = state
        }

        override fun resetDailyState(date: LocalDate) {
            currentState = PunchState.empty(date)
        }

        override fun getHistory(): Map<LocalDate, DayRecord> = currentHistory.toMap()

        override fun getDayRecord(date: LocalDate): DayRecord? = currentHistory[date]

        override fun saveDayRecord(record: DayRecord) { currentHistory[record.date] = record }

        override fun getLeaves(): List<LeavePeriod> = currentLeaves.toList()

        override fun saveLeaves(leaves: List<LeavePeriod>) {
            currentLeaves = leaves.toMutableList()
        }

        override fun getCalibrationCapture(): CalibrationCapture = currentCalibrationCapture

        override fun startCalibrationCapture(untilMillis: Long) {
            currentCalibrationCapture = CalibrationCapture(
                activeUntilMillis = untilMillis,
                detectedPackage = "",
                detectedAtMillis = 0L
            )
        }

        override fun saveCalibrationPackage(packageName: String, atMillis: Long) {
            currentCalibrationCapture = currentCalibrationCapture.copy(
                detectedPackage = packageName,
                detectedAtMillis = atMillis
            )
        }

        override fun clearCalibrationCapture() {
            currentCalibrationCapture = CalibrationCapture.inactive()
        }

        override fun getWidgetCaptureArmedUntil(): Long = currentWidgetCaptureArmedUntil

        override fun setWidgetCaptureArmedUntil(untilMillis: Long) {
            currentWidgetCaptureArmedUntil = untilMillis
        }

        var currentLaunchManagementConfirmed = false

        override fun isLaunchManagementConfirmed(): Boolean = currentLaunchManagementConfirmed

        override fun setLaunchManagementConfirmed(confirmed: Boolean) {
            currentLaunchManagementConfirmed = confirmed
        }
    }
}
