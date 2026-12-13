package com.cheng.punchreminder.ui

import com.cheng.punchreminder.data.WorkSchedule
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

internal data class MinuteTick(val now: LocalDateTime, val delayMillis: Long)

/** 显示时刻与到下一分钟的等待均由同一个采样推导。 */
internal fun minuteTick(instant: Instant, zone: ZoneId): MinuteTick = MinuteTick(
    now = LocalDateTime.ofInstant(instant, zone),
    delayMillis = 60_000L - Math.floorMod(instant.toEpochMilli(), 60_000L) + 50L
)

/** 提醒时刻或业务日翻天后重算界面,不执行错过闹铃检查。 */
fun nextUiRefreshAt(now: LocalDateTime, nextReminder: NextReminder?): LocalDateTime {
    var rollover = now.toLocalDate().atStartOfDay().plusMinutes(WorkSchedule.DAY_ROLLOVER_MIN.toLong())
    if (!rollover.isAfter(now)) rollover = rollover.plusDays(1)
    return minOf(nextReminder?.at ?: rollover, rollover).plusSeconds(1)
}

/**
 * 定时刷新的等待时间。目标按快照采样时刻算,保证快照跨过的那次翻天不会被跳过;
 * 等待时间按合并时刻扣减,已过目标时立即补跑(0)。补跑产生的新快照时刻已在翻天之后,
 * 下一次目标必然落在未来,不会连续 0 延迟自激。
 */
fun timedRefreshDelay(snapshotNow: LocalDateTime, mergeNow: LocalDateTime, nextReminder: NextReminder?): Duration {
    val target = nextUiRefreshAt(snapshotNow, nextReminder)
    val delay = Duration.between(mergeNow, target)
    return if (delay.isNegative) Duration.ZERO else delay
}
