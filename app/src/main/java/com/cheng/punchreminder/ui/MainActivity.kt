package com.cheng.punchreminder.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import com.cheng.punchreminder.permissions.LaunchManagement
import com.cheng.punchreminder.permissions.LaunchManagement.toIntent
import com.cheng.punchreminder.permissions.Permissions
import com.cheng.punchreminder.ui.theme.PunchTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private lateinit var permissions: Permissions

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refresh()
    }

    private val exportDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup { text -> writeText(uri, text) }
        }
    }

    private val importDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                val text = readText(uri)
                withContext(Dispatchers.Main) { viewModel.previewImport(text) }
            }
        }
    }

    private fun writeText(uri: Uri, text: String): Boolean {
        return runCatching {
            contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(text) } != null
        }.getOrDefault(false)
    }

    private fun readText(uri: Uri): String? {
        return runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
    }

    private val systemActions = object : SystemActions {
        override fun openUsageAccess() = startActivity(permissions.usageAccessSettingsIntent())
        override fun openExactAlarm() = startActivity(permissions.exactAlarmSettingsIntent())
        override fun openNotifications() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                startActivity(permissions.notificationSettingsIntent())
            }
        }
        override fun openFullScreen() = startActivity(permissions.fullScreenIntentSettingsIntent())
        override fun openBattery() = startActivity(permissions.batteryOptimizationIntent())
        override fun openAccessibility() = startActivity(permissions.accessibilitySettingsIntent())
        override fun openOverlay() = startActivity(permissions.overlaySettingsIntent())
        override fun openLaunchManagement() {
            for (target in LaunchManagement.targets(packageName)) {
                try {
                    startActivity(target.toIntent())
                    return
                } catch (_: ActivityNotFoundException) {
                    // 换下一个候选。
                } catch (_: SecurityException) {
                    // 换下一个候选。
                }
            }
        }
        override fun createBackupDocument(suggestedName: String) {
            exportDocumentLauncher.launch(suggestedName)
        }
        override fun openBackupDocument() {
            importDocumentLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        permissions = Permissions(this)

        setContent {
            PunchTheme {
                MainScreen(
                    state = viewModel.uiState,
                    actions = viewModel,
                    system = systemActions
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }
}
