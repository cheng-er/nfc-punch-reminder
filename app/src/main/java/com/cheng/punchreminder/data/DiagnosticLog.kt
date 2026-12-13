package com.cheng.punchreminder.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * 诊断日志:独立的 SharedPreferences 文件(不进入导出备份),环形保留最近 [MAX_ENTRIES] 条,
 * 新的在前。`append` 只做内存级读改写并 `apply()`(异步落盘),不阻塞调用方;
 * 多实例之间的读-改-写由进程级 [LOCK] 串行化。条目本身不记录敏感信息。
 */
class DiagnosticLog internal constructor(
    private val prefs: SharedPreferences,
    private val nowMillis: () -> Long
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE),
        nowMillis = System::currentTimeMillis
    )

    data class Entry(val atMillis: Long, val tag: String, val msg: String)

    fun append(tag: String, msg: String) {
        synchronized(LOCK) {
            val entries = decode(prefs.getString(KEY_ENTRIES, null))
            entries.add(0, Entry(nowMillis(), tag, msg))
            if (entries.size > MAX_ENTRIES) {
                entries.subList(MAX_ENTRIES, entries.size).clear()
            }
            prefs.edit().putString(KEY_ENTRIES, encode(entries)).apply()
        }
    }

    /** 新的在前。 */
    fun snapshot(): List<Entry> = synchronized(LOCK) {
        decode(prefs.getString(KEY_ENTRIES, null))
    }

    fun clear() {
        synchronized(LOCK) {
            prefs.edit().remove(KEY_ENTRIES).apply()
        }
    }

    companion object {
        const val FILE_NAME = "punch_diag"
        const val MAX_ENTRIES = 200

        private val LOCK = Any()
        private const val KEY_ENTRIES = "entries"

        internal fun encode(entries: List<Entry>): String {
            val array = JSONArray()
            entries.forEach { entry ->
                array.put(
                    JSONObject()
                        .put("t", entry.atMillis)
                        .put("tag", entry.tag)
                        .put("msg", entry.msg)
                )
            }
            return array.toString()
        }

        internal fun decode(json: String?): MutableList<Entry> {
            if (json.isNullOrBlank()) return mutableListOf()
            return try {
                val array = JSONArray(json)
                val entries = mutableListOf<Entry>()
                for (index in 0 until array.length()) {
                    val item = array.getJSONObject(index)
                    entries += Entry(
                        atMillis = item.optLong("t", 0L),
                        tag = item.optString("tag"),
                        msg = item.optString("msg")
                    )
                }
                entries
            } catch (_: Exception) {
                mutableListOf()
            }
        }
    }
}
