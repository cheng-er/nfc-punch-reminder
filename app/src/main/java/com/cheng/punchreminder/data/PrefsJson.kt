package com.cheng.punchreminder.data

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

object PrefsJson {
    fun historyToJson(history: Map<LocalDate, DayRecord>): String {
        val root = JSONObject()
        history.toSortedMap().forEach { (date, record) ->
            root.put(
                date.toString(),
                JSONObject()
                    .put("mp", record.morningPunched)
                    .put("mt", record.morningPunchTime)
                    .put("ep", record.eveningPunched)
                    .put("et", record.eveningPunchTime)
                    .put("m", longListToJsonArray(record.morningPunchTimes))
                    .put("e", longListToJsonArray(record.eveningPunchTimes))
                    .put("o", longListToJsonArray(record.otherPunchTimes))
            )
        }
        return root.toString()
    }

    fun historyFromJson(json: String?): Map<LocalDate, DayRecord> = historyFromJsonOrNull(json) ?: emptyMap()

    /** 原文为空返回空表;原文非空但无法解析(损坏)返回 null。 */
    fun historyFromJsonOrNull(json: String?): Map<LocalDate, DayRecord>? {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val root = JSONObject(json)
            buildMap {
                val keys = root.keys()
                while (keys.hasNext()) {
                    val dateText = keys.next()
                    val date = LocalDate.parse(dateText)
                    val item = root.getJSONObject(dateText)
                    put(
                        date,
                        DayRecord(
                            date = date,
                            morningPunchTimes = item.optLongList("m")
                                ?: legacyPunchTimes(item.optBoolean("mp", false), item.optLong("mt", 0L)),
                            eveningPunchTimes = item.optLongList("e")
                                ?: legacyPunchTimes(item.optBoolean("ep", false), item.optLong("et", 0L)),
                            otherPunchTimes = item.optLongList("o") ?: emptyList()
                        )
                    )
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    /** 备份用的设置序列化;读取时缺字段回退默认值,越界值由 ScheduleSettingsPolicy 负责纠正。 */
    fun settingsToJsonObject(settings: PunchSettings): JSONObject {
        return JSONObject()
            .put("walletPackage", settings.walletPackage)
            .put("morningDeadlineMin", settings.morningDeadlineMin)
            .put("eveningDeadlineMin", settings.eveningDeadlineMin)
            .put("workdays", JSONArray().apply { settings.workdays.sorted().forEach { put(it) } })
            .put("alarmStrong", settings.alarmStrong)
            .put("morningPreNotifyMin", settings.morningPreNotifyMin)
            .put("eveningPreNotifyMin", settings.eveningPreNotifyMin)
    }

    fun settingsFromJson(item: JSONObject?): PunchSettings {
        val defaults = PunchSettings.default()
        if (item == null) return defaults
        return PunchSettings(
            walletPackage = item.optString("walletPackage", defaults.walletPackage),
            morningDeadlineMin = item.optInt("morningDeadlineMin", defaults.morningDeadlineMin),
            eveningDeadlineMin = item.optInt("eveningDeadlineMin", defaults.eveningDeadlineMin),
            workdays = item.optJSONArray("workdays")?.let { array ->
                buildSet {
                    for (index in 0 until array.length()) {
                        array.optInt(index, -1).takeIf { it in 1..7 }?.let { add(it) }
                    }
                }.ifEmpty { null }
            } ?: defaults.workdays,
            alarmStrong = item.optBoolean("alarmStrong", defaults.alarmStrong),
            morningPreNotifyMin = item.optInt("morningPreNotifyMin", defaults.morningPreNotifyMin),
            eveningPreNotifyMin = item.optInt("eveningPreNotifyMin", defaults.eveningPreNotifyMin)
        )
    }

    fun leavesToJson(leaves: List<LeavePeriod>): String {
        val array = JSONArray()
        leaves.forEach { leave ->
            array.put(
                JSONObject()
                    .put("id", leave.id)
                    .put("start", leave.start.toString())
                    .put("end", leave.end.toString())
                    .put("type", leave.type.name)
            )
        }
        return array.toString()
    }

    fun leavesFromJson(json: String?): List<LeavePeriod> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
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
            emptyList()
        }
    }

    fun longListToJson(values: List<Long>): String {
        return longListToJsonArray(values).toString()
    }

    fun longListFromJson(json: String?): List<Long> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            JSONArray(json).toLongList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun JSONObject.optLongList(name: String): List<Long>? {
        return optJSONArray(name)?.toLongList()
    }

    private fun JSONArray.toLongList(): List<Long> {
        return buildList {
            for (index in 0 until length()) {
                val value = optLong(index, 0L)
                if (value > 0L) {
                    add(value)
                }
            }
        }
    }

    private fun longListToJsonArray(values: List<Long>): JSONArray {
        return JSONArray().apply {
            values.forEach { value ->
                if (value > 0L) {
                    put(value)
                }
            }
        }
    }

    private fun legacyPunchTimes(punched: Boolean, punchTime: Long): List<Long> {
        return if (punched && punchTime > 0L) listOf(punchTime) else emptyList()
    }
}
