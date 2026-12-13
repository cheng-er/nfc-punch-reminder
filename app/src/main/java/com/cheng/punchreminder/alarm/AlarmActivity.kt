package com.cheng.punchreminder.alarm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.cheng.punchreminder.data.PunchSettings
import com.cheng.punchreminder.data.SharedPrefs
import com.cheng.punchreminder.data.Slot
import com.cheng.punchreminder.data.WorkSchedule
import com.cheng.punchreminder.detection.PunchRecorder
import com.cheng.punchreminder.service.CaptureService
import com.cheng.punchreminder.ui.TimeFormatters
import com.cheng.punchreminder.ui.rememberMinuteTicker
import com.cheng.punchreminder.ui.theme.PunchTheme
import com.cheng.punchreminder.widget.PunchWidget
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime

class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(enabled = true) {
                override fun handleOnBackPressed() = Unit
            }
        )

        val slot = Slot.fromName(intent.getStringExtra(AlarmScheduler.EXTRA_SLOT)) ?: Slot.MORNING
        val prefs = SharedPrefs(this)
        val settings = prefs.getSettings()
        val recorder = PunchRecorder(prefs, Clock.systemDefaultZone())
        val notifier = AlarmNotifier(this)

        setContent {
            PunchTheme {
                AlarmScreen(
                    slot = slot,
                    settings = settings,
                    onGoPunch = {
                        notifier.cancelAlarm()
                        // 与桌面组件同一条识别链路;不要打开钱包,否则识别期间会被当成一次刷卡。
                        ContextCompat.startForegroundService(
                            this@AlarmActivity,
                            CaptureService.intent(this@AlarmActivity)
                        )
                        finish()
                    },
                    onAlreadyPunched = {
                        recorder.markPunched(slot, Clock.systemDefaultZone().millis())
                        PunchWidget.refresh(this@AlarmActivity)
                        notifier.cancelAlarm()
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
private fun AlarmScreen(
    slot: Slot,
    settings: PunchSettings,
    onGoPunch: () -> Unit,
    onAlreadyPunched: () -> Unit
) {
    val now by rememberMinuteTicker()
    val businessDate = WorkSchedule.businessDate(now.toLocalDate(), now.hour * 60 + now.minute)
    val deadlineMinute = WorkSchedule.deadlineMinute(settings, slot, businessDate)
    val deadline = businessDate.atStartOfDay().plusMinutes(deadlineMinute.toLong())
    val minutesLeft = Duration.between(now.truncatedToMinute(), deadline).toMinutes()
    val overdue = minutesLeft < 0

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 32.dp)
        ) {
            Icon(
                Icons.Outlined.Alarm,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "${slot.label()}打卡",
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "还没有检测到刷卡",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
            Text(
                text = "截止 ${TimeFormatters.minuteOfDay(deadlineMinute)}",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = 32.dp)
            )
            Text(
                text = when {
                    overdue -> "已超过 ${-minutesLeft} 分钟"
                    minutesLeft == 0L -> "就是现在"
                    else -> "还剩 $minutesLeft 分钟"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.weight(1f))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onGoPunch,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 76.dp),
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    ButtonLabel("去刷卡", "停止响铃，开始 3 分钟识别", MaterialTheme.colorScheme.onPrimary)
                }
                FilledTonalButton(
                    onClick = onAlreadyPunched,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 76.dp),
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                ) {
                    ButtonLabel("我已刷过", "补记一次刷卡", MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
    }
}

@Composable
private fun ButtonLabel(title: String, subtitle: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = color.copy(alpha = 0.8f))
    }
}

private fun LocalDateTime.truncatedToMinute(): LocalDateTime = withSecond(0).withNano(0)
