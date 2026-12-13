package com.cheng.punchreminder.data

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/** 解析成功的备份文档;预览数字(天数 / 刷卡次数 / 休假条数)由派生属性给出。 */
data class BackupDocument(
    val format: Int,
    val exportedAt: Long,
    val settings: PunchSettings,
    val history: Map<LocalDate, DayRecord>,
    val leaves: List<LeavePeriod>
) {
    val dayCount: Int get() = history.size
    val punchCount: Int get() = history.values.sumOf {
        it.morningPunchTimes.size + it.eveningPunchTimes.size + it.otherPunchTimes.size
    }
    val leaveCount: Int get() = leaves.size
}

sealed interface BackupParseResult {
    data class Ok(val document: BackupDocument) : BackupParseResult
    /** [reason] 直接展示给用户。 */
    data class Invalid(val reason: String) : BackupParseResult
}

/** 合并后新增的数量(已存在的部分不计入)。 */
data class ImportSummary(
    val addedDays: Int,
    val addedPunches: Int,
    val addedLeaves: Int
)

/**
 * 备份导出 / 导入。导出 = 设置 + 历史 + 休假(当日状态等于 history[stateDate],不单独导出);
 * 导入在数据锁内一次完成合并:历史按天按桶并集(仅去完全相同时间戳、升序),休假按 id 并集
 * (同 id 以文件为准),设置整体覆盖(先经 ScheduleSettingsPolicy 纠正);合并后维持
 * "当日状态 = history[stateDate]" 不变量。
 */
object PunchBackup {
    const val APP_ID = "punch-reminder"
    const val FORMAT = 1

    fun export(prefs: Prefs, now: Long): String = synchronized(prefs.dataLock) {
        JSONObject()
            .put("app", APP_ID)
            .put("format", FORMAT)
            .put("schemaVersion", SharedPrefs.SCHEMA_VERSION)
            .put("exportedAt", now)
            .put("settings", PrefsJson.settingsToJsonObject(prefs.getSettings()))
            .put("history", JSONObject(PrefsJson.historyToJson(prefs.getHistory())))
            .put("leaves", JSONArray(PrefsJson.leavesToJson(prefs.getLeaves())))
            .toString()
    }

    fun parse(text: String): BackupParseResult {
        val root = try {
            JSONObject(text)
        } catch (_: Exception) {
            return BackupParseResult.Invalid("文件不是有效的 JSON")
        }
        if (root.optString("app") != APP_ID) {
            return BackupParseResult.Invalid("不是本应用的备份文件")
        }
        val format = root.optInt("format", 0)
        if (format > FORMAT) {
            return BackupParseResult.Invalid("备份由更新版本导出，无法导入")
        }
        val history = root.optJSONObject("history")?.let { item ->
            PrefsJson.historyFromJsonOrNull(item.toString())
                ?: return BackupParseResult.Invalid("备份中的刷卡记录已损坏")
        } ?: emptyMap()
        val leaves = parseLeaves(root.optJSONArray("leaves"))
            ?: return BackupParseResult.Invalid("备份中的休假数据已损坏")
        val settings = ScheduleSettingsPolicy.normalize(
            PrefsJson.settingsFromJson(root.optJSONObject("settings"))
        )
        return BackupParseResult.Ok(
            BackupDocument(
                format = format,
                exportedAt = root.optLong("exportedAt", 0L),
                settings = settings,
                history = history,
                leaves = leaves
            )
        )
    }

    /**
     * 整个合并在一个数据锁临界区内完成。[today] 是当前业务日:已存状态日落后时先只前进翻天
     * (resetDailyState 会以刚导入的 history[today] 初始化),再合并,保证过程不违反不变量。
     */
    fun import(prefs: Prefs, document: BackupDocument, today: LocalDate): ImportSummary =
        synchronized(prefs.dataLock) {
            if (prefs.getState().stateDate.isBefore(today)) {
                prefs.resetDailyState(today)
            }

            var addedDays = 0
            var addedPunches = 0
            document.history.forEach { (date, incoming) ->
                val existing = prefs.getDayRecord(date)
                val merged = if (existing == null) {
                    addedDays++
                    addedPunches += incoming.punchCount()
                    incoming
                } else {
                    val morning = union(existing.morningPunchTimes, incoming.morningPunchTimes)
                    val evening = union(existing.eveningPunchTimes, incoming.eveningPunchTimes)
                    val other = union(existing.otherPunchTimes, incoming.otherPunchTimes)
                    addedPunches += (morning.size - existing.morningPunchTimes.size) +
                        (evening.size - existing.eveningPunchTimes.size) +
                        (other.size - existing.otherPunchTimes.size)
                    if (morning == existing.morningPunchTimes &&
                        evening == existing.eveningPunchTimes &&
                        other == existing.otherPunchTimes
                    ) {
                        existing
                    } else {
                        existing.copy(
                            morningPunchTimes = morning,
                            eveningPunchTimes = evening,
                            otherPunchTimes = other
                        )
                    }
                }
                if (merged != existing) {
                    prefs.saveDayRecord(merged)
                }
            }

            val leavesById = prefs.getLeaves().associateBy { it.id }.toMutableMap()
            var addedLeaves = 0
            var leavesChanged = false
            document.leaves.forEach { leave ->
                val previous = leavesById.put(leave.id, leave)
                if (previous == null) addedLeaves++
                if (previous != leave) leavesChanged = true
            }
            if (leavesChanged) {
                prefs.saveLeaves(
                    leavesById.values.sortedWith(compareBy<LeavePeriod> { it.start }.thenBy { it.end })
                )
            }

            prefs.updateSettings { ScheduleSettingsPolicy.normalize(document.settings) }

            // 不变量:当日状态 == history[stateDate];history[stateDate] 被导入改写时同步当日状态。
            val state = prefs.getState()
            val stateRecord = prefs.getDayRecord(state.stateDate)
            if (stateRecord != null && DayRecord.from(state) != stateRecord) {
                prefs.saveState(
                    PunchState(
                        state.stateDate,
                        stateRecord.morningPunchTimes,
                        stateRecord.eveningPunchTimes,
                        stateRecord.otherPunchTimes
                    )
                )
            }

            ImportSummary(addedDays = addedDays, addedPunches = addedPunches, addedLeaves = addedLeaves)
        }

    /** 与 schema 6 迁移同一口径:按桶并集,只去掉完全相同的时间戳,升序。 */
    private fun union(existing: List<Long>, incoming: List<Long>): List<Long> =
        (existing + incoming).distinct().sorted()

    private fun DayRecord.punchCount(): Int =
        morningPunchTimes.size + eveningPunchTimes.size + otherPunchTimes.size

    /** 严格解析:数组存在但任一条目损坏时返回 null(拒绝导入),不存在返回空表。 */
    private fun parseLeaves(array: JSONArray?): List<LeavePeriod>? {
        if (array == null) return emptyList()
        return try {
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.getJSONObject(index)
                    add(
                        LeavePeriod(
                            id = item.getString("id"),
                            start = LocalDate.parse(item.getString("start")),
                            end = LocalDate.parse(item.getString("end")),
                            type = LeaveType.fromName(item.optString("type"))
                        )
                    )
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
