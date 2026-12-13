package com.cheng.punchreminder.testing

import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/**
 * 步进时钟:每读一次(instant() 或 millis())前进到下一个时刻,读完后停在最后一个。
 * 用来模拟"一次判定的执行过程中,自然时间跨过 03:00"(终验 V61-R3-1 的探针做法)。
 */
class StepClock(
    private val instants: List<Instant>,
    private val zoneId: ZoneId
) : Clock() {
    init {
        require(instants.isNotEmpty())
    }

    private var index = 0

    /** 被读取的次数;单次采样的实现应恰好为 1。 */
    var reads: Int = 0
        private set

    override fun getZone(): ZoneId = zoneId

    override fun withZone(zone: ZoneId): Clock = throw UnsupportedOperationException("not needed")

    @Synchronized
    override fun instant(): Instant {
        reads++
        val value = instants[index]
        if (index < instants.lastIndex) index++
        return value
    }

    override fun millis(): Long = instant().toEpochMilli()

    companion object {
        private val SHANGHAI: ZoneId = ZoneId.of("Asia/Shanghai")

        /** 终验步进序列:2026-06-20 02:59:59.998 -> .999 -> 03:00:00.001(Asia/Shanghai)。 */
        fun acrossThreeAm(): StepClock = StepClock(
            listOf(
                Instant.parse("2026-06-19T18:59:59.998Z"),
                Instant.parse("2026-06-19T18:59:59.999Z"),
                Instant.parse("2026-06-19T19:00:00.001Z")
            ),
            SHANGHAI
        )

        /** 第一次读取就已过 03:00(之后继续前进):用于"真的翻天"的场景。 */
        fun afterThreeAm(): StepClock = StepClock(
            listOf(
                Instant.parse("2026-06-19T19:00:00.001Z"),
                Instant.parse("2026-06-19T19:00:00.002Z"),
                Instant.parse("2026-06-19T19:00:00.003Z")
            ),
            SHANGHAI
        )
    }
}
