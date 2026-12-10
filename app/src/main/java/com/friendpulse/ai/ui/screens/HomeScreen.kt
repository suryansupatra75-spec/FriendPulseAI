package com.friendpulse.ai.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.friendpulse.ai.model.ConnectedApp
import com.friendpulse.ai.model.FollowUpReminder
import com.friendpulse.ai.model.OrbVisualStyle
import com.friendpulse.ai.model.PendingDraft
import com.friendpulse.ai.model.QuickStatusMode
import com.friendpulse.ai.ui.AppTab
import com.friendpulse.ai.ui.MainUiState
import com.friendpulse.ai.ui.MainViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    var showAddAppDialog by remember { mutableStateOf(false) }
    var permissionsExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    val micCallPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startLiveCall()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Hero Status Card
        item {
            HeroStatusCard(
                uiState = uiState,
                onToggleMaster = viewModel::toggleMasterAutoReply,
                onToggleAutoSend = viewModel::toggleAutoSendGlobal,
                onOpenSettings = { viewModel.selectTab(AppTab.SETTINGS) }
            )
        }

        // 1b. Quick Jarvis Call CTA
        item {
            Button(
                onClick = {
                    val hasMic = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (hasMic) {
                        viewModel.startLiveCall()
                    } else {
                        micCallPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(vertical = 14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Filled.Call,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "📞 Call AI Friend (Jarvis Mode)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 2. Clean Collapsible Permissions Summary (shows only missing cards, or 1-line green pill when all 4 active)
        val allFourGranted = uiState.hasNotificationAccess &&
            uiState.isIgnoringBatteryOptimizations &&
            uiState.hasOverlayPermission &&
            uiState.hasAccessibilityAccess &&
            uiState.hasPostNotificationsPermission

        if (allFourGranted && !permissionsExpanded) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(999.dp))
                        .animateContentSize()
                        .clickable { permissionsExpanded = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "✓ All 4 System Permissions Active",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Text(
                            text = "Manage",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        } else {
            if (allFourGranted) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "System Permissions",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = { permissionsExpanded = false }) {
                            Text("Collapse")
                        }
                    }
                }
            }

            if (!uiState.hasNotificationAccess || !uiState.hasPostNotificationsPermission || permissionsExpanded) {
                item {
                    NotificationAccessCard(
                        hasNotificationAccess = uiState.hasNotificationAccess,
                        hasPostNotifications = uiState.hasPostNotificationsPermission,
                        onOpenNotificationSettings = viewModel::openNotificationSettings,
                        onOpenAppInfo = viewModel::openAppInfoSettings,
                        onRequestPostNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    )
                }
            }

            if (!uiState.isIgnoringBatteryOptimizations || permissionsExpanded) {
                item {
                    BatteryOptimizationCard(
                        isIgnoringBatteryOptimizations = uiState.isIgnoringBatteryOptimizations,
                        onOpenBatterySettings = viewModel::openBatteryOptimizationSettings
                    )
                }
            }

            if (!uiState.hasAccessibilityAccess || permissionsExpanded) {
                item {
                    ScreenControlAccessCard(
                        hasAccessibilityAccess = uiState.hasAccessibilityAccess,
                        onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                        onOpenAppInfo = viewModel::openAppInfoSettings
                    )
                }
            }
        }

        // 2c. Floating AI & Dynamic Island Card
        item {
            FloatingAiOverlayCard(
                hasOverlayPermission = uiState.hasOverlayPermission,
                floatingOverlayEnabled = uiState.settings.floatingOverlayEnabled,
                floatingIslandMode = uiState.settings.floatingIslandMode,
                orbVisualStyle = uiState.settings.orbVisualStyle,
                onOpenOverlaySettings = viewModel::openOverlaySettings,
                onToggleFloatingOverlay = viewModel::toggleFloatingOverlay,
                onSelectIslandMode = viewModel::setFloatingIslandMode,
                onSelectOrbStyle = viewModel::updateOrbVisualStyle
            )
        }

        // 2d. Quick Status Modes
        item {
            QuickStatusModesCard(
                activeMode = uiState.settings.quickStatusMode,
                onSelectStatus = viewModel::setQuickStatusMode
            )
        }

        // 2e. Follow-Up Reminders
        if (uiState.followUps.isNotEmpty()) {
            item {
                FollowUpRemindersCard(
                    followUps = uiState.followUps,
                    onMarkDone = viewModel::markFollowUpDone,
                    onDelete = viewModel::deleteFollowUp
                )
            }
        }

        // 3. Pending Reply Approvals
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pending Reply Approvals",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    color = if (uiState.pendingDrafts.isNotEmpty()) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "${uiState.pendingDrafts.size} waiting",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = if (uiState.pendingDrafts.isNotEmpty()) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        if (uiState.pendingDrafts.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "All caught up!",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Drafts appear here when an agent awaits your pick, or try the Live Simulator below.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            items(
                items = uiState.pendingDrafts,
                key = { it.id }
            ) { draft ->
                PendingDraftCard(
                    draft = draft,
                    isBusy = uiState.isBusy,
                    onApprove = { text -> viewModel.approveDraft(draft, text) },
                    onDismiss = { viewModel.dismissDraft(draft.id) }
                )
            }
        }

        // 4. Connected Messaging Apps
        item {
            ConnectedAppsSection(
                apps = uiState.connectedApps,
                onToggleApp = viewModel::toggleConnectedApp,
                onAddAppClick = { showAddAppDialog = true }
            )
        }

        // 5. Quick Live Simulator
        item {
            QuickLiveSimulatorCard(
                apps = uiState.connectedApps,
                uiState = uiState,
                onSimulate = viewModel::simulateMessage,
                onOpenThread = viewModel::openThread
            )
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    if (showAddAppDialog) {
        AddCustomAppDialog(
            onDismiss = { showAddAppDialog = false },
            onAdd = { pkg, name ->
                viewModel.addCustomApp(pkg, name)
                showAddAppDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroStatusCard(
    uiState: MainUiState,
    onToggleMaster: (Boolean) -> Unit,
    onToggleAutoSend: (Boolean) -> Unit,
    onOpenSettings: () -> Unit
) {
    val masterOn = uiState.settings.masterAutoReplyEnabled
    val gradient = if (masterOn) {
        Brush.linearGradient(
            colors = listOf(
                MaterialTheme.colorScheme.primary,
                MaterialTheme.colorScheme.secondary
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.colorScheme.surfaceContainer
            )
        )
    }
    val contentColor = if (masterOn) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryTextColor = if (masterOn) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.86f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        shape = MaterialTheme.shapes.large,
        elevation = CardDefaults.cardElevation(defaultElevation = if (masterOn) 4.dp else 1.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(gradient)
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "FriendPulse AI",
                            style = MaterialTheme.typography.labelLarge,
                            color = secondaryTextColor
                        )
                        Text(
                            text = if (masterOn) "Auto-Text Active" else "Auto-Text Paused",
                            style = MaterialTheme.typography.headlineSmall,
                            color = contentColor
                        )
                        Text(
                            text = if (masterOn) {
                                "Listening for messages as ${uiState.settings.userDisplayName}"
                            } else {
                                "Turn on to auto-draft or auto-reply"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryTextColor
                        )
                    }
                    Switch(
                        checked = masterOn,
                        onCheckedChange = onToggleMaster
                    )
                }

                // Active Free AI + Delivery Mode badges
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = if (masterOn) {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(onClick = onOpenSettings)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = if (masterOn) contentColor else MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "${uiState.settings.providerType.label} · $0",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (masterOn) contentColor else MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        color = if (masterOn) {
                            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { onToggleAutoSend(!uiState.settings.autoSendGlobal) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = if (masterOn) contentColor else MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = if (uiState.settings.autoSendGlobal) {
                                    "Auto-Send Replies"
                                } else {
                                    "Manual Approval (Drafts)"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (masterOn) contentColor else MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                // Stats row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HeroStatPill(
                        label = "Chats",
                        value = uiState.stats.totalThreads.toString(),
                        masterOn = masterOn,
                        modifier = Modifier.weight(1f)
                    )
                    HeroStatPill(
                        label = "Auto-Replies",
                        value = uiState.stats.totalAutoReplies.toString(),
                        masterOn = masterOn,
                        modifier = Modifier.weight(1f)
                    )
                    HeroStatPill(
                        label = "Pending Drafts",
                        value = uiState.stats.pendingDrafts.toString(),
                        masterOn = masterOn,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Live automation status pill
                Surface(
                    color = if (masterOn) {
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = uiState.lastAutomationStatus,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (masterOn) contentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroStatPill(
    label: String,
    value: String,
    masterOn: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = if (masterOn) {
            MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        shape = MaterialTheme.shapes.small
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (masterOn) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (masterOn) {
                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NotificationAccessCard(
    hasNotificationAccess: Boolean,
    hasPostNotifications: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onRequestPostNotifications: () -> Unit
) {
    val containerColor = if (hasNotificationAccess) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (hasNotificationAccess) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (hasNotificationAccess) {
                            Icons.Filled.CheckCircle
                        } else {
                            Icons.Filled.NotificationsOff
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (hasNotificationAccess) {
                            "Notification Access: Connected"
                        } else {
                            "Notification Access: Needs Setup"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (hasNotificationAccess) {
                            "FriendPulse AI can read incoming app messages and send inline replies."
                        } else {
                            "Required so Android lets FriendPulse AI read incoming chat alerts and auto-reply."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!hasNotificationAccess) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenNotificationSettings,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Enable Access", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onOpenAppInfo,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("App Info", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(
                    text = "Android 13+ tip: If the toggle is grayed out in Notification Access, open App Info -> ⋮ (top right) -> Allow restricted settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onOpenNotificationSettings) {
                        Text("Listener Settings")
                    }
                    TextButton(onClick = onOpenAppInfo) {
                        Text("App Info")
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPostNotifications) {
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Allow draft approval notifications (Android 13+)",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(onClick = onRequestPostNotifications) {
                        Text("Allow")
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryOptimizationCard(
    isIgnoringBatteryOptimizations: Boolean,
    onOpenBatterySettings: () -> Unit
) {
    val containerColor = if (isIgnoringBatteryOptimizations) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (isIgnoringBatteryOptimizations) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isIgnoringBatteryOptimizations) {
                            Icons.Filled.CheckCircle
                        } else {
                            Icons.Filled.Bolt
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isIgnoringBatteryOptimizations) {
                            "Keep Running When Screen Is Off: Ready"
                        } else {
                            "Keep Running When Screen Is Off"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isIgnoringBatteryOptimizations) {
                            "Battery optimization is unrestricted so auto-replies still fire while your phone is locked."
                        } else {
                            "Android may pause background AI replies when your screen is off unless battery optimization is disabled."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!isIgnoringBatteryOptimizations) {
                Button(
                    onClick = onOpenBatterySettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Disable Battery Optimization")
                }
            } else {
                TextButton(onClick = onOpenBatterySettings) {
                    Text("Battery Settings")
                }
            }
        }
    }
}

@Composable
private fun ScreenControlAccessCard(
    hasAccessibilityAccess: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    val containerColor = if (hasAccessibilityAccess) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(
                            if (hasAccessibilityAccess) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (hasAccessibilityAccess) {
                            Icons.Filled.CheckCircle
                        } else {
                            Icons.Filled.AutoAwesome
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (hasAccessibilityAccess) {
                            "Screen Control: Active"
                        } else {
                            "Screen Control: Needs Setup"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Lets AI open apps, type, search, and scroll on your screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!hasAccessibilityAccess) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenAccessibilitySettings,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Enable Screen Access", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onOpenAppInfo,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("App Info", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Text(
                    text = "Android 13+ tip: If the toggle is greyed out in Accessibility, open App Info -> ⋮ (top right) -> Allow restricted settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                TextButton(onClick = onOpenAccessibilitySettings) {
                    Text("Accessibility Settings")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FloatingAiOverlayCard(
    hasOverlayPermission: Boolean,
    floatingOverlayEnabled: Boolean,
    floatingIslandMode: Boolean,
    orbVisualStyle: OrbVisualStyle,
    onOpenOverlaySettings: () -> Unit,
    onToggleFloatingOverlay: (Boolean) -> Unit,
    onSelectIslandMode: (Boolean) -> Unit,
    onSelectOrbStyle: (OrbVisualStyle) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.animateContentSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (floatingOverlayEnabled && hasOverlayPermission) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = if (floatingOverlayEnabled && hasOverlayPermission) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Floating AI & Dynamic Island",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (hasOverlayPermission) {
                                "Overlay Permission: Granted"
                            } else {
                                "Overlay Permission: Needed to float over chat apps"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (hasOverlayPermission) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            }
                        )
                    }
                }
                Switch(
                    checked = floatingOverlayEnabled,
                    onCheckedChange = onToggleFloatingOverlay
                )
            }

            Text(
                text = "Float over any app with live Spotify/music controls, charging & message alerts, news, AI reply reports, and glassy floating speech captions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = floatingIslandMode,
                    onClick = { onSelectIslandMode(true) },
                    label = { Text("Dynamic Island Pill") },
                    leadingIcon = if (floatingIslandMode) {
                        {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize)
                            )
                        }
                    } else null
                )
                FilterChip(
                    selected = !floatingIslandMode,
                    onClick = { onSelectIslandMode(false) },
                    label = { Text("Cute Glassy Orb") },
                    leadingIcon = if (!floatingIslandMode) {
                        {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize)
                            )
                        }
                    } else null
                )
            }

            Text(
                text = if (floatingIslandMode) {
                    "Reacts live to Spotify/music, charging, headphones, messages & voice. Long-press the pill anytime to toggle hands-free Jarvis voice!"
                } else {
                    "Animated cute orb with glassy floating speech captions when AI talks. Long-press the Cute Orb anywhere on screen to toggle Jarvis voice!"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Text(
                text = "Orb Style",
                style = MaterialTheme.typography.labelLarge
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OrbVisualStyle.entries.forEach { style ->
                    val styleLabel = when (style) {
                        OrbVisualStyle.NEON_NEBULA -> "Neon Nebula"
                        OrbVisualStyle.CUTE_KAWAII -> "Cute Kawaii"
                        OrbVisualStyle.EMERALD_WAVE -> "Emerald Wave"
                        OrbVisualStyle.SOLAR_GOLD -> "Solar Gold"
                    }
                    FilterChip(
                        selected = orbVisualStyle == style,
                        onClick = { onSelectOrbStyle(style) },
                        label = { Text(styleLabel) }
                    )
                }
            }

            if (!hasOverlayPermission) {
                Button(
                    onClick = onOpenOverlaySettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Grant Overlay Permission")
                }
            } else {
                TextButton(onClick = onOpenOverlaySettings) {
                    Text("Overlay Permission Settings")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickStatusModesCard(
    activeMode: QuickStatusMode,
    onSelectStatus: (QuickStatusMode, Int) -> Unit
) {
    var selectedDurationMin by remember { mutableIntStateOf(60) }
    val durations = listOf(
        30 to "30m",
        60 to "1h",
        120 to "2h",
        0 to "Until Off"
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Quick Status Modes",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                durations.forEach { (mins, label) ->
                    FilterChip(
                        selected = selectedDurationMin == mins,
                        onClick = {
                            selectedDurationMin = mins
                            if (activeMode != QuickStatusMode.NONE) {
                                onSelectStatus(activeMode, mins)
                            }
                        },
                        label = { Text(label) }
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                QuickStatusMode.entries.forEach { mode ->
                    FilterChip(
                        selected = activeMode == mode,
                        onClick = {
                            onSelectStatus(mode, if (mode == QuickStatusMode.NONE) 0 else selectedDurationMin)
                        },
                        label = { Text("${mode.emoji} ${mode.label}") }
                    )
                }
            }

            if (activeMode != QuickStatusMode.NONE && activeMode.autoReplyNote.isNotBlank()) {
                Text(
                    text = activeMode.autoReplyNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun FollowUpRemindersCard(
    followUps: List<FollowUpReminder>,
    onMarkDone: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Follow-Up Reminders (${followUps.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            followUps.forEach { reminder ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Checkbox(
                        checked = reminder.completed,
                        onCheckedChange = { checked -> onMarkDone(reminder.id, checked) }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = reminder.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${reminder.contactName} · ${reminder.appName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.material3.IconButton(
                        onClick = { onDelete(reminder.id) }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Delete reminder",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun PendingDraftCard(
    draft: PendingDraft,
    isBusy: Boolean,
    onApprove: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedPill by remember(draft.id) { mutableStateOf("primary") }
    var editedText by remember(draft.id) { mutableStateOf(draft.primaryDraft) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = draft.contactName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${draft.appName} · Agent: ${draft.agentName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                TextButton(onClick = onDismiss, enabled = !isBusy) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Dismiss")
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "\"${draft.incomingMessage}\"",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Text(
                text = "Tap a style pill or edit below:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedPill == "friend",
                    onClick = {
                        selectedPill = "friend"
                        editedText = draft.altFriendDraft
                    },
                    label = { Text("😊 Best Friend") }
                )
                FilterChip(
                    selected = selectedPill == "chill",
                    onClick = {
                        selectedPill = "chill"
                        editedText = draft.altChillDraft
                    },
                    label = { Text("😎 Short & Chill") }
                )
                FilterChip(
                    selected = selectedPill == "polite",
                    onClick = {
                        selectedPill = "polite"
                        editedText = draft.altPoliteDraft
                    },
                    label = { Text("🙏 Polite") }
                )
            }

            OutlinedTextField(
                value = editedText,
                onValueChange = { editedText = it },
                label = { Text("Reply text") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                shape = MaterialTheme.shapes.small
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = { onApprove(editedText) },
                    enabled = !isBusy && editedText.isNotBlank()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Send Reply")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ConnectedAppsSection(
    apps: List<ConnectedApp>,
    onToggleApp: (String, Boolean) -> Unit,
    onAddAppClick: () -> Unit
) {
    val activeCount = apps.count { it.enabled }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Connected Messaging Apps",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "$activeCount of ${apps.size} apps monitored",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onAddAppClick,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add App")
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                apps.forEach { app ->
                    FilterChip(
                        selected = app.enabled,
                        onClick = { onToggleApp(app.packageName, !app.enabled) },
                        label = { Text(app.displayName) },
                        leadingIcon = if (app.enabled) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(FilterChipDefaults.IconSize)
                                )
                            }
                        } else null
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun QuickLiveSimulatorCard(
    apps: List<ConnectedApp>,
    uiState: MainUiState,
    onSimulate: (String, String, String, Boolean) -> Unit,
    onOpenThread: (String) -> Unit
) {
    val selectableApps = remember(apps) {
        apps.ifEmpty {
            listOf(
                ConnectedApp("com.whatsapp", "WhatsApp", "Messaging", enabled = true),
                ConnectedApp("org.telegram.messenger", "Telegram", "Messaging", enabled = true),
                ConnectedApp("com.google.android.apps.messaging", "Google Messages", "SMS", enabled = true)
            )
        }
    }

    var userSelectedApp by remember { mutableStateOf(false) }
    var selectedPkg by remember {
        mutableStateOf(
            selectableApps.firstOrNull { it.enabled }?.packageName
                ?: selectableApps.first().packageName
        )
    }
    LaunchedEffect(selectableApps) {
        if (!userSelectedApp || selectableApps.none { it.packageName == selectedPkg }) {
            selectedPkg = selectableApps.firstOrNull { it.enabled }?.packageName
                ?: selectableApps.first().packageName
        }
    }
    var contactName by remember { mutableStateOf("Maya Lin") }
    var testMessage by remember { mutableStateOf("Hey where are you?") }
    var isGroup by remember { mutableStateOf(false) }

    val presetMessages = listOf(
        "Hey where are you?",
        "Can you send the report?",
        "Want to grab coffee?"
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Test Auto-Reply Now",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Quick Live Simulator — test agents & AI replies instantly",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(selectableApps, key = { it.packageName }) { app ->
                    FilterChip(
                        selected = selectedPkg == app.packageName,
                        onClick = {
                            userSelectedApp = true
                            selectedPkg = app.packageName
                        },
                        label = { Text(app.displayName) }
                    )
                }
            }

            OutlinedTextField(
                value = contactName,
                onValueChange = { contactName = it },
                label = { Text("Sender contact name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small
            )

            OutlinedTextField(
                value = testMessage,
                onValueChange = { testMessage = it },
                label = { Text("Incoming test message") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 3,
                shape = MaterialTheme.shapes.small
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presetMessages.forEach { preset ->
                    AssistChip(
                        onClick = { testMessage = preset },
                        label = { Text(preset, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
                FilterChip(
                    selected = isGroup,
                    onClick = { isGroup = !isGroup },
                    label = { Text("Group chat") }
                )
            }

            Button(
                onClick = { onSimulate(selectedPkg, contactName, testMessage, isGroup) },
                enabled = !uiState.isSimulating && testMessage.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) {
                if (uiState.isSimulating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Generating AI Reply...")
                } else {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Simulate Incoming Text")
                }
            }

            val simResult = uiState.lastSimulationResult
            if (simResult != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Result: ${simResult.actionTaken}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            TextButton(onClick = { onOpenThread(simResult.threadId) }) {
                                Text("Open Chat")
                            }
                        }
                        if (!simResult.sentText.isNullOrBlank()) {
                            Text(
                                text = "AI Reply: \"${simResult.sentText}\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (simResult.note.isNotBlank()) {
                            Text(
                                text = simResult.note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddCustomAppDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    var packageName by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Messaging App") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter the Android package name of any chat app whose notifications you want FriendPulse AI to monitor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = packageName,
                    onValueChange = { packageName = it },
                    label = { Text("Package name (e.g. com.viber.voip)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(packageName, displayName) },
                enabled = packageName.isNotBlank()
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
