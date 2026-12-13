package com.cheng.punchreminder.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.data.WorkSchedule
import com.cheng.punchreminder.ui.theme.statusColors
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

@Composable
internal fun RecordsTab(state: MainUiState, actions: MainActions) {
    PageTitle(title = "记录")
    SectionCard(title = null) {
        MonthHeader(state, actions)
        MonthSummaryRow(state.monthSummary)
        CalendarPager(state, actions)
    }
    SelectedDayDetail(state, actions)
}

// ---------- 月历 ----------

@Composable
private fun MonthHeader(state: MainUiState, actions: MainActions) {
    val month = state.displayedMonth
    val showTodayButton = month != YearMonth.from(state.today) || state.selectedDate != state.today
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = monthTitle(month, state.today),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 4.dp)
        )
        if (showTodayButton) {
            TextButton(onClick = actions::goToToday, modifier = Modifier.padding(start = 4.dp)) {
                Text("今天")
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        IconButton(onClick = actions::prevMonth) {
            Icon(Icons.Filled.ChevronLeft, contentDescription = "上个月")
        }
        IconButton(onClick = actions::nextMonth) {
            Icon(Icons.Filled.ChevronRight, contentDescription = "下个月")
        }
    }
}

private fun monthTitle(month: YearMonth, today: LocalDate): String =
    if (month.year == today.year) "${month.monthValue}月" else "${month.year}年${month.monthValue}月"

/** 月份统计,圆点兼作图例。 */
@Composable
private fun MonthSummaryRow(summary: MonthSummary) {
    val colors = MaterialTheme.statusColors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SummaryItem("完成", summary.done, colors.done)
        SummaryItem("部分", summary.partial, colors.partial)
        SummaryItem("漏刷", summary.missed, colors.missed)
        SummaryItem("休假", summary.leave, colors.leave)
    }
}

@Composable
private fun SummaryItem(label: String, count: Int, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            "$label $count",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 左右滑动切换月份;切换时淡入淡出。 */
@Composable
private fun CalendarPager(state: MainUiState, actions: MainActions) {
    val swipeThresholdPx = with(LocalDensity.current) { 56.dp.toPx() }
    val currentActions by rememberUpdatedState(actions)
    Column(
        modifier = Modifier.pointerInput(swipeThresholdPx) {
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragEnd = {
                    when {
                        total > swipeThresholdPx -> currentActions.prevMonth()
                        total < -swipeThresholdPx -> currentActions.nextMonth()
                    }
                    total = 0f
                },
                onDragCancel = { total = 0f },
                onHorizontalDrag = { change, dragAmount ->
                    change.consume()
                    total += dragAmount
                }
            )
        },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        WeekdayHeader()
        Crossfade(targetState = state.displayedMonth, label = "month") { month ->
            CalendarGrid(month = month, state = state, onSelectDate = actions::selectDate)
        }
    }
}

@Composable
private fun WeekdayHeader() {
    Row(modifier = Modifier.fillMaxWidth()) {
        DateLabels.WEEKDAY_SHORT.forEach {
            Text(
                text = it,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CalendarGrid(
    month: YearMonth,
    state: MainUiState,
    onSelectDate: (LocalDate) -> Unit
) {
    val firstOffset = month.atDay(1).dayOfWeek.value - 1
    val rows = (firstOffset + month.lengthOfMonth() + 6) / 7
    Column {
        repeat(rows) { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                repeat(7) { col ->
                    val day = row * 7 + col - firstOffset + 1
                    if (day in 1..month.lengthOfMonth()) {
                        val date = month.atDay(day)
                        DayCell(
                            date = date,
                            status = state.monthStatuses[date] ?: CalendarDayStatus.FUTURE,
                            selected = state.selectedDate == date,
                            isToday = state.today == date,
                            onClick = { onSelectDate(date) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    status: CalendarDayStatus,
    selected: Boolean,
    isToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val description = buildString {
        append(DateLabels.monthDay(date))
        if (isToday) append("，今天")
        append("，")
        append(status.spokenLabel())
    }
    val dot = status.dotColor()
    Column(
        modifier = modifier
            .aspectRatio(1f)
            .clip(CircleShape)
            .clickable(onClickLabel = "查看这一天", role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                this.selected = selected
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isToday || selected) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    selected -> MaterialTheme.colorScheme.onPrimary
                    isToday -> MaterialTheme.colorScheme.primary
                    status == CalendarDayStatus.FUTURE -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
        }
        Box(
            modifier = Modifier
                .padding(top = 3.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(dot ?: Color.Transparent)
        )
    }
}

private fun CalendarDayStatus.spokenLabel(): String = when (this) {
    CalendarDayStatus.DONE -> "已完成"
    CalendarDayStatus.PARTIAL -> "部分完成"
    CalendarDayStatus.MISSED -> "漏刷"
    CalendarDayStatus.LEAVE -> "休假"
    CalendarDayStatus.OTHER -> "不用刷卡"
    CalendarDayStatus.REST -> "休息日"
    CalendarDayStatus.TODAY_PENDING -> "待打卡"
    CalendarDayStatus.FUTURE -> "未到"
}

@Composable
private fun CalendarDayStatus.dotColor(): Color? {
    val colors = MaterialTheme.statusColors
    return when (this) {
        CalendarDayStatus.DONE -> colors.done
        CalendarDayStatus.PARTIAL -> colors.partial
        CalendarDayStatus.MISSED -> colors.missed
        CalendarDayStatus.LEAVE,
        CalendarDayStatus.OTHER -> colors.leave
        CalendarDayStatus.REST,
        CalendarDayStatus.TODAY_PENDING,
        CalendarDayStatus.FUTURE -> null
    }
}

// ---------- 当天详情 ----------

@Composable
private fun SelectedDayDetail(state: MainUiState, actions: MainActions) {
    val date = state.selectedDate
    val isFuture = date.isAfter(state.today)
    val leave = state.leaves.firstOrNull { it.covers(date) }
    val isRestDay = date.dayOfWeek.value !in state.settings.workdays
    // 今天的刷卡以 state.state 为准(可能尚未写入 history)。
    val punches = if (date == state.today && state.state.stateDate == date) {
        DayRecord.from(state.state).allPunches()
    } else {
        state.history[date]?.allPunches().orEmpty()
    }
    var showAddDialog by rememberSaveable(date) { mutableStateOf(false) }

    SectionCard(title = DateLabels.monthDayWeek(date, state.today)) {
        when {
            leave != null -> DayTag(leave.type.icon(), leave.type.label(), MaterialTheme.statusColors.leave)
            isRestDay && !isFuture -> DayTag(Icons.Filled.Weekend, "休息日", MaterialTheme.statusColors.rest)
        }
        when {
            isFuture -> HintText("这一天还没到。")
            punches.isEmpty() -> Text(
                text = if (date == state.today) "今天还没有刷卡" else "没有刷卡记录",
                style = MaterialTheme.typography.bodyMedium,
                color = if (leave == null && !isRestDay && date != state.today) {
                    MaterialTheme.statusColors.missed
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            else -> Column {
                punches.forEach { punch ->
                    PunchRow(punch, onDelete = { actions.removePunch(date, punch) })
                }
            }
        }
        if (!isFuture) {
            TextButton(
                onClick = { showAddDialog = true },
                contentPadding = PaddingValues(horizontal = 0.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("补记一次刷卡")
            }
        }
    }

    if (showAddDialog && !isFuture) {
        AddPunchDialog(
            state = state,
            date = date,
            onDismiss = { showAddDialog = false },
            onConfirm = { minute, bucket ->
                actions.addManualPunch(date, minute, bucket)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun DayTag(icon: ImageVector, text: String, tint: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = tint)
    }
}

/** 补记:24 小时制时间 + 上班/下班/其他;分类默认跟随时间,用户手动选过后不再自动改。 */
@Composable
private fun AddPunchDialog(
    state: MainUiState,
    date: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (Int, PunchBucket) -> Unit
) {
    var manualBucket by rememberSaveable { mutableStateOf<PunchBucket?>(null) }
    val initialMinute = remember { LocalTime.now().let { it.hour * 60 + it.minute } }
    PunchTimePickerDialog(
        title = "补记 ${DateLabels.monthDayWeek(date, state.today)}",
        initialMinute = initialMinute,
        onDismiss = onDismiss,
        onConfirm = { minute ->
            onConfirm(minute, manualBucket ?: WorkSchedule.classifyForRecord(state.settings, date, minute * 60))
        }
    ) { minute ->
        val selected = manualBucket ?: WorkSchedule.classifyForRecord(state.settings, date, minute * 60)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            PunchBucket.entries.forEach { bucket ->
                Row(
                    modifier = Modifier
                        .selectable(
                            selected = selected == bucket,
                            role = Role.RadioButton,
                            onClick = { manualBucket = bucket }
                        )
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = selected == bucket, onClick = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(bucket.label(), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        if (minute < WorkSchedule.DAY_ROLLOVER_MIN) {
            val rollover = LocalTime.ofSecondOfDay(WorkSchedule.DAY_ROLLOVER_MIN * 60L)
            HintText("$rollover 前的时间记为这一天的次日凌晨。")
        }
    }
}
