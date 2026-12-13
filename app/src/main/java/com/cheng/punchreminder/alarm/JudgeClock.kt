package com.cheng.punchreminder.alarm

import com.cheng.punchreminder.data.WorkSchedule
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 一次判定只采样一次时钟(V61-R3-1)。
 *
 * 判定内部会多次间接读时钟(ensureStateFresh、业务日计算、isPunched 内部的 ensureStateFresh)。
 * 若直接使用实时时钟,执行期间自然时间可能跨过 03:00,导致"用前一天的日期、读后一天的状态"。
 * 调用方在取得数据锁之后调用 [sample] 得到固定时钟,整次判定共用它。
 */
object JudgeClock {
    fun sample(clock: Clock): Clock = Clock.fixed(clock.instant(), clock.zone)

    /** 固定时钟所在的业务日(03:00 前算前一天)。 */
    fun businessDate(fixed: Clock): LocalDate {
        val now = LocalDateTime.now(fixed)
        return WorkSchedule.businessDate(now.toLocalDate(), now.hour * 60 + now.minute)
    }
}
