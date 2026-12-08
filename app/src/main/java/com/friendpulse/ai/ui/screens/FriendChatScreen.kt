package com.friendpulse.ai.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.ui.MainUiState
import com.friendpulse.ai.ui.MainViewModel
import com.friendpulse.ai.voice.VoiceState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendChatScreen(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    var messageInput by remember { mutableStateOf("") }
    var showThreadPicker by remember { mutableStateOf(false) }
    var pendingMicAction by remember { mutableStateOf("voice") }
    val context = LocalContext.current

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingMicAction == "call") {
                viewModel.startLiveCall()
            } else {
                viewModel.startContinuousVoice()
            }
        }
    }

    val activeAgent: AiAgent = remember(uiState.agents, uiState.selectedFriendAgentId) {
        uiState.agents.firstOrNull { it.id == uiState.selectedFriendAgentId }
            ?: uiState.agents.firstOrNull()
            ?: AiAgent(
                id = "agent_buddy",
                name = "Buddy",
                emoji = "😊",
                roleSummary = "Warm, supportive everyday friend",
                systemPrompt = ""
            )
    }

    val listState = rememberLazyListState()
    LaunchedEffect(uiState.friendChatEntries.size) {
        if (uiState.friendChatEntries.isNotEmpty()) {
            listState.animateScrollToItem(uiState.friendChatEntries.size - 1)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Friend AI header & agent selector
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Talk Like a Friend ${activeAgent.emoji}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${activeAgent.name} · ${activeAgent.roleSummary}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (uiState.friendChatEntries.isNotEmpty()) {
                        IconButton(onClick = viewModel::clearFriendChat) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Clear friend chat"
                            )
                        }
                    }
                }

                // Agent selector row (built-in + custom agents)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(uiState.agents, key = { it.id }) { agent ->
                        FilterChip(
                            selected = agent.id == activeAgent.id,
                            onClick = { viewModel.selectFriendAgent(agent.id) },
                            label = { Text("${agent.emoji} ${agent.name}") }
                        )
                    }
                }

                // Voice Companion Bar
                VoiceCompanionBar(
                    voiceState = uiState.voiceState,
                    isContinuousVoiceActive = uiState.isContinuousVoiceActive,
                    voiceHeardText = uiState.voiceHeardText,
                    voiceStatusNote = uiState.voiceStatusNote,
                    autoSpeakEnabled = uiState.settings.voiceAutoSpeakTextReplies,
                    onStartOrStopVoice = {
                        if (uiState.isContinuousVoiceActive) {
                            viewModel.stopContinuousVoice()
                        } else {
                            val hasMic = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) {
                                viewModel.startContinuousVoice()
                            } else {
                                pendingMicAction = "voice"
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    },
                    onStartCall = {
                        val hasMic = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasMic) {
                            viewModel.startLiveCall()
                        } else {
                            pendingMicAction = "call"
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onToggleAutoSpeak = {
                        viewModel.updateVoiceAutoSpeak(!uiState.settings.voiceAutoSpeakTextReplies)
                    }
                )

                // Past Conversation Memory Banner
                PastConversationMemoryBanner(
                    referencedThread = uiState.referencedThread,
                    hasAnyThreads = uiState.threads.isNotEmpty(),
                    onPickThread = { showThreadPicker = true },
                    onDetachThread = { viewModel.attachThreadToFriendChat(null) },
                    onSeedSamples = viewModel::seedDemoChats
                )
            }
        }
        HorizontalDivider()

        // Chat message stream
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (uiState.friendChatEntries.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                        ),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Hey ${uiState.settings.userDisplayName}! I'm ${activeAgent.name} ${activeAgent.emoji}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (uiState.referencedThread != null) {
                                    "I've read your saved chat with ${uiState.referencedThread.contactName} on ${uiState.referencedThread.appName}. Ask me for a summary, what they really meant, or how we should reply!"
                                } else {
                                    "Chat with me anytime like a real friend — vent about your day, brainstorm messages, or attach any saved conversation above so I have the full backstory."
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            } else {
                items(uiState.friendChatEntries, key = { it.id }) { entry ->
                    FriendChatBubble(
                        entry = entry,
                        onSpeak = { viewModel.speakText(entry.text) }
                    )
                }
            }

            if (uiState.isSendingFriendChat) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "${activeAgent.name} is typing...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Quick Prompt Chips + Input Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val quickPrompts = if (uiState.referencedThread != null) {
                    listOf(
                        "Summarize this chat",
                        "How should I reply?",
                        "Give me a friend take"
                    )
                } else {
                    listOf(
                        "Give me a friend take",
                        "Help me draft a chill text",
                        "How's my vibe today?"
                    )
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        AssistChip(
                            onClick = {
                                if (!uiState.isSendingFriendChat) {
                                    viewModel.sendFriendChat("Latest news")
                                }
                            },
                            label = { Text("📰 Latest News") }
                        )
                    }
                    item {
                        AssistChip(
                            onClick = {
                                if (!uiState.isSendingFriendChat) {
                                    viewModel.sendFriendChat("AI reply report")
                                }
                            },
                            label = { Text("📊 AI Reply Report") }
                        )
                    }
                    item {
                        AssistChip(
                            onClick = {
                                val target = uiState.referencedThread?.contactName
                                messageInput = if (!target.isNullOrBlank()) {
                                    "Reply to $target: "
                                } else {
                                    "Reply to "
                                }
                            },
                            label = { Text("💬 Reply to Someone") }
                        )
                    }
                    items(quickPrompts) { prompt ->
                        AssistChip(
                            onClick = {
                                if (!uiState.isSendingFriendChat) {
                                    viewModel.sendFriendChat(prompt)
                                }
                            },
                            label = { Text(prompt) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = messageInput,
                        onValueChange = { messageInput = it },
                        placeholder = { Text("Talk to ${activeAgent.name}...") },
                        modifier = Modifier.weight(1f),
                        maxLines = 4,
                        shape = RoundedCornerShape(22.dp)
                    )
                    IconButton(
                        onClick = {
                            val toSend = messageInput.trim()
                            if (toSend.isNotEmpty() && !uiState.isSendingFriendChat) {
                                viewModel.sendFriendChat(toSend)
                                messageInput = ""
                            }
                        },
                        enabled = !uiState.isSendingFriendChat && messageInput.isNotBlank()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = if (messageInput.isNotBlank()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }

    if (showThreadPicker) {
        ThreadMemoryPickerDialog(
            threads = uiState.threads,
            currentlySelectedId = uiState.referencedThreadId,
            onSelect = { threadId ->
                viewModel.attachThreadToFriendChat(threadId)
                showThreadPicker = false
            },
            onLoadSamples = {
                viewModel.seedDemoChats()
            },
            onDismiss = { showThreadPicker = false }
        )
    }
}

@Composable
private fun PastConversationMemoryBanner(
    referencedThread: ConversationThread?,
    hasAnyThreads: Boolean,
    onPickThread: () -> Unit,
    onDetachThread: () -> Unit,
    onSeedSamples: () -> Unit
) {
    Surface(
        color = if (referencedThread != null) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(
            1.dp,
            if (referencedThread != null) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (referencedThread != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Forum,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Memory: ${referencedThread.contactName} (${referencedThread.appName})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = referencedThread.lastMessagePreview.ifBlank { "Conversation attached" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(onClick = onPickThread) {
                    Text("Switch")
                }
                IconButton(
                    onClick = onDetachThread,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Detach memory",
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Attach a past chat for AI memory",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (hasAnyThreads) {
                    OutlinedButton(
                        onClick = onPickThread,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("Attach Chat")
                    }
                } else {
                    TextButton(onClick = onSeedSamples) {
                        Text("Load Sample Chats")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceCompanionBar(
    voiceState: VoiceState,
    isContinuousVoiceActive: Boolean,
    voiceHeardText: String,
    voiceStatusNote: String?,
    autoSpeakEnabled: Boolean,
    onStartOrStopVoice: () -> Unit,
    onStartCall: () -> Unit,
    onToggleAutoSpeak: () -> Unit
) {
    Surface(
        color = if (isContinuousVoiceActive) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Button(
                        onClick = onStartCall,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Call AI Friend",
                            maxLines = 1
                        )
                    }
                }

                item {
                    Button(
                        onClick = onStartOrStopVoice,
                        colors = if (isContinuousVoiceActive) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            )
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = if (isContinuousVoiceActive) Icons.Filled.Stop else Icons.Filled.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isContinuousVoiceActive) "Stop Voice" else "Start Voice",
                            maxLines = 1
                        )
                    }
                }

                item {
                    FilterChip(
                        selected = autoSpeakEnabled,
                        onClick = onToggleAutoSpeak,
                        label = { Text("🔊 Auto-Speak", maxLines = 1) }
                    )
                }
            }

            if (isContinuousVoiceActive) {
                val stateLabel = when (voiceState) {
                    VoiceState.LISTENING -> "🎙️ Listening... Say 'stop' anytime to end"
                    VoiceState.THINKING -> "🤔 Thinking..."
                    VoiceState.SPEAKING -> "🔊 Speaking..."
                    VoiceState.IDLE -> "🎙️ Voice ready"
                }
                Text(
                    text = stateLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                if (voiceHeardText.isNotBlank()) {
                    Text(
                        text = "Heard: \"$voiceHeardText\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else if (!voiceStatusNote.isNullOrBlank()) {
                Text(
                    text = voiceStatusNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FriendChatBubble(
    entry: FriendChatEntry,
    onSpeak: () -> Unit
) {
    val alignment = if (entry.isUser) Alignment.End else Alignment.Start
    val containerColor = if (entry.isUser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val textColor = if (entry.isUser) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Surface(
            color = containerColor,
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (entry.isUser) 18.dp else 4.dp,
                bottomEnd = if (entry.isUser) 4.dp else 18.dp
            ),
            modifier = Modifier.widthIn(max = 315.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (entry.isUser) "You" else entry.agentName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor.copy(alpha = 0.8f)
                    )
                    if (!entry.isUser) {
                        IconButton(
                            onClick = onSpeak,
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VolumeUp,
                                contentDescription = "Speak reply aloud",
                                tint = textColor.copy(alpha = 0.78f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Text(
                    text = entry.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor
                )
                Text(
                    text = formatFriendTimestamp(entry.timestamp),
                    style = MaterialTheme.typography.labelSmall,
                    color = textColor.copy(alpha = 0.65f)
                )
            }
        }
    }
}

@Composable
private fun ThreadMemoryPickerDialog(
    threads: List<ConversationThread>,
    currentlySelectedId: String?,
    onSelect: (String?) -> Unit,
    onLoadSamples: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Attach Past Conversation") },
        text = {
            if (threads.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "No saved conversations yet. Load sample chats or simulate an incoming message first.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(onClick = onLoadSamples) {
                        Text("Load Sample Chats")
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(threads, key = { it.id }) { thread ->
                        val selected = thread.id == currentlySelectedId
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(thread.id) },
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "${thread.contactName} · ${thread.appName}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = thread.lastMessagePreview,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (currentlySelectedId != null) {
                TextButton(onClick = { onSelect(null) }) {
                    Text("Detach")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

private fun formatFriendTimestamp(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    return SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestampMs))
}
