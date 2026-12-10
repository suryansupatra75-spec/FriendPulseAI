package com.friendpulse.ai.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.ui.MainUiState
import com.friendpulse.ai.ui.MainViewModel
import com.friendpulse.ai.voice.VoiceState
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun AiCallScreen(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    var showAgentPicker by remember { mutableStateOf(false) }

    val activeAgent = remember(uiState.agents, uiState.selectedFriendAgentId) {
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

    var elapsedSeconds by remember(uiState.callStartedAtMs) { mutableLongStateOf(0L) }
    LaunchedEffect(uiState.callStartedAtMs) {
        val startedAt = uiState.callStartedAtMs
        if (startedAt == null) {
            elapsedSeconds = 0L
        } else {
            while (true) {
                elapsedSeconds = ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L)
                delay(1000L)
            }
        }
    }

    val formattedDuration = remember(elapsedSeconds) {
        String.format(Locale.US, "%02d:%02d", elapsedSeconds / 60L, elapsedSeconds % 60L)
    }

    val isElevenLabsActive = uiState.settings.elevenLabsEnabled &&
        uiState.settings.elevenLabsApiKey.isNotBlank()

    val infiniteTransition = rememberInfiniteTransition(label = "callPulse")
    val animatedScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )
    val haloRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "nebulaRotation"
    )
    val shouldPulse = !uiState.isCallMuted &&
        (uiState.voiceState == VoiceState.LISTENING || uiState.voiceState == VoiceState.SPEAKING)
    val circleScale = if (shouldPulse) animatedScale else 1f

    val recentTranscript = remember(uiState.friendChatEntries) {
        uiState.friendChatEntries.takeLast(6)
    }
    val transcriptListState = rememberLazyListState()
    LaunchedEffect(recentTranscript.size) {
        if (recentTranscript.isNotEmpty()) {
            transcriptListState.animateScrollToItem(recentTranscript.size - 1)
        }
    }

    val callGradient = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF0E102B),
            Color(0xFF1A1642),
            Color(0xFF0B1326)
        )
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(callGradient)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        val isCompactHeight = maxHeight < 620.dp
        val orbBoxSize = if (isCompactHeight) 128.dp else 182.dp
        val orbCanvasSize = if (isCompactHeight) 122.dp else 174.dp
        val orbInnerSize = if (isCompactHeight) 84.dp else 118.dp
        val orbEmojiSize = if (isCompactHeight) 36.sp else 52.sp

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Bar: Agent + Voice Engine Badge + Call Timer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${activeAgent.emoji} ${activeAgent.name}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = Color(0xFF5EEAD4),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isElevenLabsActive) "ElevenLabs Female" else "Device Voice",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.92f)
                            )
                        }
                    }
                }

                Surface(
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = formattedDuration,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF5EEAD4),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Center: Pulsing Avatar + Status + Heard Caption
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 8.dp else 14.dp),
                modifier = Modifier.padding(vertical = if (isCompactHeight) 4.dp else 8.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(orbBoxSize)
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(orbCanvasSize)
                            .graphicsLayer {
                                scaleX = circleScale
                                scaleY = circleScale
                            }
                    ) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val radius = size.minDimension / 2f - 8.dp.toPx()
                        val nebulaColors = if (uiState.isCallMuted) {
                            listOf(
                                Color(0xFF64748B).copy(alpha = 0.35f),
                                Color(0xFF475569).copy(alpha = 0.2f),
                                Color(0xFF64748B).copy(alpha = 0.35f)
                            )
                        } else {
                            listOf(
                                Color(0xFFEE00FF),
                                Color(0xFF7C3AED),
                                Color(0xFF3B82F6),
                                Color(0xFF5EEAD4),
                                Color(0xFFEE00FF)
                            )
                        }
                        rotate(degrees = if (uiState.isCallMuted) 0f else haloRotation, pivot = center) {
                            drawCircle(
                                brush = Brush.sweepGradient(colors = nebulaColors, center = center),
                                radius = radius,
                                center = center,
                                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = Color.White.copy(alpha = if (uiState.isCallMuted) 0.12f else 0.72f),
                                startAngle = -35f,
                                sweepAngle = 65f,
                                useCenter = false,
                                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(orbInnerSize)
                            .clip(CircleShape)
                            .background(Color(0xFF090418)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = activeAgent.emoji, fontSize = orbEmojiSize)
                    }
                }

                val statusLabel = when {
                    uiState.isCallMuted -> "Mic Muted"
                    uiState.voiceState == VoiceState.LISTENING -> "Listening..."
                    uiState.voiceState == VoiceState.THINKING -> "Thinking..."
                    uiState.voiceState == VoiceState.SPEAKING -> "Speaking..."
                    else -> "Ready on Call"
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )

                if (!uiState.isCallMuted && uiState.voiceState == VoiceState.LISTENING) {
                    Text(
                        text = "⚡ Jarvis Hands-Free • Just Speak",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF5EEAD4)
                    )
                }

                val captionText = when {
                    uiState.voiceHeardText.isNotBlank() -> "\"${uiState.voiceHeardText}\""
                    !uiState.voiceStatusNote.isNullOrBlank() -> uiState.voiceStatusNote
                    else -> "Speak naturally — ask for news, reply reports, or say 'Reply to Maya: on my way'"
                }
                Surface(
                    color = Color.White.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = captionText,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            // Parallel Background Work Strip + Compact Recent Transcript
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (uiState.callTasks.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp)
                    ) {
                        items(uiState.callTasks, key = { it.id }) { task ->
                            val isRunning = task.status.equals("RUNNING", ignoreCase = true)
                            Surface(
                                color = if (isRunning) {
                                    Color(0xFFF59E0B).copy(alpha = 0.22f)
                                } else {
                                    Color(0xFF14B8A6).copy(alpha = 0.24f)
                                },
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isRunning) {
                                        Color(0xFFFCD34D).copy(alpha = 0.45f)
                                    } else {
                                        Color(0xFF5EEAD4).copy(alpha = 0.45f)
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isRunning) Icons.Filled.AutoAwesome else Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = if (isRunning) Color(0xFFFCD34D) else Color(0xFF5EEAD4),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (isRunning) task.title else "✓ ${task.title}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Surface(
                    color = Color.White.copy(alpha = 0.08f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .heightIn(min = 84.dp)
                ) {
                    if (recentTranscript.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Live voice call active — say anything or say 'stop' to hang up.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.68f)
                            )
                        }
                    } else {
                        LazyColumn(
                            state = transcriptListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(recentTranscript, key = { it.id }) { entry ->
                                val speaker = if (entry.isUser) "You" else entry.agentName
                                Surface(
                                    color = if (entry.isUser) {
                                        Color(0xFF4F46E5).copy(alpha = 0.35f)
                                    } else {
                                        Color.White.copy(alpha = 0.12f)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = speaker,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF5EEAD4)
                                        )
                                        Text(
                                            text = entry.text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.94f),
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Bottom Call Controls: Mute, Agent Switcher, End Call
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = viewModel::toggleCallMute,
                        modifier = Modifier.size(60.dp),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (uiState.isCallMuted) {
                                Color.White
                            } else {
                                Color.White.copy(alpha = 0.16f)
                            },
                            contentColor = if (uiState.isCallMuted) {
                                Color(0xFF0E102B)
                            } else {
                                Color.White
                            }
                        )
                    ) {
                        Icon(
                            imageVector = if (uiState.isCallMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            contentDescription = if (uiState.isCallMuted) "Unmute" else "Mute",
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Text(
                        text = if (uiState.isCallMuted) "Muted" else "Mute",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showAgentPicker = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SmartToy,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "${activeAgent.emoji} Switch",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White
                            )
                        }
                    }
                    Text(
                        text = "Agent",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = viewModel::endLiveCall,
                        modifier = Modifier.size(64.dp),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color(0xFFEF4444),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CallEnd,
                            contentDescription = "End Call",
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Text(
                        text = "End Call",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }

    if (showAgentPicker) {
        AlertDialog(
            onDismissRequest = { showAgentPicker = false },
            title = { Text("Switch AI Friend on Call") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.agents.forEach { agent ->
                        val selected = agent.id == activeAgent.id
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.selectFriendAgent(agent.id)
                                    showAgentPicker = false
                                },
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(text = agent.emoji, fontSize = 20.sp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = agent.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = agent.roleSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAgentPicker = false }) {
                    Text("Close")
                }
            }
        )
    }
}
