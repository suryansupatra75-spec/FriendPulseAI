package com.friendpulse.ai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.friendpulse.ai.model.AiProviderType
import com.friendpulse.ai.model.ELEVEN_LABS_FEMALE_PRESETS
import com.friendpulse.ai.model.EmojiLevel
import com.friendpulse.ai.model.ReplyLanguageMode
import com.friendpulse.ai.model.ReplyLength
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.model.VoiceMacro
import com.friendpulse.ai.ui.MainUiState
import com.friendpulse.ai.ui.MainViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    val settings = uiState.settings
    var showApiKey by remember { mutableStateOf(false) }
    var showElevenLabsKey by remember { mutableStateOf(false) }
    var showFreeKeyGuide by remember { mutableStateOf(false) }
    var showAddMacroDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current
    var cooldownSliderValue by remember(settings.cooldownSeconds) {
        mutableFloatStateOf(settings.cooldownSeconds.toFloat().coerceIn(0f, 120f))
    }
    var batchDelaySlider by remember(settings.batchDelaySeconds) {
        mutableFloatStateOf(settings.batchDelaySeconds.toFloat().coerceIn(0f, 10f))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Settings & Free AI",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "100% free AI engines, personal voice & safety limits",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 1. Free AI Provider Selector
        item {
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
                        text = "Free AI Provider ($0)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    AiProviderType.entries.forEach { provider ->
                        val selected = settings.providerType == provider
                        Surface(
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(
                                1.dp,
                                if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                    viewModel.updateSettings {
                                        it.copy(
                                            providerType = provider,
                                            customBaseUrl = "",
                                            modelName = ""
                                        )
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = {
                                        viewModel.updateSettings {
                                            it.copy(
                                                providerType = provider,
                                                customBaseUrl = "",
                                                modelName = ""
                                            )
                                        }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = provider.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = provider.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    if (settings.providerType != AiProviderType.OFFLINE_FRIEND) {
                        OutlinedTextField(
                            value = settings.apiKey,
                            onValueChange = { key ->
                                viewModel.updateSettings { it.copy(apiKey = key) }
                            },
                            label = {
                                Text(
                                    if (settings.providerType.requiresKey) {
                                        "Free API Key"
                                    } else {
                                        "API Key (optional for local Ollama)"
                                    }
                                )
                            },
                            singleLine = true,
                            visualTransformation = if (showApiKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        imageVector = if (showApiKey) {
                                            Icons.Filled.VisibilityOff
                                        } else {
                                            Icons.Filled.Visibility
                                        },
                                        contentDescription = "Toggle key visibility"
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = settings.modelName,
                            onValueChange = { model ->
                                viewModel.updateSettings { it.copy(modelName = model) }
                            },
                            label = { Text("Model Name") },
                            placeholder = { Text(settings.providerType.defaultModel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = settings.customBaseUrl,
                            onValueChange = { url ->
                                viewModel.updateSettings { it.copy(customBaseUrl = url) }
                            },
                            label = { Text("Base URL") },
                            placeholder = { Text(settings.providerType.defaultBaseUrl) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Button(
                        onClick = viewModel::testAiConnection,
                        enabled = !uiState.isTestingConnection,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (uiState.isTestingConnection) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Testing Connection...")
                        } else {
                            Text("Test AI Connection")
                        }
                    }

                    if (!uiState.connectionTestMessage.isNullOrBlank()) {
                        val isOk = uiState.connectionTestSuccess == true
                        Surface(
                            color = if (isOk) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isOk) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = if (isOk) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = uiState.connectionTestMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isOk) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider()

                    // Expandable Free API Key Guide
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable { showFreeKeyGuide = !showFreeKeyGuide }
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "How to get a $0 Free API Key",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Icon(
                            imageVector = if (showFreeKeyGuide) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null
                        )
                    }

                    AnimatedVisibility(visible = showFreeKeyGuide) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "1. Offline Friend Brain ($0, Zero Setup): Works immediately with no internet or API key.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "2. Google Gemini Free Tier ($0): Open aistudio.google.com, sign in with Google, tap 'Get API key' -> 'Create API key', and paste it above.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "3. Groq Free Tier ($0): Open console.groq.com -> API Keys -> Create API Key for ultra-fast free Llama 3.3 responses.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "4. OpenRouter Free / Ollama ($0): Use ':free' models on openrouter.ai, or point Base URL to your local Ollama server (e.g. http://192.168.1.50:11434/v1) with no key.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Reply Style & Personal Vibe
        item {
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
                    Text(
                        text = "Your Voice & Default Style",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = "Reply Language",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReplyLanguageMode.entries.forEach { mode ->
                            val chipLabel = if (mode == ReplyLanguageMode.AUTO_DETECT) {
                                "Auto-Match (Hindi / Hinglish / English)"
                            } else {
                                mode.label
                            }
                            FilterChip(
                                selected = settings.replyLanguageMode == mode,
                                onClick = { viewModel.updateReplyLanguageMode(mode) },
                                label = { Text(chipLabel) }
                            )
                        }
                    }
                    Text(
                        text = settings.replyLanguageMode.directive,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    HorizontalDivider()

                    Text(
                        text = "Default Reply Style",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReplyStyle.entries.forEach { style ->
                            FilterChip(
                                selected = settings.defaultStyle == style,
                                onClick = {
                                    viewModel.updateSettings { it.copy(defaultStyle = style) }
                                },
                                label = { Text("${style.badge} ${style.label}") }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = settings.userDisplayName,
                        onValueChange = { name ->
                            viewModel.updateSettings { it.copy(userDisplayName = name) }
                        },
                        label = { Text("Your Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = settings.userPersonaNotes,
                        onValueChange = { notes ->
                            viewModel.updateSettings { it.copy(userPersonaNotes = notes) }
                        },
                        label = { Text("Personal Vibe Notes (so AI sounds like you!)") },
                        placeholder = { Text("e.g. Keep texts warm, casual, lowercase ok, light emoji") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 2b. Voice & Speech
        item {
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
                    Text(
                        text = "Voice & Speech",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    SettingsToggleRow(
                        title = "Speak Text Replies Aloud",
                        subtitle = "Automatically read Friend AI replies out loud even when chatting by text.",
                        checked = settings.voiceAutoSpeakTextReplies,
                        onCheckedChange = viewModel::updateVoiceAutoSpeak
                    )

                    HorizontalDivider()

                    Text(
                        text = "Voice Language",
                        style = MaterialTheme.typography.labelLarge
                    )
                    val voiceLanguages = listOf(
                        "en-IN" to "English / Hinglish (India)",
                        "hi-IN" to "Hindi (हिन्दी)",
                        "en-US" to "English (US)"
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        voiceLanguages.forEach { (tag, label) ->
                            FilterChip(
                                selected = settings.voiceLanguageTag == tag,
                                onClick = { viewModel.updateVoiceLanguageTag(tag) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        // 2c. Girl Voice & ElevenLabs API
        item {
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
                    Text(
                        text = "Girl Voice & ElevenLabs API",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    SettingsToggleRow(
                        title = "Enable ElevenLabs Natural Voice",
                        subtitle = "Uses ultra-natural ElevenLabs female voices during calls & replies (falls back to device female voice if offline).",
                        checked = settings.elevenLabsEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.updateElevenLabsSettings(
                                enabled = enabled,
                                apiKey = settings.elevenLabsApiKey,
                                voiceId = settings.elevenLabsVoiceId,
                                modelId = settings.elevenLabsModelId
                            )
                        }
                    )

                    OutlinedTextField(
                        value = settings.elevenLabsApiKey,
                        onValueChange = { key ->
                            viewModel.updateElevenLabsSettings(
                                enabled = settings.elevenLabsEnabled,
                                apiKey = key,
                                voiceId = settings.elevenLabsVoiceId,
                                modelId = settings.elevenLabsModelId
                            )
                        },
                        label = { Text("ElevenLabs API Key") },
                        singleLine = true,
                        visualTransformation = if (showElevenLabsKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showElevenLabsKey = !showElevenLabsKey }) {
                                Icon(
                                    imageVector = if (showElevenLabsKey) {
                                        Icons.Filled.VisibilityOff
                                    } else {
                                        Icons.Filled.Visibility
                                    },
                                    contentDescription = "Toggle ElevenLabs key visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Female Voice Presets",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ELEVEN_LABS_FEMALE_PRESETS.forEach { preset ->
                            FilterChip(
                                selected = settings.elevenLabsVoiceId == preset.voiceId,
                                onClick = {
                                    viewModel.updateElevenLabsSettings(
                                        enabled = settings.elevenLabsEnabled,
                                        apiKey = settings.elevenLabsApiKey,
                                        voiceId = preset.voiceId,
                                        modelId = settings.elevenLabsModelId
                                    )
                                },
                                label = { Text("${preset.name} (${preset.description})") }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = settings.elevenLabsVoiceId,
                        onValueChange = { voiceId ->
                            viewModel.updateElevenLabsSettings(
                                enabled = settings.elevenLabsEnabled,
                                apiKey = settings.elevenLabsApiKey,
                                voiceId = voiceId,
                                modelId = settings.elevenLabsModelId
                            )
                        },
                        label = { Text("Custom ElevenLabs Voice ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = viewModel::testElevenLabsVoice,
                        enabled = !uiState.isTestingElevenLabs,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (uiState.isTestingElevenLabs) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Testing Voice Key...")
                        } else {
                            Text("Test Voice Key")
                        }
                    }

                    if (!uiState.elevenLabsTestMessage.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = uiState.elevenLabsTestMessage,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }

        // 3. Automation Guardrails & Quiet Hours
        item {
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
                    Text(
                        text = "Automation & Safety Controls",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    SettingsToggleRow(
                        title = "Auto-Send Replies Automatically",
                        subtitle = "When OFF, FriendPulse creates 3 clickable draft options for you first.",
                        checked = settings.autoSendGlobal,
                        onCheckedChange = viewModel::toggleAutoSendGlobal
                    )

                    HorizontalDivider()

                    SettingsToggleRow(
                        title = "Ignore Group Chats",
                        subtitle = "Skip auto-replies in multi-person group conversations.",
                        checked = settings.ignoreGroupChats,
                        onCheckedChange = { ignore ->
                            viewModel.updateSettings { it.copy(ignoreGroupChats = ignore) }
                        }
                    )

                    HorizontalDivider()

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Reply Cooldown per Contact",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${cooldownSliderValue.roundToInt()}s",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "Prevents double-texting when someone sends rapid back-to-back messages.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = cooldownSliderValue,
                            onValueChange = { cooldownSliderValue = it },
                            onValueChangeFinished = {
                                viewModel.updateSettings {
                                    it.copy(cooldownSeconds = cooldownSliderValue.roundToInt())
                                }
                            },
                            valueRange = 0f..120f
                        )
                    }

                    HorizontalDivider()

                    SettingsToggleRow(
                        title = "Quiet Hours",
                        subtitle = "Pause automatic sending while you sleep (still saves message history).",
                        checked = settings.quietHoursEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.updateSettings { it.copy(quietHoursEnabled = enabled) }
                        }
                    )

                    if (settings.quietHoursEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            HourPickerCard(
                                label = "Start Hour",
                                hour24 = settings.quietStartHour,
                                onHourChange = { newHour ->
                                    viewModel.updateSettings { it.copy(quietStartHour = newHour) }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            HourPickerCard(
                                label = "End Hour",
                                hour24 = settings.quietEndHour,
                                onHourChange = { newHour ->
                                    viewModel.updateSettings { it.copy(quietEndHour = newHour) }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // 4. Smart Rules & Personality
        item {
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
                    Text(
                        text = "Smart Rules & Personality",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    SettingsToggleRow(
                        title = "OTP / Bank Shield",
                        subtitle = "Never auto-reply or draft replies to OTP codes or sensitive bank alerts.",
                        checked = settings.otpShieldEnabled,
                        onCheckedChange = { otp ->
                            viewModel.updateSmartRules(
                                vipOnly = settings.vipOnlyMode,
                                blockedCsv = settings.blockedContactsCsv,
                                otpShield = otp,
                                batchDelay = settings.batchDelaySeconds,
                                replyLength = settings.replyLength,
                                emojiLevel = settings.emojiLevel
                            )
                        }
                    )

                    HorizontalDivider()

                    SettingsToggleRow(
                        title = "VIP-Only Mode",
                        subtitle = "Only auto-reply to contacts marked as VIP ⭐ in Saved Conversations.",
                        checked = settings.vipOnlyMode,
                        onCheckedChange = { vip ->
                            viewModel.updateSmartRules(
                                vipOnly = vip,
                                blockedCsv = settings.blockedContactsCsv,
                                otpShield = settings.otpShieldEnabled,
                                batchDelay = settings.batchDelaySeconds,
                                replyLength = settings.replyLength,
                                emojiLevel = settings.emojiLevel
                            )
                        }
                    )

                    OutlinedTextField(
                        value = settings.blockedContactsCsv,
                        onValueChange = { csv ->
                            viewModel.updateSmartRules(
                                vipOnly = settings.vipOnlyMode,
                                blockedCsv = csv,
                                otpShield = settings.otpShieldEnabled,
                                batchDelay = settings.batchDelaySeconds,
                                replyLength = settings.replyLength,
                                emojiLevel = settings.emojiLevel
                            )
                        },
                        label = { Text("Blocked Contacts (comma-separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Smart Message Batch Delay",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${batchDelaySlider.roundToInt()}s",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "Waits briefly so rapid back-to-back texts combine into one smart reply.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = batchDelaySlider,
                            onValueChange = { batchDelaySlider = it },
                            onValueChangeFinished = {
                                viewModel.updateSmartRules(
                                    vipOnly = settings.vipOnlyMode,
                                    blockedCsv = settings.blockedContactsCsv,
                                    otpShield = settings.otpShieldEnabled,
                                    batchDelay = batchDelaySlider.roundToInt(),
                                    replyLength = settings.replyLength,
                                    emojiLevel = settings.emojiLevel
                                )
                            },
                            valueRange = 0f..10f
                        )
                    }

                    Text(
                        text = "Reply Length",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReplyLength.entries.forEach { length ->
                            FilterChip(
                                selected = settings.replyLength == length,
                                onClick = {
                                    viewModel.updateSmartRules(
                                        vipOnly = settings.vipOnlyMode,
                                        blockedCsv = settings.blockedContactsCsv,
                                        otpShield = settings.otpShieldEnabled,
                                        batchDelay = settings.batchDelaySeconds,
                                        replyLength = length,
                                        emojiLevel = settings.emojiLevel
                                    )
                                },
                                label = { Text(length.label) }
                            )
                        }
                    }

                    Text(
                        text = "Emoji Level",
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EmojiLevel.entries.forEach { emojiLvl ->
                            FilterChip(
                                selected = settings.emojiLevel == emojiLvl,
                                onClick = {
                                    viewModel.updateSmartRules(
                                        vipOnly = settings.vipOnlyMode,
                                        blockedCsv = settings.blockedContactsCsv,
                                        otpShield = settings.otpShieldEnabled,
                                        batchDelay = settings.batchDelaySeconds,
                                        replyLength = settings.replyLength,
                                        emojiLevel = emojiLvl
                                    )
                                },
                                label = { Text(emojiLvl.label) }
                            )
                        }
                    }
                }
            }
        }

        // 5. Voice Macros
        item {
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
                                text = "Voice Macros",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Say or type a trigger phrase in Friend AI to run actions automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = { showAddMacroDialog = true }) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add")
                        }
                    }

                    uiState.voiceMacros.forEach { macro ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "\"${macro.triggerPhrase}\" · ${macro.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Runs: ${macro.actionsCsv}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.deleteVoiceMacro(macro.id) }) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "Delete macro"
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Backup & Restore (JSON)
        item {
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
                        text = "Backup & Restore (JSON)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Export or restore your custom agents, contact memory notes, VIP/block flags, and voice macros.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = viewModel::exportBackup,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Export JSON")
                        }
                        OutlinedButton(
                            onClick = { showImportDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Import JSON")
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    if (showAddMacroDialog) {
        AddVoiceMacroDialog(
            onDismiss = { showAddMacroDialog = false },
            onSave = { macro ->
                viewModel.saveVoiceMacro(macro)
                showAddMacroDialog = false
            }
        )
    }

    val exportedJson = uiState.backupJsonText
    if (exportedJson != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissBackupDialog,
            title = { Text("Exported Backup JSON") },
            text = {
                OutlinedTextField(
                    value = exportedJson,
                    onValueChange = {},
                    readOnly = true,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(exportedJson))
                        viewModel.dismissBackupDialog()
                    }
                ) {
                    Text("Copy & Close")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissBackupDialog) {
                    Text("Close")
                }
            }
        )
    }

    if (showImportDialog) {
        var importText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Backup JSON") },
            text = {
                OutlinedTextField(
                    value = importText,
                    onValueChange = { importText = it },
                    label = { Text("Paste exported JSON here") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.importBackup(importText)
                        showImportDialog = false
                    },
                    enabled = importText.isNotBlank()
                ) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AddVoiceMacroDialog(
    onDismiss: () -> Unit,
    onSave: (VoiceMacro) -> Unit
) {
    var triggerPhrase by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var runCatchUp by remember { mutableStateOf(true) }
    var runNews by remember { mutableStateOf(true) }
    var runReport by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Voice Macro") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = triggerPhrase,
                    onValueChange = { triggerPhrase = it },
                    label = { Text("Trigger phrase (e.g. morning briefing)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Short title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = runCatchUp, onCheckedChange = { runCatchUp = it })
                    Text("Daily Catch-Up (CATCH_UP)")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = runNews, onCheckedChange = { runNews = it })
                    Text("Latest News (NEWS)")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = runReport, onCheckedChange = { runReport = it })
                    Text("AI Reply Report (REPORT)")
                }
            }
        },
        confirmButton = {
            val actions = buildList {
                if (runCatchUp) add("CATCH_UP")
                if (runNews) add("NEWS")
                if (runReport) add("REPORT")
            }
            Button(
                onClick = {
                    val now = System.currentTimeMillis()
                    onSave(
                        VoiceMacro(
                            id = "macro_$now",
                            triggerPhrase = triggerPhrase.trim(),
                            title = title.trim().ifEmpty { triggerPhrase.trim() },
                            actionsCsv = actions.joinToString(",")
                        )
                    )
                },
                enabled = triggerPhrase.isNotBlank() && actions.isNotEmpty()
            ) {
                Text("Save Macro")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun HourPickerCard(
    label: String,
    hour24: Int,
    onHourChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.small
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formatHour24(hour24),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = { onHourChange((hour24 + 23) % 24) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Text("-")
                }
                OutlinedButton(
                    onClick = { onHourChange((hour24 + 1) % 24) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    Text("+")
                }
            }
        }
    }
}

private fun formatHour24(hour24: Int): String {
    val h = hour24.coerceIn(0, 23)
    val suffix = if (h < 12) "AM" else "PM"
    val hour12 = when {
        h == 0 -> 12
        h > 12 -> h - 12
        else -> h
    }
    return "$hour12:00 $suffix"
}
