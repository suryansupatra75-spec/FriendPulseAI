package com.friendpulse.ai.ui.screens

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.ConnectedApp
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.ui.AppTab
import com.friendpulse.ai.ui.MainUiState
import com.friendpulse.ai.ui.MainViewModel

@Composable
fun AgentsScreen(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    var editingAgent by remember { mutableStateOf<AiAgent?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var agentToConfirmDelete by remember { mutableStateOf<AiAgent?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Custom Agents Studio",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Create AI personalities, reply styles & app rules",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    isCreatingNew = true
                    editingAgent = AiAgent(
                        id = "",
                        name = "",
                        emoji = "🤖",
                        roleSummary = "",
                        systemPrompt = "You are a helpful, friendly personal assistant. Reply naturally and concisely like a real human text.",
                        replyStyle = ReplyStyle.FRIEND,
                        autoSend = false,
                        enabled = true,
                        isBuiltIn = false
                    )
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("New Agent")
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            items(uiState.agents, key = { it.id }) { agent ->
                AgentCard(
                    agent = agent,
                    connectedApps = uiState.connectedApps,
                    onToggleEnabled = { viewModel.toggleAgentEnabled(agent) },
                    onChat = {
                        viewModel.selectFriendAgent(agent.id)
                        viewModel.selectTab(AppTab.FRIEND_AI)
                    },
                    onEdit = {
                        isCreatingNew = false
                        editingAgent = agent
                    },
                    onDeleteOrReset = {
                        if (agent.isBuiltIn) {
                            viewModel.deleteAgent(agent.id)
                        } else {
                            agentToConfirmDelete = agent
                        }
                    }
                )
            }
        }
    }

    val currentEditorAgent = editingAgent
    if (currentEditorAgent != null) {
        AgentEditorBottomSheet(
            initialAgent = currentEditorAgent,
            isNew = isCreatingNew,
            connectedApps = uiState.connectedApps,
            onDismiss = { editingAgent = null },
            onSave = { saved ->
                viewModel.saveAgent(saved)
                editingAgent = null
            }
        )
    }

    val confirmTarget = agentToConfirmDelete
    if (confirmTarget != null) {
        AlertDialog(
            onDismissRequest = { agentToConfirmDelete = null },
            title = { Text("Delete ${confirmTarget.emoji} ${confirmTarget.name}?") },
            text = {
                Text("This removes the custom agent and unassigns it from any threads.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteAgent(confirmTarget.id)
                        agentToConfirmDelete = null
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { agentToConfirmDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgentCard(
    agent: AiAgent,
    connectedApps: List<ConnectedApp>,
    onToggleEnabled: () -> Unit,
    onChat: () -> Unit,
    onEdit: () -> Unit,
    onDeleteOrReset: () -> Unit
) {
    val appNamesByPkg = remember(connectedApps) {
        connectedApps.associate { it.packageName to it.displayName }
    }
    val targetAppsLabel = remember(agent.targetPackagesCsv, appNamesByPkg) {
        val pkgs = agent.targetPackages()
        if (pkgs.isEmpty()) "" else pkgs.joinToString(", ") { appNamesByPkg[it] ?: it }
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (agent.enabled) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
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
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = agent.emoji, fontSize = 22.sp)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = agent.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Surface(
                                color = if (agent.isBuiltIn) {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                } else {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                },
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = if (agent.isBuiltIn) "Built-in" else "Custom",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = agent.roleSummary.ifBlank { "Custom AI responder" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Switch(
                    checked = agent.enabled,
                    onCheckedChange = { onToggleEnabled() }
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AgentBadge(
                    text = "${agent.replyStyle.badge} ${agent.replyStyle.label}",
                    isHighlight = true
                )
                AgentBadge(
                    text = if (agent.autoSend) "Auto-Send" else "Draft Only",
                    isHighlight = agent.autoSend
                )
                if (targetAppsLabel.isNotBlank()) {
                    AgentBadge(text = "Apps: $targetAppsLabel", isHighlight = false)
                }
                if (agent.contactFilterCsv.isNotBlank()) {
                    AgentBadge(text = "Contacts: ${agent.contactFilterCsv}", isHighlight = false)
                }
                if (agent.triggerKeywordsCsv.isNotBlank()) {
                    AgentBadge(text = "Keywords: ${agent.triggerKeywordsCsv}", isHighlight = false)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onChat,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ChatBubbleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Chat")
                }
                OutlinedButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Edit")
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onDeleteOrReset) {
                    Icon(
                        imageVector = if (agent.isBuiltIn) Icons.Filled.Refresh else Icons.Filled.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (agent.isBuiltIn) "Reset" else "Delete")
                }
            }
        }
    }
}

@Composable
private fun AgentBadge(text: String, isHighlight: Boolean) {
    Surface(
        color = if (isHighlight) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (isHighlight) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AgentEditorBottomSheet(
    initialAgent: AiAgent,
    isNew: Boolean,
    connectedApps: List<ConnectedApp>,
    onDismiss: () -> Unit,
    onSave: (AiAgent) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val emojis = listOf("🤖", "😊", "💼", "⚡", "🌙", "🔥", "🎧", "🧠", "💬", "☕", "🌿", "🎯")

    var name by remember(initialAgent) { mutableStateOf(initialAgent.name) }
    var emoji by remember(initialAgent) { mutableStateOf(initialAgent.emoji.ifBlank { "🤖" }) }
    var roleSummary by remember(initialAgent) { mutableStateOf(initialAgent.roleSummary) }
    var systemPrompt by remember(initialAgent) { mutableStateOf(initialAgent.systemPrompt) }
    var replyStyle by remember(initialAgent) { mutableStateOf(initialAgent.replyStyle) }
    var customStyleNote by remember(initialAgent) { mutableStateOf(initialAgent.customStyleNote) }
    var autoSend by remember(initialAgent) { mutableStateOf(initialAgent.autoSend) }
    var selectedPackages by remember(initialAgent) {
        mutableStateOf(initialAgent.targetPackages().toSet())
    }
    var contactFilterCsv by remember(initialAgent) { mutableStateOf(initialAgent.contactFilterCsv) }
    var triggerKeywordsCsv by remember(initialAgent) { mutableStateOf(initialAgent.triggerKeywordsCsv) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (isNew) "Create Custom Agent" else "Edit ${initialAgent.name}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Agent Name (e.g. Gym Bro, VIP Helper)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Pick an Avatar Emoji",
                style = MaterialTheme.typography.labelLarge
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(emojis) { item ->
                    val chosen = emoji == item
                    Surface(
                        shape = CircleShape,
                        color = if (chosen) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        border = if (chosen) {
                            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        } else null,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable { emoji = item }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = item, fontSize = 20.sp)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = roleSummary,
                onValueChange = { roleSummary = it },
                label = { Text("Short Role Summary") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = systemPrompt,
                onValueChange = { systemPrompt = it },
                label = { Text("Personality / System Prompt Instructions") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Reply Style",
                style = MaterialTheme.typography.labelLarge
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReplyStyle.entries.forEach { style ->
                    FilterChip(
                        selected = replyStyle == style,
                        onClick = { replyStyle = style },
                        label = { Text("${style.badge} ${style.label}") }
                    )
                }
            }

            OutlinedTextField(
                value = customStyleNote,
                onValueChange = { customStyleNote = it },
                label = { Text("Custom Style Rule (optional, e.g. lowercase, max 15 words)") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 2
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Allow Auto-Send",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "When OFF, this agent always creates a Pending Draft for your approval.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoSend,
                    onCheckedChange = { autoSend = it }
                )
            }

            Text(
                text = "Target Messaging Apps (leave empty for all enabled apps)",
                style = MaterialTheme.typography.labelLarge
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                connectedApps.forEach { app ->
                    val checked = app.packageName in selectedPackages
                    FilterChip(
                        selected = checked,
                        onClick = {
                            selectedPackages = if (checked) {
                                selectedPackages - app.packageName
                            } else {
                                selectedPackages + app.packageName
                            }
                        },
                        label = { Text(app.displayName) },
                        leadingIcon = if (checked) {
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

            OutlinedTextField(
                value = contactFilterCsv,
                onValueChange = { contactFilterCsv = it },
                label = { Text("Contact Name Filters (comma-separated, optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = triggerKeywordsCsv,
                onValueChange = { triggerKeywordsCsv = it },
                label = { Text("Trigger Keywords (comma-separated, optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val now = System.currentTimeMillis()
                        val resolvedId = if (isNew || initialAgent.id.isBlank()) {
                            "agent_custom_$now"
                        } else {
                            initialAgent.id
                        }
                        onSave(
                            AiAgent(
                                id = resolvedId,
                                name = name.trim().ifEmpty { "Custom Agent" },
                                emoji = emoji,
                                roleSummary = roleSummary.trim().ifEmpty { "Custom AI personality" },
                                systemPrompt = systemPrompt.trim().ifEmpty {
                                    "You are a friendly, natural personal texting assistant."
                                },
                                replyStyle = replyStyle,
                                customStyleNote = customStyleNote.trim(),
                                autoSend = autoSend,
                                enabled = initialAgent.enabled,
                                targetPackagesCsv = selectedPackages.joinToString(", "),
                                contactFilterCsv = contactFilterCsv.trim(),
                                triggerKeywordsCsv = triggerKeywordsCsv.trim(),
                                isBuiltIn = initialAgent.isBuiltIn,
                                createdAt = if (isNew) now else initialAgent.createdAt
                            )
                        )
                    },
                    enabled = name.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isNew) "Create Agent" else "Save Changes")
                }
            }
        }
    }
}
