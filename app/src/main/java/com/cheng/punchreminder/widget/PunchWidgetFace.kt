package com.cheng.punchreminder.widget

import com.cheng.punchreminder.ui.TodayKind

/** 桌面组件"工卡印章"卡面要显示的内容。颜色、尺寸在布局资源里,这里只决定显示哪一套。 */
data class PunchWidgetFace(
    val stamps: Stamps,
    val hint: String,
    val hintTone: HintTone,
    /** 识别窗口内:卡面加品牌绿内描边,提示前加小圆点。 */
    val capturing: Boolean,
    /** 未盖印章的样式:平时灰色虚线,识别中品牌绿虚线(均不倾斜)。 */
    val unstampedTone: UnstampedTone
) {
    sealed interface Stamps {
        /** 工作日:上 / 下两枚印章,各自按是否已打显示"已盖"或"未盖"。 */
        data class Pair(val morningStamped: Boolean, val eveningStamped: Boolean) : Stamps
        /** 休息日:一枚灰色大"休"。 */
        data object Rest : Stamps
        /** 休假:一枚休假色大"假"。 */
        data object Leave : Stamps
    }

    /** 提示文字颜色:普通灰、品牌绿、休假色。 */
    enum class HintTone { NEUTRAL, BRAND, LEAVE }

    /** 未盖印章的颜色:FAINT = 灰色虚线,BRAND = 品牌绿虚线(识别中)。 */
    enum class UnstampedTone { FAINT, BRAND }

    companion object {
        const val HINT_TAP = "点击识别"
        const val HINT_DONE = "今日完成"
        const val HINT_REST = "今天休息"
        const val HINT_LEAVE = "休假中"
        const val HINT_CAPTURING = "识别中"

        /** 预览图和初始布局显示的默认卡面:工作日、都未打。 */
        val DEFAULT = of(TodayKind.Workday, morningPunched = false, eveningPunched = false, capturing = false)

        fun of(
            todayKind: TodayKind,
            morningPunched: Boolean,
            eveningPunched: Boolean,
            capturing: Boolean
        ): PunchWidgetFace {
            val stamps = when (todayKind) {
                TodayKind.Workday -> Stamps.Pair(morningPunched, eveningPunched)
                TodayKind.RestDay -> Stamps.Rest
                is TodayKind.OnLeave -> Stamps.Leave
            }
            val (hint, tone) = when {
                capturing -> HINT_CAPTURING to HintTone.BRAND
                todayKind is TodayKind.OnLeave -> HINT_LEAVE to HintTone.LEAVE
                todayKind == TodayKind.RestDay -> HINT_REST to HintTone.NEUTRAL
                morningPunched && eveningPunched -> HINT_DONE to HintTone.BRAND
                else -> HINT_TAP to HintTone.NEUTRAL
            }
            val unstampedTone = if (capturing) UnstampedTone.BRAND else UnstampedTone.FAINT
            return PunchWidgetFace(stamps, hint, tone, capturing, unstampedTone)
        }

        /** 识别窗口:armedUntil 未过期(含等于 now)即视为识别中,沿用旧组件的判定口径。 */
        fun isCapturing(nowMillis: Long, armedUntilMillis: Long): Boolean =
            armedUntilMillis > 0L && armedUntilMillis >= nowMillis
    }
}
