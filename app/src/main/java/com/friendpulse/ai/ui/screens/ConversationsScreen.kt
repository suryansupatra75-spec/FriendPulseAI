package com.friendpulse.ai.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.ChatMessage
import com.friendpulse.ai.model.ContactReplyMode
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.ui.MainUiState
import com.friendpulse.ai.ui.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ConversationsScreen(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    val selectedThread = uiState.selectedThread
    if (selectedThread == null) {
        ThreadListContent(
            uiState = uiState,
            onOpenThread = viewModel::openThread,
            onSeedDemo = viewModel::seedDemoChats,
            onGenerateCatchUp = viewModel::generateDailyCatchUp,
            onDismissCatchUp = viewModel::dismissDailyCatchUp,
            onUpdateReplyMode = viewModel::updateThreadReplyMode
        )
    } else {
        ThreadDetailContent(
            thread = selectedThread,
            messages = uiState.selectedThreadMessages,
            agents = uiState.agents,
            hasLiveReply = uiState.selectedThreadHasLiveReply,
            suggestions = uiState.selectedThreadSuggestions,
            translatedMessages = uiState.translatedMessages,
            isGeneratingSuggestions = uiState.isGeneratingSuggestions,
            isBusy = uiState.isBusy,
            onBack = viewModel::closeThread,
            onUpdatePreferences = { style, agentId ->
                viewModel.updateThreadPreferences(selectedThread.id, style, agentId)
            },
            onUpdateReplyMode = { mode ->
                viewModel.updateThreadReplyMode(selectedThread.id, mode)
            },
            onUpdateContactMeta = { notes, isVip, isBlocked ->
                viewModel.updateThreadContactMeta(selectedThread.id, notes, isVip, isBlocked)
            },
            onTranslateMessage = viewModel::translateMessage,
            onTalkToFriend = {
                viewModel.openFriendChatWithThread(selectedThread.id, selectedThread.assignedAgentId)
            },
            onGenerateSuggestions = {
                viewModel.generateThreadSuggestions(selectedThread.id)
            },
            onSendReply = { text ->
                viewModel.sendManualThreadReply(selectedThread.id, text)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThreadListContent(
    uiState: MainUiState,
    onOpenThread: (String) -> Unit,
    onSeedDemo: () -> Unit,
    onGenerateCatchUp: () -> Unit,
    onDismissCatchUp: () -> Unit,
    onUpdateReplyMode: (String, ContactReplyMode) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedAppFilter by remember { mutableStateOf<String?>(null) }

    val availableApps = remember(uiState.threads) {
        uiState.threads.map { it.appName }.distinct().sorted()
    }
    val agentById = remember(uiState.agents) {
        uiState.agents.associateBy { it.id }
    }

    val filteredThreads = remember(uiState.threads, searchQuery, selectedAppFilter) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        uiState.threads.filter { thread ->
            val matchesApp = selectedAppFilter == null || thread.appName == selectedAppFilter
            val matchesQuery = q.isEmpty() ||
                thread.contactName.lowercase(Locale.ROOT).contains(q) ||
                thread.lastMessagePreview.lowercase(Locale.ROOT).contains(q) ||
                thread.appName.lowercase(Locale.ROOT).contains(q)
            matchesApp && matchesQuery
        }
    }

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
                    text = "Saved Conversations",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Past chats, custom reply styles & AI memory",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (uiState.threads.isEmpty()) {
                TextButton(onClick = onSeedDemo) {
                    Text("Load Samples")
                }
            }
        }

        // Daily Catch-Up ("What Did I Miss?") button + inline digest card
        FilledTonalButton(
            onClick = onGenerateCatchUp,
            enabled = !uiState.isGeneratingCatchUp,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (uiState.isGeneratingCatchUp) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Summarizing today's chats...")
            } else {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Daily Catch-Up: What Did I Miss?")
            }
        }

        val catchUpText = uiState.dailyCatchUpText
        if (!catchUpText.isNullOrBlank()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                ),
                shape = MaterialTheme.shapes.medium
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Daily Catch-Up Digest",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = onDismissCatchUp) {
                            Text("Dismiss")
                        }
                    }
                    Text(
                        text = catchUpText,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search contacts or messages...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium
        )

        if (availableApps.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedAppFilter == null,
                        onClick = { selectedAppFilter = null },
                        label = { Text("All (${uiState.threads.size})") }
                    )
                }
                items(availableApps) { appName ->
                    FilterChip(
                        selected = selectedAppFilter == appName,
                        onClick = {
                            selectedAppFilter = if (selectedAppFilter == appName) null else appName
                        },
                        label = { Text(appName) }
                    )
                }
            }
        }

        if (filteredThreads.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    shape = MaterialTheme.shapes.large
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Forum,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (uiState.threads.isEmpty()) {
                                "No conversations saved yet"
                            } else {
                                "No matching chats"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (uiState.threads.isEmpty()) {
                                "Incoming messages from enabled apps appear here automatically, or load sample chats to explore right away."
                            } else {
                                "Try clearing your search or app filter."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (uiState.threads.isEmpty()) {
                            Button(onClick = onSeedDemo) {
                                Text("Load Sample Chats")
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(filteredThreads, key = { it.id }) { thread ->
                    ThreadRowCard(
                        thread = thread,
                        assignedAgent = thread.assignedAgentId?.let { agentById[it] },
                        onClick = { onOpenThread(thread.id) },
                        onUpdateReplyMode = { mode -> onUpdateReplyMode(thread.id, mode) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ThreadRowCard(
    thread: ConversationThread,
    assignedAgent: AiAgent?,
    onClick: () -> Unit,
    onUpdateReplyMode: (ContactReplyMode) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = thread.contactName.trim().firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = thread.contactName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatShortTimestamp(thread.lastTimestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = thread.lastMessagePreview.ifBlank { "(No messages yet)" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SmallTagChip(
                        text = thread.appName,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (thread.preferredStyle != null) {
                        SmallTagChip(
                            text = "${thread.preferredStyle.badge} ${thread.preferredStyle.label}",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (assignedAgent != null) {
                        SmallTagChip(
                            text = "${assignedAgent.emoji} ${assignedAgent.name}",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    if (thread.isVip) {
                        SmallTagChip(
                            text = "⭐ VIP",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                    if (thread.isBlocked) {
                        SmallTagChip(
                            text = "🚫 Blocked",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    if (thread.unreadCount > 0) {
                        SmallTagChip(
                            text = "${thread.unreadCount} new",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ContactReplyMode.entries) { mode ->
                        val chipLabel = when (mode) {
                            ContactReplyMode.DEFAULT -> "Global"
                            ContactReplyMode.AUTO -> "Auto"
                            ContactReplyMode.MANUAL -> "Manual"
                            ContactReplyMode.SILENT -> "Off"
                        }
                        FilterChip(
                            selected = thread.replyMode == mode,
                            onClick = { onUpdateReplyMode(mode) },
                            label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ThreadDetailContent(
    thread: ConversationThread,
    messages: List<ChatMessage>,
    agents: List<AiAgent>,
    hasLiveReply: Boolean,
    suggestions: com.friendpulse.ai.model.ReplySuggestions?,
    translatedMessages: Map<Long, String>,
    isGeneratingSuggestions: Boolean,
    isBusy: Boolean,
    onBack: () -> Unit,
    onUpdatePreferences: (ReplyStyle?, String?) -> Unit,
    onUpdateReplyMode: (ContactReplyMode) -> Unit,
    onUpdateContactMeta: (String, Boolean, Boolean) -> Unit,
    onTranslateMessage: (Long, String) -> Unit,
    onTalkToFriend: () -> Unit,
    onGenerateSuggestions: () -> Unit,
    onSendReply: (String) -> Unit
) {
    var showPreferences by remember(thread.id) { mutableStateOf(false) }
    var replyText by remember(thread.id) { mutableStateOf("") }
    var contactNoteDraft by remember(thread.id, thread.contactNotes) {
        mutableStateOf(thread.contactNotes)
    }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to chats"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = thread.contactName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (hasLiveReply) {
                                "${thread.appName} · Live notification reply ready"
                            } else {
                                "${thread.appName} · Saved conversation history"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasLiveReply) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    IconButton(onClick = { showPreferences = !showPreferences }) {
                        Icon(
                            imageVector = if (showPreferences) Icons.Filled.ExpandLess else Icons.Filled.Tune,
                            contentDescription = "Reply style & agent preferences"
                        )
                    }
                }

                // Quick actions strip: Talk to AI Friend + Per-contact Style summary
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onTalkToFriend,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Talk to AI Friend about this chat",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    TextButton(onClick = { showPreferences = !showPreferences }) {
                        Text(
                            text = thread.preferredStyle?.let { "${it.badge} ${it.label}" } ?: "Style",
                            maxLines = 1
                        )
                        Icon(
                            imageVector = if (showPreferences) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Chat Reply Mode quick selector
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Chat Reply Mode",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ContactReplyMode.entries.forEach { mode ->
                            val chipLabel = when (mode) {
                                ContactReplyMode.DEFAULT -> "Global"
                                ContactReplyMode.AUTO -> "Auto"
                                ContactReplyMode.MANUAL -> "Manual"
                                ContactReplyMode.SILENT -> "Off"
                            }
                            FilterChip(
                                selected = thread.replyMode == mode,
                                onClick = { onUpdateReplyMode(mode) },
                                label = { Text(chipLabel) }
                            )
                        }
                    }
                    if (thread.replyMode == ContactReplyMode.SILENT) {
                        Text(
                            text = "Won't reply or draft for this contact until you change it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                AnimatedVisibility(visible = showPreferences) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Choose how to reply to ${thread.contactName}:",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = thread.preferredStyle == null,
                                    onClick = { onUpdatePreferences(null, thread.assignedAgentId) },
                                    label = { Text("Agent Default") }
                                )
                            }
                            items(ReplyStyle.entries) { style ->
                                FilterChip(
                                    selected = thread.preferredStyle == style,
                                    onClick = { onUpdatePreferences(style, thread.assignedAgentId) },
                                    label = { Text("${style.badge} ${style.label}") }
                                )
                            }
                        }

                        Text(
                            text = "Assigned Agent:",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item {
                                FilterChip(
                                    selected = thread.assignedAgentId == null,
                                    onClick = { onUpdatePreferences(thread.preferredStyle, null) },
                                    label = { Text("Auto-Match") }
                                )
                            }
                            items(agents, key = { it.id }) { agent ->
                                FilterChip(
                                    selected = thread.assignedAgentId == agent.id,
                                    onClick = { onUpdatePreferences(thread.preferredStyle, agent.id) },
                                    label = { Text("${agent.emoji} ${agent.name}") }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = thread.isVip,
                                onClick = {
                                    onUpdateContactMeta(thread.contactNotes, !thread.isVip, thread.isBlocked)
                                },
                                label = { Text("⭐ VIP") }
                            )
                            FilterChip(
                                selected = thread.isBlocked,
                                onClick = {
                                    onUpdateContactMeta(thread.contactNotes, thread.isVip, !thread.isBlocked)
                                },
                                label = { Text("🚫 Block Auto-Reply") }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = contactNoteDraft,
                                onValueChange = { contactNoteDraft = it },
                                label = { Text("Contact Memory Note") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = {
                                    onUpdateContactMeta(contactNoteDraft, thread.isVip, thread.isBlocked)
                                }
                            ) {
                                Text("Save Note")
                            }
                        }
                    }
                }
                HorizontalDivider()
            }
        }

        // Messages history
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No messages recorded in this thread yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(messages, key = { it.id }) { message ->
                    ThreadMessageBubble(
                        message = message,
                        translatedText = translatedMessages[message.id],
                        onTranslate = if (message.isIncoming) {
                            { onTranslateMessage(message.id, message.text) }
                        } else null
                    )
                }
            }
        }

        // Bottom reply options + composer
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onGenerateSuggestions,
                        enabled = !isGeneratingSuggestions,
                        modifier = Modifier.weight(1f, fill = false),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        if (isGeneratingSuggestions) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Thinking...")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Generate 3 AI Reply Options")
                        }
                    }

                    Text(
                        text = if (hasLiveReply) "Sends live" else "Local log",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (suggestions != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = replyText == suggestions.friendOption,
                            onClick = { replyText = suggestions.friendOption },
                            label = { Text("😊 Friend") }
                        )
                        FilterChip(
                            selected = replyText == suggestions.chillOption,
                            onClick = { replyText = suggestions.chillOption },
                            label = { Text("😎 Chill") }
                        )
                        FilterChip(
                            selected = replyText == suggestions.politeOption,
                            onClick = { replyText = suggestions.politeOption },
                            label = { Text("🙏 Polite") }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        placeholder = { Text("Write or pick a reply...") },
                        modifier = Modifier.weight(1f),
                        maxLines = 4,
                        shape = RoundedCornerShape(20.dp)
                    )
                    IconButton(
                        onClick = {
                            val toSend = replyText.trim()
                            if (toSend.isNotEmpty()) {
                                onSendReply(toSend)
                                replyText = ""
                            }
                        },
                        enabled = !isBusy && replyText.isNotBlank()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send reply",
                            tint = if (replyText.isNotBlank()) {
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
}

@Composable
private fun ThreadMessageBubble(
    message: ChatMessage,
    translatedText: String? = null,
    onTranslate: (() -> Unit)? = null
) {
    val alignment = if (message.isIncoming) Alignment.Start else Alignment.End
    val containerColor = when {
        message.isIncoming -> MaterialTheme.colorScheme.surfaceContainerHigh
        message.isAiGenerated -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val textColor = when {
        message.isIncoming -> MaterialTheme.colorScheme.onSurface
        message.isAiGenerated -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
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
                bottomStart = if (message.isIncoming) 4.dp else 18.dp,
                bottomEnd = if (message.isIncoming) 18.dp else 4.dp
            ),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val badgeText = when {
                    message.isIncoming -> message.senderName
                    message.isAiGenerated -> "🤖 AI · ${message.agentName ?: "Auto-Reply"}"
                    else -> "You (Manual)"
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor.copy(alpha = 0.8f)
                )
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor
                )
                if (!translatedText.isNullOrBlank()) {
                    Text(
                        text = "🌐 $translatedText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatShortTimestamp(message.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor.copy(alpha = 0.65f)
                    )
                    if (!message.isIncoming) {
                        Text(
                            text = "· ${message.deliveryStatus}",
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor.copy(alpha = 0.65f)
                        )
                    } else if (onTranslate != null && translatedText == null) {
                        Text(
                            text = "· 🌐 Translate",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable(onClick = onTranslate)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallTagChip(
    text: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

private fun formatShortTimestamp(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    val diffMs = System.currentTimeMillis() - timestampMs
    return when {
        diffMs < 60_000L -> "Just now"
        diffMs < 60 * 60_000L -> "${diffMs / 60_000L}m ago"
        diffMs < 24 * 60 * 60_000L -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestampMs))
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMs))
    }
}
