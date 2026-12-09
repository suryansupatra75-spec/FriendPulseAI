package com.friendpulse.ai.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.friendpulse.ai.ui.screens.AgentsScreen
import com.friendpulse.ai.ui.screens.AiCallScreen
import com.friendpulse.ai.ui.screens.ConversationsScreen
import com.friendpulse.ai.ui.screens.FriendChatScreen
import com.friendpulse.ai.ui.screens.HomeScreen
import com.friendpulse.ai.ui.screens.SettingsScreen

@Composable
fun FriendPulseRoot(
    viewModel: MainViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = remember(context) { context.findLifecycleOwner() }

    DisposableEffect(lifecycleOwner) {
        val owner = lifecycleOwner ?: return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
            viewModel.consumeSnackbar()
        }
    }

    if (uiState.isInLiveCall) {
        BackHandler {
            viewModel.endLiveCall()
        }
        AiCallScreen(uiState = uiState, viewModel = viewModel)
        return
    }

    BackHandler(enabled = uiState.activeTab == AppTab.CHATS && uiState.selectedThreadId != null) {
        viewModel.closeThread()
    }

    val unreadChatsCount = remember(uiState.threads) {
        uiState.threads.sumOf { it.unreadCount }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                AppTab.entries.forEach { tab ->
                    val selected = uiState.activeTab == tab
                    val icon = tabIcon(tab = tab, selected = selected)
                    val badgeCount = when (tab) {
                        AppTab.HOME -> uiState.pendingDrafts.size
                        AppTab.CHATS -> unreadChatsCount
                        else -> 0
                    }

                    NavigationBarItem(
                        selected = selected,
                        onClick = { viewModel.selectTab(tab) },
                        icon = {
                            if (badgeCount > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge {
                                            Text(text = if (badgeCount > 99) "99+" else badgeCount.toString())
                                        }
                                    }
                                ) {
                                    Icon(imageVector = icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(imageVector = icon, contentDescription = tab.label)
                            }
                        },
                        label = {
                            Text(
                                text = tab.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            Crossfade(
                targetState = uiState.activeTab,
                animationSpec = tween(durationMillis = 220),
                label = "tabCrossfade"
            ) { targetTab ->
                when (targetTab) {
                    AppTab.HOME -> HomeScreen(uiState = uiState, viewModel = viewModel)
                    AppTab.CHATS -> ConversationsScreen(uiState = uiState, viewModel = viewModel)
                    AppTab.FRIEND_AI -> FriendChatScreen(uiState = uiState, viewModel = viewModel)
                    AppTab.AGENTS -> AgentsScreen(uiState = uiState, viewModel = viewModel)
                    AppTab.SETTINGS -> SettingsScreen(uiState = uiState, viewModel = viewModel)
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean): ImageVector = when (tab) {
    AppTab.HOME -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
    AppTab.CHATS -> if (selected) Icons.Filled.Forum else Icons.Outlined.Forum
    AppTab.FRIEND_AI -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
    AppTab.AGENTS -> if (selected) Icons.Filled.SmartToy else Icons.Outlined.SmartToy
    AppTab.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
}

private tailrec fun Context.findLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findLifecycleOwner()
    else -> null
}
