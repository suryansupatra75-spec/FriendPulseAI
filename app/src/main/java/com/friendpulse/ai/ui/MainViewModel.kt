package com.friendpulse.ai.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.friendpulse.ai.FriendPulseApp
import com.friendpulse.ai.ai.ElevenLabsTtsClient
import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.AppSettings
import com.friendpulse.ai.model.AutomationStats
import com.friendpulse.ai.model.ChatMessage
import com.friendpulse.ai.model.ConnectedApp
import com.friendpulse.ai.model.ContactReplyMode
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.EmojiLevel
import com.friendpulse.ai.model.FollowUpReminder
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.model.OrbVisualStyle
import com.friendpulse.ai.model.PendingDraft
import com.friendpulse.ai.model.QuickStatusMode
import com.friendpulse.ai.model.ReplyLanguageMode
import com.friendpulse.ai.model.ReplyLength
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.model.ReplySuggestions
import com.friendpulse.ai.model.VoiceMacro
import com.friendpulse.ai.service.AutoReplyOrchestrator
import com.friendpulse.ai.service.FriendPulseAccessibilityService
import com.friendpulse.ai.service.NotificationAccessHelper
import com.friendpulse.ai.service.RemoteInputCache
import com.friendpulse.ai.voice.VoiceState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppTab(val label: String) {
    HOME("Home"),
    CHATS("Chats"),
    FRIEND_AI("Friend AI"),
    AGENTS("Agents"),
    SETTINGS("Settings")
}

data class MainUiState(
    val activeTab: AppTab = AppTab.HOME,
    val settings: AppSettings = AppSettings(),
    val stats: AutomationStats = AutomationStats(),
    val connectedApps: List<ConnectedApp> = emptyList(),
    val pendingDrafts: List<PendingDraft> = emptyList(),
    val threads: List<ConversationThread> = emptyList(),
    val selectedThreadId: String? = null,
    val selectedThread: ConversationThread? = null,
    val selectedThreadMessages: List<ChatMessage> = emptyList(),
    val selectedThreadHasLiveReply: Boolean = false,
    val selectedThreadSuggestions: ReplySuggestions? = null,
    val agents: List<AiAgent> = emptyList(),
    val selectedFriendAgentId: String = "agent_buddy",
    val referencedThreadId: String? = null,
    val referencedThread: ConversationThread? = null,
    val friendChatEntries: List<FriendChatEntry> = emptyList(),
    val hasNotificationAccess: Boolean = false,
    val hasPostNotificationsPermission: Boolean = true,
    val isIgnoringBatteryOptimizations: Boolean = true,
    val hasOverlayPermission: Boolean = false,
    val hasAccessibilityAccess: Boolean = false,
    val voiceState: VoiceState = VoiceState.IDLE,
    val isContinuousVoiceActive: Boolean = false,
    val voiceHeardText: String = "",
    val voiceStatusNote: String? = null,
    val isInLiveCall: Boolean = false,
    val isCallMuted: Boolean = false,
    val callStartedAtMs: Long? = null,
    val callTasks: List<AutoReplyOrchestrator.CallTaskStatus> = emptyList(),
    val lastAutomationStatus: String = "Waiting for incoming messages",
    val elevenLabsTestMessage: String? = null,
    val isTestingElevenLabs: Boolean = false,
    val followUps: List<FollowUpReminder> = emptyList(),
    val voiceMacros: List<VoiceMacro> = emptyList(),
    val dailyCatchUpText: String? = null,
    val isGeneratingCatchUp: Boolean = false,
    val translatedMessages: Map<Long, String> = emptyMap(),
    val backupJsonText: String? = null,
    val isBusy: Boolean = false,
    val isGeneratingSuggestions: Boolean = false,
    val isSendingFriendChat: Boolean = false,
    val isTestingConnection: Boolean = false,
    val isSimulating: Boolean = false,
    val lastSimulationResult: AutoReplyOrchestrator.AutoReplyResult? = null,
    val connectionTestMessage: String? = null,
    val connectionTestSuccess: Boolean? = null,
    val statusBanner: String? = null,
    val snackbarMessage: String? = null
)

private data class DbSnapshot(
    val stats: AutomationStats = AutomationStats(),
    val connectedApps: List<ConnectedApp> = emptyList(),
    val pendingDrafts: List<PendingDraft> = emptyList(),
    val threads: List<ConversationThread> = emptyList(),
    val selectedThread: ConversationThread? = null,
    val selectedThreadMessages: List<ChatMessage> = emptyList(),
    val agents: List<AiAgent> = emptyList(),
    val referencedThread: ConversationThread? = null,
    val friendChatEntries: List<FriendChatEntry> = emptyList(),
    val followUps: List<FollowUpReminder> = emptyList(),
    val voiceMacros: List<VoiceMacro> = emptyList()
)

private data class ControlState(
    val activeTab: AppTab = AppTab.HOME,
    val selectedThreadId: String? = null,
    val selectedThreadHasLiveReply: Boolean = false,
    val selectedFriendAgentId: String = "agent_buddy",
    val referencedThreadId: String? = null,
    val hasNotificationAccess: Boolean = false,
    val hasPostNotificationsPermission: Boolean = true,
    val isIgnoringBatteryOptimizations: Boolean = true,
    val hasOverlayPermission: Boolean = false,
    val hasAccessibilityAccess: Boolean = false,
    val isBusy: Boolean = false,
    val isGeneratingSuggestions: Boolean = false,
    val isSendingFriendChat: Boolean = false,
    val isTestingConnection: Boolean = false,
    val isSimulating: Boolean = false,
    val selectedThreadSuggestions: ReplySuggestions? = null,
    val lastSimulationResult: AutoReplyOrchestrator.AutoReplyResult? = null,
    val connectionTestMessage: String? = null,
    val connectionTestSuccess: Boolean? = null,
    val elevenLabsTestMessage: String? = null,
    val isTestingElevenLabs: Boolean = false,
    val dailyCatchUpText: String? = null,
    val isGeneratingCatchUp: Boolean = false,
    val translatedMessages: Map<Long, String> = emptyMap(),
    val backupJsonText: String? = null,
    val statusBanner: String? = null,
    val snackbarMessage: String? = null
)

private data class VoiceUiSnapshot(
    val voiceState: VoiceState = VoiceState.IDLE,
    val isContinuousVoiceActive: Boolean = false,
    val voiceHeardText: String = "",
    val voiceStatusNote: String? = null,
    val isCallMuted: Boolean = false,
    val callStartedAtMs: Long? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application as FriendPulseApp
    private val repository = appContext.container.repository
    private val settingsStore = appContext.container.settingsStore
    private val aiClient = appContext.container.aiClient
    private val orchestrator = appContext.container.orchestrator
    private val voiceController = appContext.container.voiceController
    private val elevenLabsClient = ElevenLabsTtsClient()

    private val controlState = MutableStateFlow(ControlState())
    private val dbSnapshot = MutableStateFlow(DbSnapshot())

    private val voiceUiFlow = combine(
        combine(
            voiceController.voiceState,
            voiceController.continuousMode,
            voiceController.lastHeardText,
            voiceController.statusNote
        ) { vState, continuous, heard, note ->
            VoiceUiSnapshot(
                voiceState = vState,
                isContinuousVoiceActive = continuous,
                voiceHeardText = heard,
                voiceStatusNote = note
            )
        },
        combine(
            voiceController.isMuted,
            voiceController.callStartedAtMs
        ) { muted, startedAt -> muted to startedAt }
    ) { base, (muted, startedAt) ->
        base.copy(
            isCallMuted = muted,
            callStartedAtMs = startedAt
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        settingsStore.observeSettings(),
        dbSnapshot,
        controlState,
        voiceUiFlow,
        combine(orchestrator.callTasks, orchestrator.lastAutomationStatus) { tasks, status ->
            tasks to status
        }
    ) { settings, snapshot, controls, voiceUi, (callTasks, automationStatus) ->
        val effectiveAgentId = if (snapshot.agents.isNotEmpty() &&
            snapshot.agents.none { it.id == controls.selectedFriendAgentId }
        ) {
            snapshot.agents.first().id
        } else {
            controls.selectedFriendAgentId
        }

        MainUiState(
            activeTab = controls.activeTab,
            settings = settings,
            stats = snapshot.stats,
            connectedApps = snapshot.connectedApps,
            pendingDrafts = snapshot.pendingDrafts,
            threads = snapshot.threads,
            selectedThreadId = controls.selectedThreadId,
            selectedThread = snapshot.selectedThread,
            selectedThreadMessages = snapshot.selectedThreadMessages,
            selectedThreadHasLiveReply = controls.selectedThreadHasLiveReply,
            selectedThreadSuggestions = controls.selectedThreadSuggestions,
            agents = snapshot.agents,
            selectedFriendAgentId = effectiveAgentId,
            referencedThreadId = controls.referencedThreadId,
            referencedThread = snapshot.referencedThread,
            friendChatEntries = snapshot.friendChatEntries,
            hasNotificationAccess = controls.hasNotificationAccess,
            hasPostNotificationsPermission = controls.hasPostNotificationsPermission,
            isIgnoringBatteryOptimizations = controls.isIgnoringBatteryOptimizations,
            hasOverlayPermission = controls.hasOverlayPermission,
            hasAccessibilityAccess = controls.hasAccessibilityAccess,
            voiceState = voiceUi.voiceState,
            isContinuousVoiceActive = voiceUi.isContinuousVoiceActive,
            voiceHeardText = voiceUi.voiceHeardText,
            voiceStatusNote = voiceUi.voiceStatusNote,
            isInLiveCall = voiceUi.callStartedAtMs != null,
            isCallMuted = voiceUi.isCallMuted,
            callStartedAtMs = voiceUi.callStartedAtMs,
            callTasks = callTasks,
            lastAutomationStatus = automationStatus,
            elevenLabsTestMessage = controls.elevenLabsTestMessage,
            isTestingElevenLabs = controls.isTestingElevenLabs,
            followUps = snapshot.followUps,
            voiceMacros = snapshot.voiceMacros,
            dailyCatchUpText = controls.dailyCatchUpText,
            isGeneratingCatchUp = controls.isGeneratingCatchUp,
            translatedMessages = controls.translatedMessages,
            backupJsonText = controls.backupJsonText,
            isBusy = controls.isBusy,
            isGeneratingSuggestions = controls.isGeneratingSuggestions,
            isSendingFriendChat = controls.isSendingFriendChat,
            isTestingConnection = controls.isTestingConnection,
            isSimulating = controls.isSimulating,
            lastSimulationResult = controls.lastSimulationResult,
            connectionTestMessage = controls.connectionTestMessage,
            connectionTestSuccess = controls.connectionTestSuccess,
            statusBanner = controls.statusBanner,
            snackbarMessage = controls.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = MainUiState()
    )

    init {
        refreshPermissions()
        observeDatabaseChanges()
    }

    private fun observeDatabaseChanges() {
        viewModelScope.launch {
            combine(
                repository.observeDataVersion(),
                controlState.map {
                    Triple(it.selectedThreadId, it.selectedFriendAgentId, it.referencedThreadId)
                }.distinctUntilChanged()
            ) { _, selection -> selection }
                .collect { (selectedThreadId, friendAgentId, referencedThreadId) ->
                    loadSnapshot(selectedThreadId, friendAgentId, referencedThreadId)
                }
        }
    }

    private suspend fun loadSnapshot(
        selectedThreadId: String?,
        friendAgentId: String,
        referencedThreadId: String?
    ) {
        val snapshot = withContext(Dispatchers.IO) {
            val agents = repository.getAllAgents()
            val resolvedAgentId = if (agents.isNotEmpty() && agents.none { it.id == friendAgentId }) {
                agents.first().id
            } else {
                friendAgentId
            }
            val thread = selectedThreadId?.let { repository.getThread(it) }
            val messages = selectedThreadId?.let { repository.getMessagesForThread(it, limit = 80) }.orEmpty()
            val referenced = referencedThreadId?.let { repository.getThread(it) }
            val friendEntries = repository.getFriendChatEntries(friendSessionKey(resolvedAgentId), limit = 60)
            val followUps = repository.getFollowUps(includeCompleted = false)
            val voiceMacros = repository.getVoiceMacros()

            DbSnapshot(
                stats = repository.getStats(),
                connectedApps = repository.getConnectedApps(),
                pendingDrafts = repository.getPendingDrafts(),
                threads = repository.getAllThreads(),
                selectedThread = thread,
                selectedThreadMessages = messages,
                agents = agents,
                referencedThread = referenced,
                friendChatEntries = friendEntries,
                followUps = followUps,
                voiceMacros = voiceMacros
            )
        }
        dbSnapshot.value = snapshot
    }

    fun selectTab(tab: AppTab) {
        controlState.update { it.copy(activeTab = tab) }
    }

    fun refreshPermissions() {
        val notifAccess = NotificationAccessHelper.isNotificationServiceEnabled(appContext)
        val ignoringBattery = NotificationAccessHelper.isIgnoringBatteryOptimizations(appContext)
        val overlayGranted = NotificationAccessHelper.canDrawOverlays(appContext)
        val accessibilityGranted = FriendPulseAccessibilityService.isEnabled()
        val postNotifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val selectedThreadId = controlState.value.selectedThreadId
        val liveReply = selectedThreadId?.let { RemoteInputCache.hasLiveReplyAction(it) } ?: false

        controlState.update {
            it.copy(
                selectedThreadHasLiveReply = liveReply,
                hasNotificationAccess = notifAccess,
                hasPostNotificationsPermission = postNotifGranted,
                isIgnoringBatteryOptimizations = ignoringBattery,
                hasOverlayPermission = overlayGranted,
                hasAccessibilityAccess = accessibilityGranted
            )
        }
    }

    fun openNotificationSettings() {
        NotificationAccessHelper.openNotificationListenerSettings(appContext)
    }

    fun openAppInfoSettings() {
        NotificationAccessHelper.openAppDetailsSettings(appContext)
    }

    fun openBatteryOptimizationSettings() {
        NotificationAccessHelper.openBatteryOptimizationSettings(appContext)
    }

    fun openOverlaySettings() {
        NotificationAccessHelper.openOverlaySettings(appContext)
    }

    fun openAccessibilitySettings() {
        FriendPulseAccessibilityService.openAccessibilitySettings(appContext)
    }

    fun toggleFloatingOverlay(enabled: Boolean) {
        if (enabled && !NotificationAccessHelper.canDrawOverlays(appContext)) {
            controlState.update {
                it.copy(
                    hasOverlayPermission = false,
                    snackbarMessage = "Grant 'Display over other apps' permission to show the floating popup."
                )
            }
            NotificationAccessHelper.openOverlaySettings(appContext)
            return
        }

        settingsStore.updateSettings { it.copy(floatingOverlayEnabled = enabled) }
        if (enabled) {
            NotificationAccessHelper.startFloatingService(appContext)
            controlState.update {
                it.copy(snackbarMessage = "Floating AI popup enabled! It stays ready over other apps.")
            }
        } else {
            NotificationAccessHelper.stopFloatingService(appContext)
            controlState.update {
                it.copy(snackbarMessage = "Floating AI popup turned off.")
            }
        }
    }

    fun setFloatingIslandMode(islandMode: Boolean) {
        val updated = settingsStore.updateSettings { it.copy(floatingIslandMode = islandMode) }
        if (updated.floatingOverlayEnabled && NotificationAccessHelper.canDrawOverlays(appContext)) {
            NotificationAccessHelper.startFloatingService(appContext)
        }
    }

    fun updateOrbVisualStyle(style: OrbVisualStyle) {
        val updated = settingsStore.updateSettings { it.copy(orbVisualStyle = style) }
        if (updated.floatingOverlayEnabled && NotificationAccessHelper.canDrawOverlays(appContext)) {
            NotificationAccessHelper.startFloatingService(appContext)
        }
    }

    fun toggleMasterAutoReply(enabled: Boolean) {
        settingsStore.updateSettings { it.copy(masterAutoReplyEnabled = enabled) }
        val banner = if (enabled) {
            if (controlState.value.hasNotificationAccess) {
                "Auto-Reply is ON and listening for enabled messaging apps."
            } else {
                "Auto-Reply is ON. Enable Notification Access to reply to live messages."
            }
        } else {
            "Auto-Reply paused. Incoming messages are still logged for review."
        }
        controlState.update { it.copy(snackbarMessage = banner) }
    }

    fun toggleAutoSendGlobal(enabled: Boolean) {
        settingsStore.updateSettings { it.copy(autoSendGlobal = enabled) }
        val msg = if (enabled) {
            "Auto-Send enabled for agents configured to auto-send."
        } else {
            "Safe Draft Mode enabled: replies wait for your tap before sending."
        }
        controlState.update { it.copy(snackbarMessage = msg) }
    }

    fun toggleConnectedApp(packageName: String, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setAppEnabled(packageName, enabled)
        }
    }

    fun addCustomApp(packageName: String, displayName: String) {
        val cleanedPkg = packageName.trim()
        if (cleanedPkg.isEmpty()) {
            controlState.update { it.copy(snackbarMessage = "Enter a valid Android package name.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.addCustomApp(cleanedPkg, displayName.trim())
            controlState.update {
                it.copy(snackbarMessage = "Added ${displayName.trim().ifEmpty { cleanedPkg }} to Connected Apps.")
            }
        }
    }

    fun approveDraft(draft: PendingDraft, text: String) {
        val finalText = text.trim()
        if (finalText.isEmpty()) {
            controlState.update { it.copy(snackbarMessage = "Reply text cannot be empty.") }
            return
        }
        viewModelScope.launch {
            controlState.update { it.copy(isBusy = true) }
            try {
                val sentLive = withContext(Dispatchers.IO) {
                    orchestrator.sendPendingDraft(appContext, draft, finalText)
                }
                val feedback = if (sentLive) {
                    "Sent reply to ${draft.contactName} on ${draft.appName}."
                } else {
                    "Saved reply for ${draft.contactName} (live notification reply expired)."
                }
                controlState.update { it.copy(snackbarMessage = feedback) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                controlState.update {
                    it.copy(snackbarMessage = "Could not send draft: ${e.message ?: "error"}")
                }
            } finally {
                controlState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun dismissDraft(draftId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            orchestrator.dismissPendingDraft(draftId)
            controlState.update { it.copy(snackbarMessage = "Draft dismissed.") }
        }
    }

    fun simulateMessage(
        packageName: String,
        contactName: String,
        text: String,
        isGroup: Boolean = false
    ) {
        val cleanedContact = contactName.trim().ifEmpty { "Maya Lin" }
        val cleanedText = text.trim()
        if (cleanedText.isEmpty()) {
            controlState.update { it.copy(snackbarMessage = "Type or pick a test message first.") }
            return
        }
        viewModelScope.launch {
            controlState.update { it.copy(isSimulating = true) }
            try {
                val result = withContext(Dispatchers.IO) {
                    orchestrator.simulateIncomingMessage(
                        context = appContext,
                        packageName = packageName,
                        contactName = cleanedContact,
                        incomingText = cleanedText,
                        isGroup = isGroup
                    )
                }
                val summary = when {
                    !result.sentText.isNullOrBlank() ->
                        "Replied to $cleanedContact: \"${result.sentText}\""
                    result.draftId != null ->
                        "Draft ready for $cleanedContact (${result.note.ifBlank { "check Pending Approvals" }})"
                    else ->
                        result.note.ifBlank { "Simulated message recorded (${result.actionTaken})." }
                }
                controlState.update {
                    it.copy(
                        lastSimulationResult = result,
                        statusBanner = summary,
                        snackbarMessage = summary
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                controlState.update {
                    it.copy(
                        snackbarMessage = "Simulation error: ${e.message ?: "unexpected error"}"
                    )
                }
            } finally {
                controlState.update { it.copy(isSimulating = false) }
            }
        }
    }

    fun seedDemoChats() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.seedDemoConversationIfEmpty()
            }
            controlState.update {
                it.copy(snackbarMessage = "Sample conversations ready to explore!")
            }
        }
    }

    fun openThread(threadId: String) {
        val hasLiveReply = RemoteInputCache.hasLiveReplyAction(threadId)
        controlState.update {
            it.copy(
                activeTab = AppTab.CHATS,
                selectedThreadId = threadId,
                selectedThreadHasLiveReply = hasLiveReply,
                selectedThreadSuggestions = null
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearThreadUnread(threadId)
        }
    }

    fun closeThread() {
        controlState.update {
            it.copy(
                selectedThreadId = null,
                selectedThreadHasLiveReply = false,
                selectedThreadSuggestions = null
            )
        }
    }

    fun updateThreadPreferences(threadId: String, style: ReplyStyle?, agentId: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateThreadPreferences(threadId, style, agentId)
            controlState.update {
                it.copy(snackbarMessage = "Updated reply preferences for this contact.")
            }
        }
    }

    fun updateThreadReplyMode(threadId: String, mode: ContactReplyMode) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateThreadReplyMode(threadId, mode)
            controlState.update {
                it.copy(snackbarMessage = "Set reply mode for contact to ${mode.label}")
            }
        }
    }

    fun generateThreadSuggestions(threadId: String) {
        viewModelScope.launch {
            controlState.update { it.copy(isGeneratingSuggestions = true) }
            try {
                val suggestions = withContext(Dispatchers.IO) {
                    orchestrator.generateQuickSuggestionsForThread(threadId)
                }
                controlState.update {
                    it.copy(
                        selectedThreadSuggestions = suggestions,
                        snackbarMessage = if (suggestions == null) {
                            "Could not generate suggestions for this thread."
                        } else {
                            "Generated 3 AI reply options (${suggestions.providerUsed})."
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                controlState.update {
                    it.copy(
                        snackbarMessage = "Failed to generate suggestions: ${e.message ?: "error"}"
                    )
                }
            } finally {
                controlState.update { it.copy(isGeneratingSuggestions = false) }
            }
        }
    }

    fun sendManualThreadReply(threadId: String, text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            controlState.update { it.copy(isBusy = true) }
            try {
                val sentLive = withContext(Dispatchers.IO) {
                    orchestrator.sendManualReplyToThread(appContext, threadId, cleaned)
                }
                val msg = if (sentLive) {
                    "Reply sent directly via notification action!"
                } else {
                    "Reply saved to conversation history."
                }
                controlState.update {
                    it.copy(
                        selectedThreadSuggestions = null,
                        snackbarMessage = msg
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                controlState.update {
                    it.copy(snackbarMessage = "Failed to send reply: ${e.message ?: "error"}")
                }
            } finally {
                controlState.update { it.copy(isBusy = false) }
            }
        }
    }

    fun openFriendChatWithThread(threadId: String, agentId: String? = null) {
        val currentAgents = dbSnapshot.value.agents
        val chosenAgentId = when {
            !agentId.isNullOrBlank() -> agentId
            controlState.value.selectedFriendAgentId.isNotBlank() -> controlState.value.selectedFriendAgentId
            currentAgents.isNotEmpty() -> currentAgents.first().id
            else -> "agent_buddy"
        }
        controlState.update {
            it.copy(
                activeTab = AppTab.FRIEND_AI,
                selectedFriendAgentId = chosenAgentId,
                referencedThreadId = threadId,
                snackbarMessage = "Attached past conversation as memory for your AI friend!"
            )
        }
    }

    fun selectFriendAgent(agentId: String) {
        controlState.update { it.copy(selectedFriendAgentId = agentId) }
    }

    fun attachThreadToFriendChat(threadId: String?) {
        controlState.update { it.copy(referencedThreadId = threadId) }
    }

    fun sendFriendChat(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        val currentState = uiState.value
        val agentId = currentState.selectedFriendAgentId
        val referencedId = currentState.referencedThreadId

        viewModelScope.launch {
            controlState.update { it.copy(isSendingFriendChat = true) }
            try {
                val aiEntry = withContext(Dispatchers.IO) {
                    orchestrator.sendFriendChatMessage(
                        sessionKey = friendSessionKey(agentId),
                        agentId = agentId,
                        userText = cleaned,
                        referencedThreadId = referencedId,
                        context = appContext
                    )
                }
                if (settingsStore.currentSettings().voiceAutoSpeakTextReplies &&
                    !voiceController.continuousMode.value
                ) {
                    voiceController.speakText(aiEntry.text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                controlState.update {
                    it.copy(
                        snackbarMessage = "Could not send message: ${e.message ?: "error"}"
                    )
                }
            } finally {
                controlState.update { it.copy(isSendingFriendChat = false) }
            }
        }
    }

    fun startContinuousVoice() {
        if (!voiceController.hasRecordAudioPermission()) {
            controlState.update {
                it.copy(snackbarMessage = "Grant Microphone permission to talk in continuous voice mode.")
            }
            return
        }
        voiceController.startContinuousVoice { transcript ->
            val current = uiState.value
            val agentId = current.selectedFriendAgentId
            val referencedId = current.referencedThreadId
            try {
                val aiEntry = orchestrator.sendFriendChatMessage(
                    sessionKey = friendSessionKey(agentId),
                    agentId = agentId,
                    userText = transcript,
                    referencedThreadId = referencedId,
                    context = appContext
                )
                aiEntry.text
            } catch (e: Exception) {
                "Sorry, I ran into an error: ${e.message ?: "please try again"}"
            }
        }
    }

    fun stopContinuousVoice() {
        voiceController.stopVoice(speakGoodbye = false)
    }

    fun speakText(text: String) {
        if (text.isNotBlank()) {
            voiceController.speakText(text)
        }
    }

    fun updateVoiceAutoSpeak(enabled: Boolean) {
        settingsStore.updateSettings { it.copy(voiceAutoSpeakTextReplies = enabled) }
    }

    fun updateVoiceLanguageTag(tag: String) {
        settingsStore.updateSettings { it.copy(voiceLanguageTag = tag) }
    }

    fun startLiveCall() {
        if (!voiceController.hasRecordAudioPermission()) {
            controlState.update {
                it.copy(snackbarMessage = "Please grant Microphone permission to start Jarvis Call")
            }
            return
        }
        voiceController.startCallSession { transcript ->
            val current = uiState.value
            val agentId = current.selectedFriendAgentId
            val referencedId = current.referencedThreadId
            try {
                val aiEntry = orchestrator.sendFriendChatMessage(
                    sessionKey = friendSessionKey(agentId),
                    agentId = agentId,
                    userText = transcript,
                    referencedThreadId = referencedId,
                    context = appContext,
                    spokenCallMode = true
                )
                aiEntry.text
            } catch (e: Exception) {
                "Sorry, I hit a quick snag: ${e.message ?: "please say that again"}"
            }
        }
    }

    fun endLiveCall() {
        voiceController.endCallSession()
    }

    fun toggleCallMute() {
        voiceController.toggleMute()
    }

    fun updateElevenLabsSettings(
        enabled: Boolean,
        apiKey: String,
        voiceId: String,
        modelId: String
    ) {
        settingsStore.updateSettings {
            it.copy(
                elevenLabsEnabled = enabled,
                elevenLabsApiKey = apiKey,
                elevenLabsVoiceId = voiceId.ifBlank { "21m00Tcm4TlvDq8ikWAM" },
                elevenLabsModelId = modelId.ifBlank { "eleven_multilingual_v2" }
            )
        }
    }

    fun testElevenLabsVoice() {
        val s = settingsStore.currentSettings()
        if (s.elevenLabsApiKey.isBlank()) {
            controlState.update {
                it.copy(elevenLabsTestMessage = "Enter your ElevenLabs API key first.")
            }
            return
        }
        viewModelScope.launch {
            controlState.update {
                it.copy(isTestingElevenLabs = true, elevenLabsTestMessage = null)
            }
            try {
                val result = withContext(Dispatchers.IO) {
                    elevenLabsClient.testVoiceKey(s.elevenLabsApiKey, s.elevenLabsVoiceId)
                }
                result.fold(
                    onSuccess = { msg ->
                        controlState.update {
                            it.copy(
                                elevenLabsTestMessage = msg,
                                snackbarMessage = "ElevenLabs voice verified!"
                            )
                        }
                    },
                    onFailure = { error ->
                        val errMsg = error.message ?: "Voice key test failed"
                        controlState.update {
                            it.copy(
                                elevenLabsTestMessage = errMsg,
                                snackbarMessage = "ElevenLabs test failed: $errMsg"
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } finally {
                controlState.update { it.copy(isTestingElevenLabs = false) }
            }
        }
    }

    fun clearFriendChat() {
        val agentId = uiState.value.selectedFriendAgentId
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearFriendChat(friendSessionKey(agentId))
            controlState.update { it.copy(snackbarMessage = "Friend chat cleared.") }
        }
    }

    fun saveAgent(agent: AiAgent) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveAgent(agent)
            controlState.update {
                it.copy(snackbarMessage = "Saved agent ${agent.emoji} ${agent.name}.")
            }
        }
    }

    fun deleteAgent(agentId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteAgent(agentId)
            controlState.update { it.copy(snackbarMessage = "Agent removed or reset.") }
        }
    }

    fun toggleAgentEnabled(agent: AiAgent) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveAgent(agent.copy(enabled = !agent.enabled))
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsStore.updateSettings(transform)
    }

    fun updateReplyLanguageMode(mode: ReplyLanguageMode) {
        settingsStore.updateSettings { it.copy(replyLanguageMode = mode) }
    }

    fun testAiConnection() {
        val currentSettings = settingsStore.currentSettings()
        viewModelScope.launch {
            controlState.update {
                it.copy(
                    isTestingConnection = true,
                    connectionTestMessage = null,
                    connectionTestSuccess = null
                )
            }
            try {
                val result = withContext(Dispatchers.IO) {
                    aiClient.testConnection(currentSettings)
                }
                result.fold(
                    onSuccess = { message ->
                        controlState.update {
                            it.copy(
                                connectionTestSuccess = true,
                                connectionTestMessage = message,
                                snackbarMessage = "AI connection check passed!"
                            )
                        }
                    },
                    onFailure = { error ->
                        val msg = error.message ?: "Connection failed"
                        controlState.update {
                            it.copy(
                                connectionTestSuccess = false,
                                connectionTestMessage = msg,
                                snackbarMessage = "AI check failed: $msg"
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } finally {
                controlState.update { it.copy(isTestingConnection = false) }
            }
        }
    }

    fun dismissStatusBanner() {
        controlState.update { it.copy(statusBanner = null) }
    }

    fun consumeSnackbar() {
        controlState.update { it.copy(snackbarMessage = null) }
    }

    fun setQuickStatusMode(mode: QuickStatusMode, durationMinutes: Int) {
        val expiresAt = if (mode == QuickStatusMode.NONE || durationMinutes <= 0) {
            0L
        } else {
            System.currentTimeMillis() + durationMinutes * 60_000L
        }
        settingsStore.updateSettings {
            it.copy(
                quickStatusMode = mode,
                quickStatusExpiresAtMs = expiresAt
            )
        }
        val msg = if (mode == QuickStatusMode.NONE) {
            "Quick Status cleared."
        } else {
            "Status set to ${mode.emoji} ${mode.label}."
        }
        controlState.update { it.copy(snackbarMessage = msg) }
    }

    fun markFollowUpDone(id: Long, done: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.markFollowUpDone(id, done)
        }
    }

    fun deleteFollowUp(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteFollowUp(id)
        }
    }

    fun updateThreadContactMeta(
        threadId: String,
        notes: String,
        isVip: Boolean,
        isBlocked: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateThreadContactMeta(threadId, notes.trim(), isVip, isBlocked)
            controlState.update {
                it.copy(snackbarMessage = "Updated contact memory & rules.")
            }
        }
    }

    fun generateDailyCatchUp() {
        viewModelScope.launch {
            controlState.update { it.copy(isGeneratingCatchUp = true) }
            try {
                val digest = withContext(Dispatchers.IO) {
                    orchestrator.buildDailyCatchUpDigest()
                }
                controlState.update {
                    it.copy(
                        dailyCatchUpText = digest
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                controlState.update {
                    it.copy(
                        snackbarMessage = "Could not build catch-up: ${e.message ?: "error"}"
                    )
                }
            } finally {
                controlState.update { it.copy(isGeneratingCatchUp = false) }
            }
        }
    }

    fun dismissDailyCatchUp() {
        controlState.update { it.copy(dailyCatchUpText = null) }
    }

    fun translateMessage(messageId: Long, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            try {
                val translated = withContext(Dispatchers.IO) {
                    aiClient.translateText(settingsStore.currentSettings(), clean, "English")
                }
                controlState.update {
                    it.copy(translatedMessages = it.translatedMessages + (messageId to translated))
                }
            } catch (e: Exception) {
                controlState.update {
                    it.copy(snackbarMessage = "Translation failed: ${e.message ?: "error"}")
                }
            }
        }
    }

    fun saveVoiceMacro(macro: VoiceMacro) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveVoiceMacro(macro)
            controlState.update {
                it.copy(snackbarMessage = "Saved voice macro \"${macro.triggerPhrase}\".")
            }
        }
    }

    fun deleteVoiceMacro(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteVoiceMacro(id)
            controlState.update {
                it.copy(snackbarMessage = "Voice macro removed.")
            }
        }
    }

    fun updateSmartRules(
        vipOnly: Boolean,
        blockedCsv: String,
        otpShield: Boolean,
        batchDelay: Int,
        replyLength: ReplyLength,
        emojiLevel: EmojiLevel
    ) {
        settingsStore.updateSettings {
            it.copy(
                vipOnlyMode = vipOnly,
                blockedContactsCsv = blockedCsv,
                otpShieldEnabled = otpShield,
                batchDelaySeconds = batchDelay.coerceIn(0, 10),
                replyLength = replyLength,
                emojiLevel = emojiLevel
            )
        }
    }

    fun exportBackup() {
        viewModelScope.launch {
            try {
                val json = withContext(Dispatchers.IO) {
                    repository.exportBackupJson(settingsStore.currentSettings())
                }
                controlState.update {
                    it.copy(
                        backupJsonText = json,
                        snackbarMessage = "Backup JSON ready to copy."
                    )
                }
            } catch (e: Exception) {
                controlState.update {
                    it.copy(snackbarMessage = "Backup export failed: ${e.message ?: "error"}")
                }
            }
        }
    }

    fun dismissBackupDialog() {
        controlState.update { it.copy(backupJsonText = null) }
    }

    fun importBackup(jsonText: String) {
        val cleaned = jsonText.trim()
        if (cleaned.isEmpty()) {
            controlState.update { it.copy(snackbarMessage = "Paste backup JSON first.") }
            return
        }
        if (controlState.value.isBusy) return
        viewModelScope.launch {
            controlState.update { it.copy(isBusy = true) }
            try {
                val result = withContext(Dispatchers.IO) {
                    repository.importBackupJson(cleaned, settingsStore)
                }
                result.fold(
                    onSuccess = { count ->
                        controlState.update {
                            it.copy(snackbarMessage = "Imported $count items from backup!")
                        }
                    },
                    onFailure = { error ->
                        controlState.update {
                            it.copy(snackbarMessage = "Import failed: ${error.message ?: "invalid JSON"}")
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                controlState.update {
                    it.copy(snackbarMessage = "Import failed: ${e.message ?: "unexpected error"}")
                }
            } finally {
                controlState.update { it.copy(isBusy = false) }
            }
        }
    }

    private fun friendSessionKey(agentId: String): String =
        "friend_session_${agentId.ifBlank { "agent_buddy" }}"
}
