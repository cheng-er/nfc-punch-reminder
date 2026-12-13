package com.cheng.punchreminder.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cheng.punchreminder.data.DayRecord
import com.cheng.punchreminder.data.Punch
import com.cheng.punchreminder.data.PunchBucket
import com.cheng.punchreminder.ui.theme.statusColors

@Composable
internal fun TodayTab(state: MainUiState, actions: MainActions, system: SystemActions) {
    val permissions = permissionItems(state.permissionState, system, actions)
    val requiredMissing = permissions.any { it.required && !it.enabled }

    PageTitle(title = "今日", subtitle = DateLabels.monthDayWeek(state.today))
    state.scheduleIssue?.let { ScheduleIssueBanner(it) }
    if (requiredMissing) PermissionCard(permissions)
    TodayHeroCard(state)
    NextReminderCard(state.nextReminder)
    if (!requiredMissing) PermissionCard(permissions)
}

@Composable
private fun ScheduleIssueBanner(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CardShape,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
            Column(modifier = Modifier.weight(1f)) {
                Text("提醒可能不会响", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// ---------- 头卡 ----------

@Composable
private fun TodayHeroCard(state: MainUiState) {
    val punches = DayRecord.from(state.state).allPunches()
    SectionCard(title = null) {
        Crossfade(targetState = state.todayKind, label = "todayKind") { kind ->
            when (kind) {
                TodayKind.Workday -> WorkdayHero(state, punches)
                TodayKind.RestDay -> NonWorkHero(
                    icon = Icons.Filled.Weekend,
                    tint = MaterialTheme.statusColors.rest,
                    headline = "今天休息",
                    detail = "今天不会提醒刷卡。",
                    punches = punches
                )
                is TodayKind.OnLeave -> NonWorkHero(
                    icon = kind.type.icon(),
                    tint = MaterialTheme.statusColors.leave,
                    headline = "休假中",
                    detail = "${kind.type.label()} · 今天不会提醒刷卡。",
                    punches = punches
                )
            }
        }
    }
}

@Composable
private fun WorkdayHero(state: MainUiState, punches: List<Punch>) {
    val morning = state.state.morningPunched
    val evening = state.state.eveningPunched
    val headline = when {
        morning && evening -> "今天的卡都打好了"
        !morning && !evening -> "今天还没打卡"
        morning -> "上班卡已打，记得打下班卡"
        else -> "下班卡已打，上班卡没有记录"
    }
    // 两格只展示上班最早一次、下班最晚一次;其余刷卡列在下方,不重复。
    val shownInSlots = buildSet {
        punches.firstOrNull { it.bucket == PunchBucket.MORNING && it.timeMillis == state.state.morningPunchTime }
            ?.let(::add)
        punches.lastOrNull { it.bucket == PunchBucket.EVENING && it.timeMillis == state.state.eveningPunchTime }
            ?.let(::add)
    }
    val extraPunches = punches.filterNot { it in shownInSlots }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SlotStatus(
                modifier = Modifier.weight(1f),
                label = "上班",
                punched = morning,
                time = TimeFormatters.epochMillis(state.state.morningPunchTime)
            )
            SlotStatus(
                modifier = Modifier.weight(1f),
                label = "下班",
                punched = evening,
                time = TimeFormatters.epochMillis(state.state.eveningPunchTime)
            )
        }
        if (extraPunches.isNotEmpty()) {
            Column {
                SubsectionLabel("其他刷卡")
                extraPunches.forEach { PunchRow(it) }
            }
        }
    }
}

@Composable
private fun SlotStatus(modifier: Modifier, label: String, punched: Boolean, time: String) {
    val done = MaterialTheme.statusColors.done
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (punched) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (punched) done else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(28.dp)
        )
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = if (punched) time else "未刷",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (punched) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun NonWorkHero(
    icon: ImageVector,
    tint: Color,
    headline: String,
    detail: String,
    punches: List<Punch>
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(32.dp))
            Column {
                Text(headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                HintText(detail)
            }
        }
        if (punches.isNotEmpty()) {
            Column {
                SubsectionLabel("今天的刷卡")
                punches.forEach { PunchRow(it) }
            }
        }
    }
}

// ---------- 下一提醒 ----------

@Composable
private fun NextReminderCard(next: NextReminder?) {
    val now by rememberMinuteTicker()
    SectionCard(title = null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                if (next != null) Icons.Outlined.Alarm else Icons.Outlined.AlarmOff,
                contentDescription = null,
                tint = if (next != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                SubsectionLabel("下一次提醒")
                if (next == null) {
                    Text(
                        "没有待响的提醒",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    Text(
                        "${NextReminderText.dateLabel(now, next.at)} · ${next.slot.label()}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    val countdown = NextReminderText.countdown(now, next.at)
                    if (countdown.isNotBlank()) {
                        HintText(countdown)
                    }
                }
            }
        }
    }
}

// ---------- 权限 ----------

private data class PermissionItem(
    val label: String,
    val enabled: Boolean,
    val required: Boolean,
    val onOpen: () -> Unit,
    /** 系统查不到状态、只能由用户确认的项(如荣耀启动管理):非 null 时显示"我已设置"。 */
    val onConfirm: (() -> Unit)? = null,
    val description: String? = null
)

private fun permissionItems(
    p: PermissionState,
    system: SystemActions,
    actions: MainActions
): List<PermissionItem> = listOf(
    PermissionItem("使用情况访问", p.hasUsageAccess, true, system::openUsageAccess),
    PermissionItem("精确闹钟", p.canScheduleExactAlarms, true, system::openExactAlarm),
    PermissionItem("通知", p.hasPostNotifications, true, system::openNotifications),
    PermissionItem("全屏通知(锁屏弹闹铃)", p.canUseFullScreenIntent, true, system::openFullScreen),
    PermissionItem("忽略电池优化", p.isIgnoringBatteryOptimizations, false, system::openBattery),
    PermissionItem("无障碍实时检测", p.isAccessibilityEnabled, false, system::openAccessibility),
    PermissionItem("刷卡成功悬浮窗", p.canDrawOverlays, false, system::openOverlay),
    PermissionItem(
        label = "后台运行(荣耀启动管理)",
        enabled = p.launchManagementConfirmed,
        required = false,
        onOpen = system::openLaunchManagement,
        onConfirm = actions::confirmLaunchManagement,
        description = "设为手动管理，打开自动启动、关联启动、后台活动；并在多任务界面锁定本 App。" +
            "否则一键清理后提醒会失效。"
    )
)

@Composable
private fun PermissionCard(items: List<PermissionItem>) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val missing = items.filterNot { it.enabled }
    val requiredMissing = missing.any { it.required }
    val allReady = missing.isEmpty()

    SectionCard(title = null) {
        // 标题行:全部就绪时就是"权限已就绪"一行,点击展开。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (expanded) "收起" else "展开全部权限"
                ) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (allReady) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = when {
                    allReady -> MaterialTheme.statusColors.done
                    requiredMissing -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.statusColors.partial
                }
            )
            Text(
                text = when {
                    allReady -> "权限已就绪"
                    requiredMissing -> "有必需权限未开启"
                    else -> "建议开启以下权限"
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (requiredMissing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!allReady) {
            missing.forEach { PermissionLine(it) }
        }
        AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val rest = items.filter { it.enabled }
                if (rest.isNotEmpty() && !allReady) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                rest.forEach { PermissionLine(it) }
            }
        }
        if (!allReady && missing.size < items.size) {
            TextButton(
                onClick = { expanded = !expanded },
                contentPadding = PaddingValues(horizontal = 0.dp)
            ) {
                Text(if (expanded) "收起已开启的权限" else "查看全部权限")
            }
        }
    }
}

@Composable
private fun PermissionLine(item: PermissionItem) {
    val statusColor = when {
        item.enabled -> MaterialTheme.statusColors.done
        item.required -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.statusColors.partial
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (item.enabled) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = statusColor,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(item.label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = when {
                    item.enabled && item.onConfirm != null -> "已确认"
                    item.enabled -> "已开启"
                    item.required -> "必需"
                    else -> "建议"
                },
                color = statusColor,
                style = MaterialTheme.typography.bodySmall
            )
        }
        when {
            item.onConfirm != null && item.enabled -> TextButton(onClick = item.onOpen) { Text("重新设置") }
            item.onConfirm != null -> Unit
            !item.enabled -> FilledTonalButton(
                onClick = item.onOpen,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text("去开启")
            }
        }
    }
    val onConfirm = item.onConfirm
    if (onConfirm != null && !item.enabled) {
        Column(
            modifier = Modifier.padding(start = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item.description?.let { HintText(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = item.onOpen,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text("去设置")
                }
                TextButton(onClick = onConfirm) { Text("我已设置") }
            }
        }
    }
}
