package com.cheng.punchreminder.widget

object WidgetCaptureCheckPlanner {
    fun shouldProcess(armedUntil: Long, storedArmedUntil: Long): Boolean {
        return armedUntil > 0L && armedUntil == storedArmedUntil
    }
}
