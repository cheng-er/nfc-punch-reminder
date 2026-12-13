package com.cheng.punchreminder.service

import com.cheng.punchreminder.detection.PunchRecorder

/** 一轮回查的合并结果,保留最后一条新增记录供成功提示使用。 */
internal data class CaptureApplyResult(
    val lastAdded: CapturePollRecord? = null,
    val rolledOver: Boolean = false
) {
    val added: Boolean get() = lastAdded != null

    /** 入账临界区已退出;窗口关闭、翻天、成功记录合并为一次组件发布。 */
    fun refreshWidgetIfNeeded(captureEnded: Boolean = false, refreshWidget: () -> Unit) {
        if (added || rolledOver || captureEnded) refreshWidget()
    }
}

/** 轮询与最终兜底共用入账和结果合并,不在数据锁内发布组件。 */
internal object CaptureRecordApplier {
    /**
     * [onAdded] 在全部记录入账后、有新增时恰好调用一次,已在数据锁外;
     * 调用方用它撤销兜底闹钟等善后动作。
     */
    fun apply(
        records: List<CapturePollRecord>,
        recorder: PunchRecorder,
        onAdded: () -> Unit = {}
    ): CaptureApplyResult {
        var lastAdded: CapturePollRecord? = null
        var rolledOver = false
        records.forEach { record ->
            val result = recorder.markPunched(record.bucket, record.eventAt)
            rolledOver = rolledOver || result.rolledOver
            if (result.added) lastAdded = record
        }
        if (lastAdded != null) onAdded()
        return CaptureApplyResult(lastAdded, rolledOver)
    }
}
