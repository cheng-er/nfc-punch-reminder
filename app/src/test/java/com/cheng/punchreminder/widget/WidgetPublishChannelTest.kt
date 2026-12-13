package com.cheng.punchreminder.widget

import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.LeaveType
import com.cheng.punchreminder.data.PunchState
import com.cheng.punchreminder.testing.MemoryPrefs
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V61-1 回归:重放终验里的交错 —— 旧的翻天刷新先读数据后暂停,新的休假刷新随后发起,旧的再恢复。
 * 发布端是内存槽,读取端用生产的 [WidgetFaceReader](PunchRecorder + classifyToday + PunchWidgetFace)。
 */
class WidgetPublishChannelTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    // 2026-06-19 09:00 Asia/Shanghai,周五(默认设置下为工作日)。
    private val clock = Clock.fixed(Instant.parse("2026-06-19T01:00:00Z"), zone)
    private val today = LocalDate.of(2026, 6, 19)

    @Test
    fun stalePausedRefreshCannotOverwriteNewerLeaveFace() {
        val prefs = MemoryPrefs(
            state = PunchState(LocalDate.of(2026, 6, 18), listOf(1_000L), listOf(2_000L))
        )
        val published = Collections.synchronizedList(mutableListOf<PunchWidgetFace>())
        val oldHasRead = CountDownLatch(1)
        val resumeOld = CountDownLatch(1)
        val errors = Collections.synchronizedList(mutableListOf<Throwable>())

        // 旧的翻天刷新:读完数据(工作日、都未打)后暂停,还没发布。
        val oldRefresh = Thread {
            runCatching {
                WidgetPublishChannel.publish(
                    read = {
                        WidgetFaceReader.current(prefs, clock).also {
                            oldHasRead.countDown()
                            check(resumeOld.await(5, TimeUnit.SECONDS)) { "old refresh was never resumed" }
                        }
                    },
                    publish = { published += it }
                )
            }.onFailure { errors += it }
        }
        oldRefresh.start()
        assertTrue(oldHasRead.await(5, TimeUnit.SECONDS))

        // 新的刷新:用户添加覆盖今天的休假,然后刷新组件。
        val newRefresh = Thread {
            runCatching {
                prefs.saveLeaves(listOf(LeavePeriod("leave-1", today, today, LeaveType.LEAVE)))
                WidgetPublishChannel.publish(
                    read = { WidgetFaceReader.current(prefs, clock) },
                    publish = { published += it }
                )
            }.onFailure { errors += it }
        }
        newRefresh.start()
        waitUntilBlocked(newRefresh)

        // 旧刷新恢复。
        resumeOld.countDown()
        oldRefresh.join(5_000)
        newRefresh.join(5_000)

        assertEquals(emptyList<Throwable>(), errors.toList())
        val latest = WidgetFaceReader.current(prefs, clock)
        assertEquals(PunchWidgetFace.Stamps.Leave, latest.stamps)
        assertEquals(2, published.size)
        assertEquals(PunchWidgetFace.Stamps.Pair(morningStamped = false, eveningStamped = false), published[0].stamps)
        assertEquals("最终发布的卡面必须等于最新数据算出的卡面", latest, published.last())
    }

    @Test
    fun publishedFaceReflectsDataAtLockTime() {
        val prefs = MemoryPrefs(state = PunchState(today, listOf(1_000L), emptyList()))
        var slot: PunchWidgetFace? = null

        WidgetPublishChannel.publish(read = { WidgetFaceReader.current(prefs, clock) }, publish = { slot = it })

        assertEquals(PunchWidgetFace.Stamps.Pair(morningStamped = true, eveningStamped = false), slot?.stamps)
    }

    @Test
    fun readerRollsOverToNewDayWithoutYesterdayStamps() {
        val prefs = MemoryPrefs(state = PunchState(LocalDate.of(2026, 6, 18), listOf(1_000L), listOf(2_000L)))

        val face = WidgetFaceReader.current(prefs, clock)

        assertEquals(PunchWidgetFace.Stamps.Pair(morningStamped = false, eveningStamped = false), face.stamps)
        assertEquals(today, prefs.getState().stateDate)
    }

    @Test
    fun widgetLockIsNotTheDataLock() {
        val prefs = MemoryPrefs(state = PunchState.empty(today))
        var heldDataLockWhilePublishing = true

        WidgetPublishChannel.publish(
            read = { Thread.holdsLock(prefs.dataLock) },
            publish = { heldDataLockWhilePublishing = it }
        )

        assertEquals(false, heldDataLockWhilePublishing)
        assertNotSame(prefs.dataLock, WidgetPublishChannel)
    }

    private fun waitUntilBlocked(thread: Thread) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (thread.state != Thread.State.BLOCKED) {
            check(thread.isAlive) { "new refresh finished before old one resumed: lock did not serialize" }
            check(System.nanoTime() < deadline) { "new refresh never blocked on the widget lock" }
            Thread.sleep(5)
        }
    }
}
