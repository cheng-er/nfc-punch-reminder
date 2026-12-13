package com.cheng.punchreminder.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cheng.punchreminder.data.LeavePeriod
import com.cheng.punchreminder.data.LeaveType
import com.cheng.punchreminder.data.WorkSchedule
import com.cheng.punchreminder.ui.theme.statusColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
internal fun SettingsTab(state: MainUiState, actions: MainActions, system: SystemActions) {
    PageTitle(title = "设置")
    TimeSection(state, actions)
    SectionCard("工作日") {
        WorkdaySelector(state.settings.workdays, actions::toggleWorkday)
    }
    AlarmSection(state, actions)
    LeaveSection(state, actions)
    CalibrationSection(state, actions)
    DataSection(state, actions, system)
}

// ---------- 时间 ----------

private enum class DeadlineTarget { MORNING, EVENING }

@Composable
private fun TimeSection(state: MainUiState, actions: MainActions) {
    val settings = state.settings
    var editing by rememberSaveable { mutableStateOf<DeadlineTarget?>(null) }
    SectionCard("时间") {
        TimeRow(
            label = "上班截止",
            note = "周一至周六；周日固定 ${TimeFormatters.minuteOfDay(WorkSchedule.SUNDAY_MORNING_DEADLINE_MIN)}",
            minutes = settings.morningDeadlineMin,
            onClick = { editing = DeadlineTarget.MORNING }
        )
        TimeRow(
            label = "下班截止",
            note = "每天",
            minutes = settings.eveningDeadlineMin,
            onClick = { editing = DeadlineTarget.EVENING }
        )
        MinuteStepper(
            label = "上班提前提醒",
            minutes = settings.morningPreNotifyMin,
            max = state.limits.morningPreNotifyMax,
            onChange = actions::updateMorningPreNotifyMin
        )
        MinuteStepper(
            label = "下班提前提醒",
            minutes = settings.eveningPreNotifyMin,
            max = state.limits.eveningPreNotifyMax,
            onChange = actions::updateEveningPreNotifyMin
        )
        HintText("刷卡前点一下桌面组件，会开启 3 分钟识别。")
    }

    editing?.let { target ->
        PunchTimePickerDialog(
            title = if (target == DeadlineTarget.MORNING) "上班截止时间" else "下班截止时间",
            initialMinute = if (target == DeadlineTarget.MORNING) settings.morningDeadlineMin else settings.eveningDeadlineMin,
            onDismiss = { editing = null },
            onConfirm = { minute ->
                if (target == DeadlineTarget.MORNING) {
                    actions.updateMorningDeadline(minute)
                } else {
                    actions.updateEveningDeadline(minute)
                }
                editing = null
            }
        )
    }
}

@Composable
private fun TimeRow(label: String, note: String, minutes: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            HintText(note)
        }
        FilledTonalButton(
            onClick = onClick,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text(TimeFormatters.minuteOfDay(minutes), fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun MinuteStepper(label: String, minutes: Int, max: Int, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(
            text = if (minutes == 0) "关闭" else "$minutes 分钟",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
        OutlinedButton(
            onClick = { onChange((minutes - 5).coerceAtLeast(0)) },
            enabled = minutes > 0,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) { Text("-5") }
        OutlinedButton(
            onClick = { onChange((minutes + 5).coerceAtMost(max)) },
            enabled = minutes < max,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) { Text("+5") }
    }
}

@Composable
private fun WorkdaySelector(workdays: Set<Int>, onToggleWorkday: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        (1..7).forEach { day ->
            FilterChip(
                modifier = Modifier.weight(1f),
                selected = day in workdays,
                onClick = { onToggleWorkday(day) },
                label = {
                    Text(
                        DateLabels.WEEKDAY_SHORT[day - 1],
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            )
        }
    }
}

// ---------- 闹铃 ----------

@Composable
private fun AlarmSection(state: MainUiState, actions: MainActions) {
    SectionCard("闹铃") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("强闹铃", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = state.settings.alarmStrong, onCheckedChange = actions::updateAlarmStrong)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SubsectionLabel("诊断")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = actions::rescheduleAlarms) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("重新排程")
            }
            TextButton(onClick = actions::testAlarm) {
                Icon(Icons.Outlined.Alarm, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("测试闹铃")
            }
        }
    }
}

// ---------- 休假 ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LeaveSection(state: MainUiState, actions: MainActions) {
    var showRangePicker by rememberSaveable { mutableStateOf(false) }
    var pendingStart by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var pendingEnd by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var showEnded by rememberSaveable { mutableStateOf(false) }
    val (ended, current) = state.leaves.partition { it.end.isBefore(state.today) }

    SectionCard("休假") {
        if (state.leaves.isEmpty()) {
            HintText("休假期间不会提醒刷卡。")
        }
        current.forEach { LeaveRow(it, state.today, actions::removeLeave) }
        if (ended.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { showEnded = !showEnded }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "已结束 ${ended.size} 条",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    if (showEnded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (showEnded) "收起已结束的休假" else "展开已结束的休假",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = showEnded, enter = fadeIn(), exit = fadeOut()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ended.forEach { LeaveRow(it, state.today, actions::removeLeave) }
                }
            }
        }
        TextButton(
            onClick = { showRangePicker = true },
            contentPadding = PaddingValues(horizontal = 0.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("添加休假")
        }
    }

    if (showRangePicker) {
        val todayMillis = state.today.toUtcMillis()
        val rangeState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = todayMillis,
            initialDisplayedMonthMillis = todayMillis
        )
        DatePickerDialog(
            onDismissRequest = { showRangePicker = false },
            confirmButton = {
                TextButton(
                    enabled = rangeState.selectedStartDateMillis != null,
                    onClick = {
                        val start = rangeState.selectedStartDateMillis?.toUtcDate()
                        if (start != null) {
                            pendingStart = start
                            pendingEnd = rangeState.selectedEndDateMillis?.toUtcDate() ?: start
                        }
                        showRangePicker = false
                    }
                ) { Text("下一步") }
            },
            dismissButton = {
                TextButton(onClick = { showRangePicker = false }) { Text("取消") }
            }
        ) {
            DateRangePicker(
                state = rangeState,
                modifier = Modifier.weight(1f),
                title = {
                    Text(
                        "选择休假日期",
                        modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                    )
                },
                showModeToggle = false
            )
        }
    }

    val start = pendingStart
    val end = pendingEnd
    if (start != null && end != null) {
        LeaveReasonDialog(
            rangeLabel = DateLabels.leaveRange(LeavePeriod("", start, end, LeaveType.LEAVE), state.today),
            onDismiss = {
                pendingStart = null
                pendingEnd = null
            },
            onConfirm = { type ->
                actions.addLeave(start, end, type)
                pendingStart = null
                pendingEnd = null
            }
        )
    }
}

@Composable
private fun LeaveReasonDialog(rangeLabel: String, onDismiss: () -> Unit, onConfirm: (LeaveType) -> Unit) {
    var selectedType by rememberSaveable { mutableStateOf(LeaveType.LEAVE) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择原因") },
        text = {
            Column {
                HintText(rangeLabel, modifier = Modifier.padding(bottom = 8.dp))
                LeaveType.entries.forEach { type ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = selectedType == type,
                                role = Role.RadioButton,
                                onClick = { selectedType = type }
                            )
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selectedType == type, onClick = null)
                        Spacer(modifier = Modifier.width(12.dp))
                        Icon(type.icon(), contentDescription = null, tint = MaterialTheme.statusColors.leave)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(type.label())
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selectedType) }) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun LeaveRow(leave: LeavePeriod, today: LocalDate, onRemove: (String) -> Unit) {
    val ended = leave.end.isBefore(today)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            leave.type.icon(),
            contentDescription = null,
            tint = if (ended) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.statusColors.leave,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                DateLabels.leaveRange(leave, today),
                style = MaterialTheme.typography.bodyLarge,
                color = if (ended) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
            HintText(leave.type.label())
        }
        IconButton(onClick = { onRemove(leave.id) }) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = "删除休假 ${DateLabels.leaveRange(leave, today)}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toUtcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

// ---------- 钱包识别 ----------

@Composable
private fun CalibrationSection(state: MainUiState, actions: MainActions) {
    val walletPackage = state.settings.walletPackage
    SectionCard("钱包识别") {
        SubsectionLabel("当前钱包")
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppIcon(walletPackage)
            Text(
                text = when {
                    walletPackage.isBlank() -> "未设置"
                    else -> state.walletAppLabel ?: walletPackage
                },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SubsectionLabel("重新识别")
        CalibrationStep(1, "点下方\"开始识别\"")
        CalibrationStep(2, "去刷一次卡")
        CalibrationStep(3, "回到这里，在列表中选择你的钱包")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = actions::startCalibration) { Text("开始识别") }
            TextButton(onClick = actions::testWalletPackage) { Text("检查能否识别") }
        }

        if (state.calibrationCandidates.isNotEmpty()) {
            SubsectionLabel("最近打开的应用")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.calibrationCandidates.forEach { candidate ->
                    CandidateRow(
                        candidate = candidate,
                        selected = candidate.packageName == walletPackage,
                        onClick = { actions.selectWalletPackage(candidate.packageName) }
                    )
                }
            }
        }

        state.lastTestResult?.let { result ->
            val ok = result is CalibrationTestResult.Detected
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                    contentDescription = null,
                    tint = if (ok) MaterialTheme.statusColors.done else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = when (result) {
                        is CalibrationTestResult.Detected -> "识别正常：最近检测到钱包被打开"
                        is CalibrationTestResult.NotDetected -> "最近没有检测到钱包被打开，请刷一次卡后再检查"
                        is CalibrationTestResult.CannotTest -> result.reason
                    },
                    color = if (ok) MaterialTheme.statusColors.done else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun CalibrationStep(index: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "$index",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CandidateRow(candidate: AppCandidate, selected: Boolean, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AppIcon(candidate.packageName)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    candidate.label ?: candidate.packageName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
                if (candidate.label != null) {
                    HintText(candidate.packageName)
                }
            }
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "当前选中",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

// ---------- 数据 ----------

@Composable
private fun DataSection(state: MainUiState, actions: MainActions, system: SystemActions) {
    var showDiagnosticLog by rememberSaveable { mutableStateOf(false) }
    SectionCard("数据") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { system.createBackupDocument(backupFileName()) }) {
                Text("导出备份")
            }
            OutlinedButton(onClick = system::openBackupDocument) {
                Text("导入备份")
            }
        }
        HintText("备份包含刷卡记录、休假和作息设置。")
        TextButton(
            onClick = { showDiagnosticLog = true },
            contentPadding = PaddingValues(horizontal = 0.dp)
        ) {
            Text("诊断日志")
        }
    }

    state.importPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = actions::cancelImport,
            title = { Text("导入备份") },
            text = {
                Text("将合并 ${preview.days} 天记录（${preview.punches} 次刷卡）、${preview.leaves} 条休假，并覆盖作息设置。")
            },
            confirmButton = {
                TextButton(onClick = actions::confirmImport) { Text("导入") }
            },
            dismissButton = {
                TextButton(onClick = actions::cancelImport) { Text("取消") }
            }
        )
    }

    if (showDiagnosticLog) {
        DiagnosticLogScreen(onClose = { showDiagnosticLog = false })
    }
}

private fun backupFileName(): String {
    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
    return "punch-backup-$stamp.json"
}
