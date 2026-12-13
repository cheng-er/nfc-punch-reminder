package com.cheng.punchreminder.testing

import android.content.SharedPreferences
import java.lang.reflect.Proxy

/**
 * 内存 SharedPreferences:语义与 Android 一致——editor 的修改在 apply()/commit() 前
 * 对 getXxx 不可见;apply 计数用于断言写入次数。供需要真实 SharedPreferences 接口的
 * 纯 JVM 测试使用(如 DiagnosticLog)。
 */
class MemorySharedPrefs(vararg initial: Pair<String, Any>) {
    val values = mutableMapOf(*initial)
    var applies = 0

    val prefs: SharedPreferences = Proxy.newProxyInstance(
        SharedPreferences::class.java.classLoader,
        arrayOf(SharedPreferences::class.java)
    ) { _, method, args ->
        when (method.name) {
            "getAll" -> values.toMap()
            "contains" -> values.containsKey(args!![0])
            "getString", "getStringSet", "getInt", "getLong", "getBoolean", "getFloat" ->
                values[args!![0]] ?: args[1]
            "edit" -> editor()
            else -> error("Unexpected SharedPreferences call: ${method.name}")
        }
    } as SharedPreferences

    private fun editor(): SharedPreferences.Editor {
        val pending = mutableMapOf<String, Any?>()
        lateinit var editor: SharedPreferences.Editor
        editor = Proxy.newProxyInstance(
            SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java)
        ) { _, method, args ->
            when (method.name) {
                "putString", "putStringSet", "putInt", "putLong", "putBoolean", "putFloat" -> {
                    pending[args!![0] as String] = args[1]; editor
                }
                "remove" -> {
                    pending[args!![0] as String] = null; editor
                }
                "clear" -> {
                    values.keys.forEach { pending[it] = null }; editor
                }
                "apply", "commit" -> {
                    pending.forEach { (key, value) ->
                        if (value == null) values.remove(key) else values[key] = value
                    }
                    applies++
                    if (method.name == "commit") true else null
                }
                else -> error("Unexpected Editor call: ${method.name}")
            }
        } as SharedPreferences.Editor
        return editor
    }
}
