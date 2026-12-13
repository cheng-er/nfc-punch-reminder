package com.cheng.punchreminder.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cheng.punchreminder.data.DiagnosticLog
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 诊断日志全屏页:新的在前,每条 "MM-dd HH:mm:ss · tag · msg"。
 * 右上角"复制全部"(剪贴板)和"清空"。只读诊断文件,不进备份。
 */
@Composable
internal fun DiagnosticLogScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val diagnosticLog = remember { DiagnosticLog(context) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var copied by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val entries by produceState(initialValue = emptyList<DiagnosticLog.Entry>(), refreshTick) {
        value = withContext(Dispatchers.IO) { diagnosticLog.snapshot() }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onClose) { Text("返回") }
                    Text(
                        "诊断日志",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium
                    )
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(entries.joinToString("\n") { formatEntry(it) }))
                            copied = true
                        },
                        enabled = entries.isNotEmpty()
                    ) { Text("复制全部") }
                    TextButton(
                        onClick = {
                            diagnosticLog.clear()
                            copied = false
                            refreshTick++
                        },
                        enabled = entries.isNotEmpty()
                    ) { Text("清空") }
                }
                if (copied) {
                    HintText("已复制到剪贴板", modifier = Modifier.padding(horizontal = 16.dp))
                }
                if (entries.isEmpty()) {
                    HintText("暂无日志", modifier = Modifier.padding(16.dp))
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        items(entries) { entry ->
                            Text(
                                text = formatEntry(entry),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private val ENTRY_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")

private fun formatEntry(entry: DiagnosticLog.Entry): String {
    val time = Instant.ofEpochMilli(entry.atMillis)
        .atZone(ZoneId.systemDefault())
        .format(ENTRY_TIME_FORMATTER)
    return "$time · ${entry.tag} · ${entry.msg}"
}
