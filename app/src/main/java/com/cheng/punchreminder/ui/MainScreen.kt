package com.cheng.punchreminder.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

@Composable
internal fun MainScreen(
    state: MainUiState,
    actions: MainActions,
    system: SystemActions
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    // 每个标签页各自一份滚动状态,切换后回来仍在原位置。
    val scrollStates = listOf(rememberScrollState(), rememberScrollState(), rememberScrollState())
    val snackbarHostState = remember { SnackbarHostState() }

    UserMessageEffect(state.userMessage, snackbarHostState, actions)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                val isError = (data.visuals as? UserMessageVisuals)?.isError == true
                Snackbar(
                    snackbarData = data,
                    shape = CardShape,
                    containerColor = if (isError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.inverseSurface
                    },
                    contentColor = if (isError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.inverseOnSurface
                    },
                    actionColor = if (isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.inversePrimary
                    }
                )
            }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                TABS.forEachIndexed { index, tab ->
                    val selected = selectedTab == index
                    NavigationBarItem(
                        selected = selected,
                        onClick = { selectedTab = index },
                        icon = {
                            Icon(
                                if (selected) tab.selectedIcon else tab.icon,
                                contentDescription = null
                            )
                        },
                        label = { Text(tab.title) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Crossfade(
            targetState = selectedTab,
            modifier = Modifier.padding(innerPadding),
            label = "tab"
        ) { tab ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollStates[tab])
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (tab) {
                    0 -> TodayTab(state = state, actions = actions, system = system)
                    1 -> RecordsTab(state = state, actions = actions)
                    else -> SettingsTab(state = state, actions = actions, system = system)
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

/** 以 [UserMessage.id] 为准展示提示条;展示结束(含超时)或点了动作后回调 ViewModel。 */
@Composable
private fun UserMessageEffect(
    message: UserMessage?,
    snackbarHostState: SnackbarHostState,
    actions: MainActions
) {
    val currentMessage by rememberUpdatedState(message)
    LaunchedEffect(message?.id) {
        val shown = currentMessage ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            UserMessageVisuals(
                message = shown.text,
                actionLabel = shown.actionLabel,
                isError = shown.isError,
                duration = if (shown.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
        )
        if (result == SnackbarResult.ActionPerformed) {
            actions.onMessageAction(shown.id)
        } else {
            actions.onMessageShown(shown.id)
        }
    }
}

private class UserMessageVisuals(
    override val message: String,
    override val actionLabel: String?,
    val isError: Boolean,
    override val duration: SnackbarDuration
) : SnackbarVisuals {
    override val withDismissAction: Boolean = false
}

private data class TabItem(
    val title: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector
)

private val TABS = listOf(
    TabItem("今日", Icons.Outlined.WbSunny, Icons.Filled.WbSunny),
    TabItem("记录", Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth),
    TabItem("设置", Icons.Outlined.Settings, Icons.Filled.Settings)
)
