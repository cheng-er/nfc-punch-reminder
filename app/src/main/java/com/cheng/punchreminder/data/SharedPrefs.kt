package com.cheng.punchreminder.data

import android.content.Context
import android.content.SharedPreferences
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

internal const val PUNCH_PREFS_FILE_NAME = "punch_reminder"
internal const val WALLET_PACKAGE_PREF_KEY = "walletPackage"

internal fun isUiDataPreference(key: String?): Boolean = key == null || SharedPrefs.isUiDataKey(key)

class SharedPrefs internal constructor(
    private val prefs: SharedPreferences,
    private val clock: Clock = Clock.systemDefaultZone()
) : Prefs {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PUNCH_PREFS_FILE_NAME, Context.MODE_PRIVATE)
    )

    override val dataLock: Any get() = DATA_LOCK

    override fun getSettings(): PunchSettings = synchronized(dataLock) {
        migrateIfNeeded()
        val defaults = PunchSettings.default()
        ScheduleSettingsPolicy.normalize(
            PunchSettings(
                walletPackage = prefs.getString(KEY_WALLET_PACKAGE, defaults.walletPackage) ?: defaults.walletPackage,
                morningDeadlineMin = prefs.getInt(KEY_MORNING_DEADLINE_MIN, defaults.morningDeadlineMin),
                eveningDeadlineMin = prefs.getInt(KEY_EVENING_DEADLINE_MIN, defaults.eveningDeadlineMin),
                workdays = readWorkdays(defaults),
                alarmStrong = prefs.getBoolean(KEY_ALARM_STRONG, defaults.alarmStrong),
                morningPreNotifyMin = prefs.getInt(KEY_MORNING_PRE_NOTIFY_MIN, defaults.morningPreNotifyMin),
                eveningPreNotifyMin = prefs.getInt(KEY_EVENING_PRE_NOTIFY_MIN, defaults.eveningPreNotifyMin)
            )
        )
    }

    override fun updateSettings(transform: (PunchSettings) -> PunchSettings) = synchronized(dataLock) {
        val settings = ScheduleSettingsPolicy.normalize(transform(getSettings()))
        prefs.edit()
            .putString(KEY_WALLET_PACKAGE, settings.walletPackage)
            .putInt(KEY_MORNING_DEADLINE_MIN, settings.morningDeadlineMin)
            .putInt(KEY_EVENING_DEADLINE_MIN, settings.eveningDeadlineMin)
            .putStringSet(KEY_WORKDAYS, settings.workdays.toStringSet())
            .putBoolean(KEY_ALARM_STRONG, settings.alarmStrong)
            .putInt(KEY_MORNING_PRE_NOTIFY_MIN, settings.morningPreNotifyMin)
            .putInt(KEY_EVENING_PRE_NOTIFY_MIN, settings.eveningPreNotifyMin)
            .apply()
    }

    override fun getState(): PunchState = synchronized(dataLock) {
        migrateIfNeeded()
        val now = LocalDateTime.now(clock)
        val today = WorkSchedule.businessDate(now.toLocalDate(), now.hour * 60 + now.minute)
        val storedDateText = prefs.getString(KEY_STATE_DATE, null)
        val storedDate = if (storedDateText == null) today else LocalDate.parse(storedDateText)
        PunchState(
            stateDate = storedDate,
            morningPunchTimes = readPunchTimes(
                listKey = KEY_MORNING_PUNCH_TIMES,
                punchedKey = KEY_MORNING_PUNCHED,
                punchTimeKey = KEY_MORNING_PUNCH_TIME
            ),
            eveningPunchTimes = readPunchTimes(
                listKey = KEY_EVENING_PUNCH_TIMES,
                punchedKey = KEY_EVENING_PUNCHED,
                punchTimeKey = KEY_EVENING_PUNCH_TIME
            ),
            otherPunchTimes = readOtherPunchTimes()
        )
    }

    override fun saveState(state: PunchState) = synchronized(dataLock) {
        val history = getHistory().toMutableMap()
        history[state.stateDate] = DayRecord.from(state)
        prefs.edit()
            .putStateAndHistory(state, history)
            .apply()
    }

    /** 当日状态字段(含旧派生键)与历史在同一个 editor 里写入,saveState 与 schema 6 迁移共用。 */
    private fun SharedPreferences.Editor.putStateAndHistory(
        state: PunchState,
        history: Map<LocalDate, DayRecord>
    ): SharedPreferences.Editor = this
        .putString(KEY_STATE_DATE, state.stateDate.toString())
        .putString(KEY_MORNING_PUNCH_TIMES, PrefsJson.longListToJson(state.morningPunchTimes))
        .putString(KEY_EVENING_PUNCH_TIMES, PrefsJson.longListToJson(state.eveningPunchTimes))
        .putString(KEY_OTHER_PUNCH_TIMES, PrefsJson.longListToJson(state.otherPunchTimes))
        .putBoolean(KEY_MORNING_PUNCHED, state.morningPunched)
        .putLong(KEY_MORNING_PUNCH_TIME, state.morningPunchTime)
        .putBoolean(KEY_EVENING_PUNCHED, state.eveningPunched)
        .putLong(KEY_EVENING_PUNCH_TIME, state.eveningPunchTime)
        .putString(KEY_HISTORY, PrefsJson.historyToJson(history))

    override fun resetDailyState(date: LocalDate) = synchronized(dataLock) {
        val record = getDayRecord(date)
        val state = if (record == null) PunchState.empty(date) else
            PunchState(date, record.morningPunchTimes, record.eveningPunchTimes, record.otherPunchTimes)
        saveState(state)
    }

    override fun getHistory(): Map<LocalDate, DayRecord> = synchronized(dataLock) {
        migrateIfNeeded()
        PrefsJson.historyFromJson(prefs.getString(KEY_HISTORY, null))
    }

    override fun getDayRecord(date: LocalDate): DayRecord? = getHistory()[date]

    override fun saveDayRecord(record: DayRecord) = upsertHistory(record)

    override fun getLeaves(): List<LeavePeriod> {
        return PrefsJson.leavesFromJson(prefs.getString(KEY_LEAVES, null))
    }

    override fun saveLeaves(leaves: List<LeavePeriod>) {
        prefs.edit()
            .putString(KEY_LEAVES, PrefsJson.leavesToJson(leaves))
            .apply()
    }

    override fun getCalibrationCapture(): CalibrationCapture {
        return CalibrationCapture(
            activeUntilMillis = prefs.getLong(KEY_CALIBRATION_ACTIVE_UNTIL, 0L),
            detectedPackage = prefs.getString(KEY_CALIBRATION_DETECTED_PACKAGE, "").orEmpty(),
            detectedAtMillis = prefs.getLong(KEY_CALIBRATION_DETECTED_AT, 0L)
        )
    }

    override fun startCalibrationCapture(untilMillis: Long) {
        prefs.edit()
            .putLong(KEY_CALIBRATION_ACTIVE_UNTIL, untilMillis)
            .remove(KEY_CALIBRATION_DETECTED_PACKAGE)
            .remove(KEY_CALIBRATION_DETECTED_AT)
            .apply()
    }

    override fun saveCalibrationPackage(packageName: String, atMillis: Long) {
        prefs.edit()
            .putString(KEY_CALIBRATION_DETECTED_PACKAGE, packageName)
            .putLong(KEY_CALIBRATION_DETECTED_AT, atMillis)
            .apply()
    }

    override fun clearCalibrationCapture() {
        prefs.edit()
            .remove(KEY_CALIBRATION_ACTIVE_UNTIL)
            .remove(KEY_CALIBRATION_DETECTED_PACKAGE)
            .remove(KEY_CALIBRATION_DETECTED_AT)
            .apply()
    }

    override fun getWidgetCaptureArmedUntil(): Long {
        return prefs.getLong(KEY_WIDGET_CAPTURE_ARMED_UNTIL, 0L)
    }

    override fun setWidgetCaptureArmedUntil(untilMillis: Long) {
        prefs.edit()
            .putLong(KEY_WIDGET_CAPTURE_ARMED_UNTIL, untilMillis.coerceAtLeast(0L))
            .apply()
    }

    override fun isLaunchManagementConfirmed(): Boolean {
        return prefs.getBoolean(KEY_LAUNCH_MANAGEMENT_CONFIRMED, false)
    }

    override fun setLaunchManagementConfirmed(confirmed: Boolean) {
        prefs.edit()
            .putBoolean(KEY_LAUNCH_MANAGEMENT_CONFIRMED, confirmed)
            .apply()
    }

    private fun Set<Int>.toStringSet(): Set<String> = map { it.toString() }.toSet()

    private fun readWorkdays(defaults: PunchSettings): Set<Int> {
        return prefs.getStringSet(KEY_WORKDAYS, null)
            ?.mapNotNull { it.toIntOrNull() }
            ?.filter { it in 1..7 }
            ?.toSet()
            ?.ifEmpty { defaults.workdays }
            ?: defaults.workdays
    }

    private fun migrateIfNeeded() {
        val version = prefs.getInt(KEY_SCHEMA_VERSION, 0)
        if (version >= SCHEMA_VERSION) {
            return
        }

        val defaults = PunchSettings.default()
        val editor = prefs.edit()
        // 本次 editor 尚未提交,prefs.getXxx 读不到前面步骤写入的值;迁移后的列表和历史以局部变量为准。
        // < 4 一律以旧单时间戳键为准(与原迁移一致);否则与 getState 的读取方式相同。
        val morningTimes = if (version < 4) readLegacyPunchTimes(KEY_MORNING_PUNCHED, KEY_MORNING_PUNCH_TIME)
            else readPunchTimes(KEY_MORNING_PUNCH_TIMES, KEY_MORNING_PUNCHED, KEY_MORNING_PUNCH_TIME)
        val eveningTimes = if (version < 4) readLegacyPunchTimes(KEY_EVENING_PUNCHED, KEY_EVENING_PUNCH_TIME)
            else readPunchTimes(KEY_EVENING_PUNCH_TIMES, KEY_EVENING_PUNCHED, KEY_EVENING_PUNCH_TIME)
        val otherTimes = readOtherPunchTimes()
        val parsedHistory = PrefsJson.historyFromJsonOrNull(prefs.getString(KEY_HISTORY, null))
        val migratedHistory = parsedHistory.orEmpty()
        if (version < 2) {
            editor
                .putInt(KEY_MORNING_DEADLINE_MIN, defaults.morningDeadlineMin)
                .putInt(KEY_EVENING_DEADLINE_MIN, defaults.eveningDeadlineMin)
                .putInt(KEY_MORNING_PRE_NOTIFY_MIN, defaults.morningPreNotifyMin)
                .putInt(KEY_EVENING_PRE_NOTIFY_MIN, defaults.eveningPreNotifyMin)
                .putStringSet(KEY_WORKDAYS, defaults.workdays.toStringSet())
        }
        if (version < 4) {
            editor
                .putString(KEY_MORNING_PUNCH_TIMES, PrefsJson.longListToJson(morningTimes))
                .putString(KEY_EVENING_PUNCH_TIMES, PrefsJson.longListToJson(eveningTimes))

            if (migratedHistory.isNotEmpty()) {
                editor.putString(KEY_HISTORY, PrefsJson.historyToJson(migratedHistory))
            }
        }
        if (version < 5) {
            if (!prefs.contains(KEY_OTHER_PUNCH_TIMES)) {
                editor.putString(KEY_OTHER_PUNCH_TIMES, PrefsJson.longListToJson(emptyList()))
            }
            if (migratedHistory.isNotEmpty()) {
                editor.putString(KEY_HISTORY, PrefsJson.historyToJson(migratedHistory))
            }
        }
        if (version < 6) {
            // 建立"当日状态 = history[stateDate]":逐桶取并集,只去完全相同的时间戳,升序;不丢任何已确认记录。
            // history 原文非空但无法解析(损坏)时不写 history 也不改当日状态,原文保留以便手工修复。
            val stateDate = prefs.getString(KEY_STATE_DATE, null)
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            if (stateDate != null && parsedHistory != null) {
                val recorded = migratedHistory[stateDate]
                val repaired = PunchState(
                    stateDate = stateDate,
                    morningPunchTimes = mergePunchTimes(morningTimes, recorded?.morningPunchTimes),
                    eveningPunchTimes = mergePunchTimes(eveningTimes, recorded?.eveningPunchTimes),
                    otherPunchTimes = mergePunchTimes(otherTimes, recorded?.otherPunchTimes)
                )
                editor.putStateAndHistory(repaired, migratedHistory + (stateDate to DayRecord.from(repaired)))
            }
            // skipHolidays / eveningJudge 从不参与任何判定,v0.7.0 随本次迁移一并删除。
            editor
                .remove(KEY_SKIP_HOLIDAYS)
                .remove(KEY_EVENING_JUDGE)
        }
        editor
            .remove(KEY_MIDDAY_SPLIT_MIN)
            .remove(KEY_MORNING_WINDOW_START_MIN)
            .putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
            .apply()
    }

    private fun upsertHistory(record: DayRecord) = synchronized(dataLock) {
        val history = getHistory().toMutableMap()
        history[record.date] = record
        prefs.edit()
            .putString(KEY_HISTORY, PrefsJson.historyToJson(history))
            .apply()
    }

    private fun readPunchTimes(listKey: String, punchedKey: String, punchTimeKey: String): List<Long> {
        val stored = prefs.getString(listKey, null)
        return if (stored != null) {
            PrefsJson.longListFromJson(stored)
        } else {
            readLegacyPunchTimes(punchedKey, punchTimeKey)
        }
    }

    private fun readOtherPunchTimes(): List<Long> {
        return PrefsJson.longListFromJson(prefs.getString(KEY_OTHER_PUNCH_TIMES, null))
    }

    private fun mergePunchTimes(state: List<Long>, history: List<Long>?): List<Long> =
        (state + history.orEmpty()).distinct().sorted()

    private fun readLegacyPunchTimes(punchedKey: String, punchTimeKey: String): List<Long> {
        val punched = prefs.getBoolean(punchedKey, false)
        val punchTime = prefs.getLong(punchTimeKey, 0L)
        return if (punched && punchTime > 0L) listOf(punchTime) else emptyList()
    }

    companion object {
        private val DATA_LOCK = Any()
        internal fun isUiDataKey(key: String): Boolean = key in UI_DATA_KEYS

        private const val KEY_WALLET_PACKAGE = WALLET_PACKAGE_PREF_KEY
        private const val KEY_MORNING_DEADLINE_MIN = "morningDeadlineMin"
        private const val KEY_EVENING_DEADLINE_MIN = "eveningDeadlineMin"
        private const val KEY_MIDDAY_SPLIT_MIN = "middaySplitMin"
        private const val KEY_MORNING_WINDOW_START_MIN = "morningWindowStartMin"
        private const val KEY_WORKDAYS = "workdays"
        private const val KEY_SKIP_HOLIDAYS = "skipHolidays"
        private const val KEY_ALARM_STRONG = "alarmStrong"
        private const val KEY_EVENING_JUDGE = "eveningJudge"
        private const val KEY_MORNING_PRE_NOTIFY_MIN = "morningPreNotifyMin"
        private const val KEY_EVENING_PRE_NOTIFY_MIN = "eveningPreNotifyMin"
        private const val KEY_SCHEMA_VERSION = "scheduleSchemaVersion"
        internal const val SCHEMA_VERSION = 6

        private const val KEY_STATE_DATE = "stateDate"
        private const val KEY_MORNING_PUNCHED = "morningPunched"
        private const val KEY_MORNING_PUNCH_TIME = "morningPunchTime"
        private const val KEY_EVENING_PUNCHED = "eveningPunched"
        private const val KEY_EVENING_PUNCH_TIME = "eveningPunchTime"
        private const val KEY_MORNING_PUNCH_TIMES = "morningPunchTimes"
        private const val KEY_EVENING_PUNCH_TIMES = "eveningPunchTimes"
        private const val KEY_OTHER_PUNCH_TIMES = "otherPunchTimes"

        private const val KEY_HISTORY = "history"
        private const val KEY_LEAVES = "leaves"

        private const val KEY_CALIBRATION_ACTIVE_UNTIL = "calibrationActiveUntil"
        private const val KEY_CALIBRATION_DETECTED_PACKAGE = "calibrationDetectedPackage"
        private const val KEY_CALIBRATION_DETECTED_AT = "calibrationDetectedAt"

        private const val KEY_WIDGET_CAPTURE_ARMED_UNTIL = "widgetCaptureArmedUntil"
        private const val KEY_LAUNCH_MANAGEMENT_CONFIRMED = "launchManagementConfirmed"

        private val UI_DATA_KEYS = setOf(
            KEY_WALLET_PACKAGE, KEY_MORNING_DEADLINE_MIN, KEY_EVENING_DEADLINE_MIN, KEY_WORKDAYS,
            KEY_ALARM_STRONG, KEY_MORNING_PRE_NOTIFY_MIN,
            KEY_EVENING_PRE_NOTIFY_MIN, KEY_STATE_DATE, KEY_MORNING_PUNCHED, KEY_MORNING_PUNCH_TIME,
            KEY_EVENING_PUNCHED, KEY_EVENING_PUNCH_TIME, KEY_MORNING_PUNCH_TIMES,
            KEY_EVENING_PUNCH_TIMES, KEY_OTHER_PUNCH_TIMES, KEY_HISTORY, KEY_LEAVES,
            KEY_LAUNCH_MANAGEMENT_CONFIRMED
        )
    }
}
