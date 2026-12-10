package com.friendpulse.ai.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.friendpulse.ai.MainActivity
import com.friendpulse.ai.ai.AgentRouter
import com.friendpulse.ai.ai.AiProviderClient
import com.friendpulse.ai.ai.DirectReplyParser
import com.friendpulse.ai.ai.FloatingCommandIntent
import com.friendpulse.ai.ai.FreeNewsFetcher
import com.friendpulse.ai.ai.ScreenActionParser
import com.friendpulse.ai.ai.ScreenCommand
import com.friendpulse.ai.ai.SpecialFeaturesAnalyzer
import com.friendpulse.ai.data.ConnectedAppsCatalog
import com.friendpulse.ai.data.ConversationRepository
import com.friendpulse.ai.data.DatabaseHelper
import com.friendpulse.ai.data.SettingsStore
import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.AiProviderType
import com.friendpulse.ai.model.AppSettings
import com.friendpulse.ai.model.ChatMessage
import com.friendpulse.ai.model.ContactReplyMode
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.FollowUpReminder
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.model.PendingDraft
import com.friendpulse.ai.model.QuickStatusMode
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.model.ReplySuggestions
import com.friendpulse.ai.model.VoiceMacro
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates incoming message persistence, agent/style routing, AI reply generation,
 * live RemoteInput auto-sending, pending draft approvals, friend-mode chats, news,
 * reply reports, and direct reply commands.
 */
class AutoReplyOrchestrator(
    val repository: ConversationRepository,
    val settingsStore: SettingsStore,
    val aiClient: AiProviderClient
) {

    private val _islandStatus = MutableStateFlow("Ready")
    val islandStatus: StateFlow<String> = _islandStatus.asStateFlow()

    private val _lastAutomationStatus = MutableStateFlow("Waiting for incoming messages")
    val lastAutomationStatus: StateFlow<String> = _lastAutomationStatus.asStateFlow()

    data class CallTaskStatus(
        val id: Long,
        val title: String,
        val status: String,
        val timestamp: Long = System.currentTimeMillis()
    )

    private val callTaskCounter = AtomicLong(0L)
    private val batchTokenCounter = AtomicLong(0L)
    private val latestThreadBatchTokens = ConcurrentHashMap<String, Long>()
    private val _callTasks = MutableStateFlow<List<CallTaskStatus>>(emptyList())
    val callTasks: StateFlow<List<CallTaskStatus>> = _callTasks.asStateFlow()

    private data class PreparedReply(
        val thread: ConversationThread,
        val agent: AiAgent,
        val style: ReplyStyle,
        val suggestions: ReplySuggestions
    )

    data class AutoReplyResult(
        val threadId: String,
        val storedMessage: ChatMessage,
        val actionTaken: String,
        val sentText: String? = null,
        val draftId: Long? = null,
        val note: String = ""
    )

    suspend fun handleIncomingNotificationMessage(
        context: Context,
        packageName: String,
        contactName: String,
        incomingText: String,
        isGroup: Boolean,
        hasReplyAction: Boolean,
        timestamp: Long = System.currentTimeMillis()
    ): AutoReplyResult {
        val cleanPackage = packageName.trim()
        val cleanContact = contactName.trim().ifEmpty { "Unknown Contact" }
        val cleanText = incomingText.trim()
        val threadId = ConnectedAppsCatalog.makeThreadId(cleanPackage, cleanContact)
        val appName = resolveAppName(cleanPackage)

        val storedMessage = storeIncomingMessage(
            threadId = threadId,
            packageName = cleanPackage,
            appName = appName,
            contactName = cleanContact,
            incomingText = cleanText,
            isGroup = isGroup,
            timestamp = timestamp
        )

        val isAppEnabled = repository.getConnectedApps()
            .any { it.packageName.equals(cleanPackage, ignoreCase = true) && it.enabled }
        if (!isAppEnabled) {
            _lastAutomationStatus.value = "⏸️ $appName is paused in Connected Apps"
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_APP_DISABLED,
                note = "Saved message; $appName is paused in Connected Apps."
            )
        }

        val settings = resolveActiveSettings(settingsStore.currentSettings())
        if (settings.otpShieldEnabled && SpecialFeaturesAnalyzer.isSensitiveOtpOrBankMessage(cleanText)) {
            _lastAutomationStatus.value = "🛡️ OTP/Bank Shield protected $cleanContact"
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SKIPPED_OTP_SHIELD,
                note = "Protected by OTP/Bank Shield (no auto-reply or draft created)."
            )
        }

        val followUpHint = SpecialFeaturesAnalyzer.extractFollowUpHint(cleanText)
        if (followUpHint != null) {
            repository.insertFollowUp(
                FollowUpReminder(
                    threadId = threadId,
                    contactName = cleanContact,
                    appName = appName,
                    summary = followUpHint,
                    sourceText = cleanText.take(240),
                    completed = false,
                    createdAt = timestamp
                )
            )
        }

        if (!settings.masterAutoReplyEnabled) {
            _lastAutomationStatus.value = "⏸️ Master Auto-Reply is OFF"
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SAVED_MASTER_OFF,
                note = "Saved to past conversations (Auto-Reply master switch is OFF)."
            )
        }

        val existingThread = repository.getThread(threadId)
        val contactReplyMode = existingThread?.replyMode ?: ContactReplyMode.DEFAULT
        if (contactReplyMode == ContactReplyMode.SILENT) {
            _lastAutomationStatus.value = "🤫 Silent Mode: did not reply to $cleanContact"
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SKIPPED_SILENT,
                note = "Silent Mode: $cleanContact is set to Off."
            )
        }

        if (existingThread?.isBlocked == true || isContactBlocked(cleanContact, settings.blockedContactsCsv)) {
            _lastAutomationStatus.value = "🚫 Blocked contact: did not reply to $cleanContact"
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SKIPPED_BLOCKED,
                note = "Skipped auto-reply ($cleanContact is blocked)."
            )
        }

        if (settings.vipOnlyMode && existingThread?.isVip != true) {
            _lastAutomationStatus.value = "⭐ VIP-Only Mode: skipped $cleanContact"
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SKIPPED_NOT_VIP,
                note = "Saved to history (VIP-Only Mode is active)."
            )
        }

        if (isGroup && settings.ignoreGroupChats) {
            _lastAutomationStatus.value = "👥 Group chat ignored ($cleanContact)"
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SKIPPED_GROUP,
                note = "Saved to history (group chats are ignored)."
            )
        }

        val hour24 = Calendar.getInstance().apply { timeInMillis = timestamp }.get(Calendar.HOUR_OF_DAY)
        if (AgentRouter.isWithinQuietHours(settings, hour24)) {
            _lastAutomationStatus.value = "🌙 Quiet Hours active: skipped $cleanContact"
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SKIPPED_QUIET_HOURS,
                note = "Saved to history (Quiet Hours active)."
            )
        }

        val lastAutoReplyMs = settingsStore.getLastReplyTimestamp(threadId)
        val isStalePreReply = lastAutoReplyMs > 0L && timestamp > 0L && timestamp <= (lastAutoReplyMs - 5_000L)
        if (isStalePreReply) {
            _lastAutomationStatus.value = "⏱️ Skipped older notification from $cleanContact"
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SKIPPED_COOLDOWN,
                note = "Skipped stale notification predating last auto-reply."
            )
        }

        val myToken = if (settings.batchDelaySeconds > 0) {
            batchTokenCounter.incrementAndGet().also { token ->
                latestThreadBatchTokens[threadId] = token
            }
        } else {
            null
        }

        val prepared = try {
            if (myToken != null) {
                delay(settings.batchDelaySeconds * 1000L)
                if (latestThreadBatchTokens[threadId] != myToken) {
                    _lastAutomationStatus.value = "🔄 Batched message from $cleanContact"
                    return AutoReplyResult(
                        threadId = threadId,
                        storedMessage = storedMessage,
                        actionTaken = ACTION_BATCHED_MERGED,
                        note = "Merged into newer incoming message from $cleanContact."
                    )
                }
            }

            val result = prepareReplySuggestions(
                settings = settings,
                threadId = threadId,
                packageName = cleanPackage,
                appName = appName,
                contactName = cleanContact,
                incomingText = cleanText,
                isGroup = isGroup,
                timestamp = timestamp,
                excludeMessageId = storedMessage.id
            )

            if (myToken != null && latestThreadBatchTokens[threadId] != myToken) {
                _lastAutomationStatus.value = "🔄 Batched message from $cleanContact"
                return AutoReplyResult(
                    threadId = threadId,
                    storedMessage = storedMessage,
                    actionTaken = ACTION_BATCHED_MERGED,
                    note = "Merged into newer incoming message from $cleanContact."
                )
            }
            result
        } finally {
            if (myToken != null) {
                latestThreadBatchTokens.remove(threadId, myToken)
            }
        }
        val thread = prepared.thread
        val agent = prepared.agent
        val style = prepared.style
        val suggestions = prepared.suggestions

        val remainingCooldown = settingsStore.remainingCooldownSeconds(
            threadId = threadId,
            cooldownSeconds = settings.cooldownSeconds,
            nowMs = System.currentTimeMillis()
        )
        val canLiveReply = hasReplyAction && RemoteInputCache.hasLiveReplyAction(threadId)
        val wantsAutoSend = when (thread.replyMode) {
            ContactReplyMode.AUTO -> true
            ContactReplyMode.MANUAL -> false
            ContactReplyMode.SILENT -> false
            ContactReplyMode.DEFAULT -> settings.autoSendGlobal && agent.autoSend
        }
        val shouldAutoSend = wantsAutoSend &&
            canLiveReply &&
            remainingCooldown <= 0L

        var liveReplyExpired = false
        if (shouldAutoSend) {
            val sentOk = RemoteInputCache.sendReply(context, threadId, suggestions.primaryReply)
            if (sentOk) {
                val replyTimestamp = System.currentTimeMillis()
                RemoteInputCache.recordSentReply(thread.packageName, suggestions.primaryReply)
                settingsStore.recordReplyTimestamp(threadId, replyTimestamp)
                logOutgoingAiReply(
                    thread = thread,
                    agent = agent,
                    replyText = suggestions.primaryReply,
                    deliveryStatus = STATUS_AUTO_SENT,
                    timestamp = replyTimestamp
                )
                _islandStatus.value = "Replied to $cleanContact"
                _lastAutomationStatus.value = "✓ Auto-replied to $cleanContact ($appName)"
                return AutoReplyResult(
                    threadId = threadId,
                    storedMessage = storedMessage,
                    actionTaken = ACTION_AUTO_SENT,
                    sentText = suggestions.primaryReply,
                    note = "${agent.emoji} ${agent.name} auto-replied (${style.label}, ${suggestions.providerUsed})."
                )
            } else {
                liveReplyExpired = true
            }
        }

        val draftId = createAndStorePendingDraft(
            thread = thread,
            incomingText = cleanText,
            agent = agent,
            suggestions = suggestions
        )
        _islandStatus.value = "Draft for $cleanContact"
        _lastAutomationStatus.value = when {
            liveReplyExpired -> {
                val reason = RemoteInputCache.lastSendFailureReason ?: "expired"
                "⚠️ Live reply failed for $cleanContact ($reason); saved draft"
            }
            !wantsAutoSend -> "📝 Drafted for $cleanContact (Manual/Safe Draft Mode)"
            !canLiveReply -> "⚠️ $cleanContact: no inline reply button on notification"
            remainingCooldown > 0L -> "⏳ Cooldown (${remainingCooldown}s): drafted for $cleanContact"
            else -> "📝 Drafted for $cleanContact"
        }
        postDraftHelperNotification(
            context = context,
            threadId = threadId,
            contactName = cleanContact,
            appName = appName,
            agent = agent,
            primaryDraft = suggestions.primaryReply
        )
        val reasonSuffix = when {
            liveReplyExpired -> "live reply handle expired"
            thread.replyMode == ContactReplyMode.MANUAL -> "Manual approval mode for $cleanContact"
            !settings.autoSendGlobal -> "Safe Draft Mode"
            !agent.autoSend && thread.replyMode != ContactReplyMode.AUTO -> "${agent.name} requires approval"
            remainingCooldown > 0L -> "auto-send cooldown (${remainingCooldown}s)"
            !canLiveReply -> "no live notification reply handle"
            else -> "saved for approval"
        }
        return AutoReplyResult(
            threadId = threadId,
            storedMessage = storedMessage,
            actionTaken = ACTION_DRAFT_CREATED,
            draftId = draftId,
            note = "${agent.emoji} ${agent.name} (${style.label}) drafted 3 options ($reasonSuffix)."
        )
    }

    suspend fun simulateIncomingMessage(
        context: Context,
        packageName: String,
        contactName: String,
        incomingText: String,
        isGroup: Boolean = false
    ): AutoReplyResult {
        val cleanPackage = packageName.trim().ifEmpty { "com.whatsapp" }
        val cleanContact = contactName.trim().ifEmpty { "Maya Lin" }
        val cleanText = incomingText.trim()
        val now = System.currentTimeMillis()
        val threadId = ConnectedAppsCatalog.makeThreadId(cleanPackage, cleanContact)
        val appName = resolveAppName(cleanPackage)

        val storedMessage = storeIncomingMessage(
            threadId = threadId,
            packageName = cleanPackage,
            appName = appName,
            contactName = cleanContact,
            incomingText = cleanText,
            isGroup = isGroup,
            timestamp = now
        )

        val settings = resolveActiveSettings(settingsStore.currentSettings())
        val prepared = prepareReplySuggestions(
            settings = settings,
            threadId = threadId,
            packageName = cleanPackage,
            appName = appName,
            contactName = cleanContact,
            incomingText = cleanText,
            isGroup = isGroup,
            timestamp = now,
            excludeMessageId = storedMessage.id
        )
        val thread = prepared.thread
        val agent = prepared.agent
        val style = prepared.style
        val suggestions = prepared.suggestions

        val shouldAutoSend = settings.autoSendGlobal && agent.autoSend
        if (shouldAutoSend) {
            val replyTime = System.currentTimeMillis()
            logOutgoingAiReply(
                thread = thread,
                agent = agent,
                replyText = suggestions.primaryReply,
                deliveryStatus = STATUS_AUTO_SENT,
                timestamp = replyTime
            )
            _islandStatus.value = "Replied to $cleanContact"
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SIMULATED_AUTO_SENT,
                sentText = suggestions.primaryReply,
                note = "Simulated auto-reply by ${agent.emoji} ${agent.name} (${style.label}, ${suggestions.providerUsed})."
            )
        }

        val draftId = createAndStorePendingDraft(
            thread = thread,
            incomingText = cleanText,
            agent = agent,
            suggestions = suggestions
        )
        _islandStatus.value = "Draft for $cleanContact"
        return AutoReplyResult(
            threadId = threadId,
            storedMessage = storedMessage,
            actionTaken = ACTION_DRAFT_CREATED,
            draftId = draftId,
            note = "${agent.emoji} ${agent.name} (${style.label}, ${suggestions.providerUsed}) prepared 3 reply options."
        )
    }

    suspend fun sendPendingDraft(
        context: Context,
        draft: PendingDraft,
        chosenText: String
    ): Boolean {
        val text = chosenText.trim()
        if (text.isEmpty()) return false

        val sentLive = RemoteInputCache.sendReply(context, draft.threadId, text)
        val now = System.currentTimeMillis()
        val deliveryStatus = if (sentLive) STATUS_SENT else STATUS_LOGGED_LOCAL

        repository.updateDraftStatus(draft.id, deliveryStatus)
        val otherPendingForThread = repository.getPendingDrafts()
            .filter { it.threadId == draft.threadId && it.id != draft.id }
        for (olderDraft in otherPendingForThread) {
            repository.updateDraftStatus(olderDraft.id, STATUS_DISMISSED)
        }

        val existingThread = repository.getThread(draft.threadId)
        val thread = existingThread ?: ConversationThread(
            id = draft.threadId,
            packageName = draft.packageName,
            appName = draft.appName,
            contactName = draft.contactName,
            lastMessagePreview = text.take(160),
            lastTimestamp = now,
            unreadCount = 0,
            assignedAgentId = draft.agentId
        )

        val outgoingMsg = ChatMessage(
            threadId = draft.threadId,
            senderName = draft.agentName.ifBlank { "FriendPulse AI" },
            isIncoming = false,
            isAiGenerated = true,
            agentId = draft.agentId,
            agentName = draft.agentName,
            text = text,
            timestamp = now,
            deliveryStatus = deliveryStatus
        )
        repository.insertMessageAndUpdateThread(
            thread = thread.copy(
                lastMessagePreview = text.take(160),
                lastTimestamp = now,
                unreadCount = 0
            ),
            message = outgoingMsg
        )

        if (sentLive) {
            RemoteInputCache.recordSentReply(thread.packageName, text)
        }
        _islandStatus.value = "Replied to ${draft.contactName}"
        // Manual approval must never freeze the thread behind an auto-send cooldown.
        settingsStore.clearCooldown(draft.threadId)
        cancelDraftHelperNotification(context, draft.threadId)
        return sentLive
    }

    fun dismissPendingDraft(draftId: Long) {
        repository.updateDraftStatus(draftId, STATUS_DISMISSED)
    }

    suspend fun buildReplyReportSummary(hoursBack: Int = 24): String {
        val safeHours = hoursBack.coerceAtLeast(1)
        val sinceMs = System.currentTimeMillis() - safeHours * 3_600_000L
        val items = repository.getRecentReplyReportItems(sinceMs, limit = 20)
        val pendingCount = repository.getPendingDrafts().size

        if (items.isEmpty()) {
            return "Reply Report (last ${safeHours}h): No replies sent yet. " +
                "$pendingCount draft(s) currently waiting for your approval."
        }

        val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
        val lines = items.take(12).map { item ->
            val modeLabel = when (item.deliveryStatus) {
                STATUS_AUTO_SENT -> "Auto-sent"
                STATUS_SENT -> "Sent"
                else -> "Saved locally"
            }
            val timeStr = timeFormat.format(Date(item.timestamp))
            val who = item.agentName.trim().ifEmpty { "You" }
            val snippet = item.replyText.trim().replace('\n', ' ').take(100)
            "- ${item.contactName} (${item.appName}) [$modeLabel by $who at $timeStr]: \"$snippet\""
        }

        return buildString {
            appendLine("Reply Report (last ${safeHours}h): ${items.size} reply(ies), $pendingCount pending draft(s)")
            append(lines.joinToString("\n"))
            if (items.size > 12) {
                appendLine()
                append("...and ${items.size - 12} more in Chats.")
            }
        }.trim()
    }

    suspend fun fetchNewsFriendSummary(topic: String? = null): String {
        val cleanTopic = topic?.trim()?.takeIf { it.isNotEmpty() }
        val result = FreeNewsFetcher.fetchTopHeadlines(topic = cleanTopic, maxItems = 5)

        return result.fold(
            onSuccess = { headlines ->
                if (headlines.isEmpty()) {
                    return@fold "I checked the live news feed${cleanTopic?.let { " for \"$it\"" }.orEmpty()}, " +
                        "but no headlines came back right now. Try again in a moment!"
                }
                val heading = if (cleanTopic != null) {
                    "Top $cleanTopic headlines:"
                } else {
                    "Top headlines right now:"
                }
                val formattedList = headlines.mapIndexed { index, headline ->
                    val sourceTag = headline.source.trim().takeIf { it.isNotEmpty() }
                        ?.let { " ($it)" }
                        .orEmpty()
                    "${index + 1}. ${headline.title.trim()}$sourceTag"
                }.joinToString("\n")

                val settings = resolveActiveSettings(settingsStore.currentSettings())
                val hasCloudProvider = settings.providerType != AiProviderType.OFFLINE_FRIEND &&
                    (!settings.providerType.requiresKey || settings.apiKey.isNotBlank())

                if (hasCloudProvider) {
                    val agent = repository.getAllAgents().firstOrNull { it.id == settings.defaultAgentId }
                        ?: DatabaseHelper.builtInAgents().first()
                    val (commentary, providerBadge) = aiClient.generateFriendChatReply(
                        settings = settings,
                        agent = agent,
                        userMessage = "Give a short, warm 2-sentence friend takeaway on these headlines (do not repeat the full list):\n$formattedList",
                        friendHistory = emptyList(),
                        referencedThread = null,
                        referencedHistory = emptyList()
                    )
                    if (!providerBadge.startsWith("Offline Fallback") && commentary.isNotBlank()) {
                        return@fold "$commentary\n\n$heading\n$formattedList"
                    }
                }
                "$heading\n$formattedList"
            },
            onFailure = { err ->
                "I couldn't fetch live headlines right now (${err.message ?: "network issue"}). " +
                    "Make sure internet is connected and try again!"
            }
        )
    }

    suspend fun sendFriendChatMessage(
        sessionKey: String,
        agentId: String,
        userText: String,
        referencedThreadId: String?,
        context: Context? = null,
        spokenCallMode: Boolean = false
    ): FriendChatEntry {
        val cleanText = userText.trim()
        val settings = resolveActiveSettings(settingsStore.currentSettings())
        val agents = repository.getAllAgents()
        val agent = agents.firstOrNull { it.id == agentId }
            ?: agents.firstOrNull { it.id == settings.defaultAgentId }
            ?: agents.firstOrNull()
            ?: DatabaseHelper.builtInAgents().first()

        val cleanRefId = referencedThreadId?.takeIf { it.isNotBlank() }
        val priorFriendHistory = repository.getFriendChatEntries(sessionKey, limit = 40)

        repository.insertFriendChatEntry(
            FriendChatEntry(
                sessionKey = sessionKey,
                agentId = agent.id,
                agentName = agent.name,
                isUser = true,
                text = cleanText,
                referencedThreadId = cleanRefId,
                timestamp = System.currentTimeMillis()
            )
        )

        val matchedMacro = findMatchingVoiceMacro(cleanText)
        val replyText = if (matchedMacro != null) {
            val taskId = recordCallTask("Macro: ${matchedMacro.title}", "RUNNING")
            val macroResult = executeVoiceMacro(matchedMacro)
            updateCallTaskStatus(taskId, "DONE")
            _islandStatus.value = "Ran ${matchedMacro.title}"
            macroResult
        } else if (isDailyCatchUpQuery(cleanText)) {
            val taskId = recordCallTask("Daily Catch-Up", "RUNNING")
            val catchUp = buildDailyCatchUpDigest()
            updateCallTaskStatus(taskId, "DONE")
            _islandStatus.value = "Built daily catch-up"
            catchUp
        } else {
            when (DirectReplyParser.detectIntent(cleanText)) {
                FloatingCommandIntent.DIRECT_REPLY -> {
                    val parsed = DirectReplyParser.parseDirectReply(cleanText)
                    if (parsed != null) {
                        val taskId = recordCallTask("Reply to ${parsed.contactQuery}", "RUNNING")
                        val resultMsg = executeDirectReplyCommand(
                            context = context,
                            settings = settings,
                            contactQuery = parsed.contactQuery,
                            appHint = parsed.appHint,
                            messageText = parsed.messageText
                        )
                        val finalStatus = when {
                            resultMsg.startsWith("Sent live") -> "DONE"
                            resultMsg.startsWith("Saved reply") -> "SAVED"
                            else -> "INFO"
                        }
                        updateCallTaskStatus(taskId, finalStatus)
                        resultMsg
                    } else {
                        generateNormalFriendReply(
                            settings = settings,
                            agent = agent,
                            userText = cleanText,
                            priorHistory = priorFriendHistory,
                            referencedThreadId = cleanRefId,
                            spokenCallMode = spokenCallMode
                        )
                    }
                }

                FloatingCommandIntent.NEWS_REQUEST -> {
                    val topic = DirectReplyParser.extractNewsTopic(cleanText)
                    val taskTitle = if (topic != null) "News: $topic" else "Fetch Latest News"
                    val taskId = recordCallTask(taskTitle, "RUNNING")
                    _islandStatus.value = "Checked news"
                    val summary = fetchNewsFriendSummary(topic)
                    updateCallTaskStatus(taskId, "DONE")
                    summary
                }

                FloatingCommandIntent.REPORT_REQUEST -> {
                    val taskId = recordCallTask("AI Reply Report", "RUNNING")
                    _islandStatus.value = "Built reply report"
                    val report = buildReplyReportSummary()
                    updateCallTaskStatus(taskId, "DONE")
                    report
                }

                FloatingCommandIntent.NORMAL_CHAT -> {
                    val screenCmd = ScreenActionParser.parse(cleanText)
                    if (screenCmd != null) {
                        executeScreenCommand(context, screenCmd)
                    } else {
                        generateNormalFriendReply(
                            settings = settings,
                            agent = agent,
                            userText = cleanText,
                            priorHistory = priorFriendHistory,
                            referencedThreadId = cleanRefId,
                            spokenCallMode = spokenCallMode
                        )
                    }
                }
            }
        }

        val aiEntry = FriendChatEntry(
            sessionKey = sessionKey,
            agentId = agent.id,
            agentName = agent.name,
            isUser = false,
            text = replyText,
            referencedThreadId = cleanRefId,
            timestamp = System.currentTimeMillis()
        )
        val insertedId = repository.insertFriendChatEntry(aiEntry)
        return aiEntry.copy(id = insertedId)
    }

    suspend fun generateQuickSuggestionsForThread(threadId: String): ReplySuggestions? {
        val thread = repository.getThread(threadId) ?: return null
        val history = repository.getMessagesForThread(threadId, limit = 20)
        val latestMsg = history.lastOrNull { it.isIncoming } ?: history.lastOrNull()
        val incomingText = latestMsg?.text?.trim()?.ifEmpty { "Hey!" } ?: "Hey!"
        val prepared = prepareReplySuggestions(
            settings = settingsStore.currentSettings(),
            threadId = threadId,
            packageName = thread.packageName,
            appName = thread.appName,
            contactName = thread.contactName,
            incomingText = incomingText,
            isGroup = thread.isGroup,
            timestamp = thread.lastTimestamp,
            excludeMessageId = latestMsg?.id ?: -1L
        )
        return prepared.suggestions
    }

    suspend fun sendManualReplyToThread(
        context: Context,
        threadId: String,
        replyText: String
    ): Boolean {
        val cleanText = replyText.trim()
        if (cleanText.isEmpty()) return false
        val thread = repository.getThread(threadId) ?: return false

        val sentLive = RemoteInputCache.sendReply(context, threadId, cleanText)
        val now = System.currentTimeMillis()
        val settings = resolveActiveSettings(settingsStore.currentSettings())
        val deliveryStatus = if (sentLive) STATUS_SENT else STATUS_LOGGED_LOCAL

        val message = ChatMessage(
            threadId = threadId,
            senderName = settings.userDisplayName.trim().ifEmpty { "You" },
            isIncoming = false,
            isAiGenerated = false,
            text = cleanText,
            timestamp = now,
            deliveryStatus = deliveryStatus
        )
        repository.insertMessageAndUpdateThread(
            thread = thread.copy(
                lastMessagePreview = cleanText.take(160),
                lastTimestamp = now,
                unreadCount = 0
            ),
            message = message
        )
        if (sentLive) {
            RemoteInputCache.recordSentReply(thread.packageName, cleanText)
        }
        _islandStatus.value = "Replied to ${thread.contactName}"
        // Manual reply must never trigger an auto-reply cooldown against the friend's next message.
        settingsStore.clearCooldown(threadId)
        return sentLive
    }

    private fun recordCallTask(title: String, status: String): Long {
        val id = callTaskCounter.incrementAndGet()
        val task = CallTaskStatus(
            id = id,
            title = title,
            status = status,
            timestamp = System.currentTimeMillis()
        )
        _callTasks.update { current ->
            (listOf(task) + current).take(6)
        }
        return id
    }

    private fun updateCallTaskStatus(taskId: Long, status: String) {
        _callTasks.update { current ->
            current.map { item ->
                if (item.id == taskId) item.copy(status = status) else item
            }
        }
    }

    private suspend fun generateNormalFriendReply(
        settings: AppSettings,
        agent: AiAgent,
        userText: String,
        priorHistory: List<FriendChatEntry>,
        referencedThreadId: String?,
        spokenCallMode: Boolean = false
    ): String {
        val referencedThread = referencedThreadId?.let { repository.getThread(it) }
        val referencedHistory = referencedThread
            ?.let { repository.getMessagesForThread(it.id, limit = 30) }
            .orEmpty()
        val digest = buildRecentAutomationDigest(maxThreads = 8)

        val (replyText, _) = aiClient.generateFriendChatReply(
            settings = settings,
            agent = agent,
            userMessage = userText,
            friendHistory = priorHistory,
            referencedThread = referencedThread,
            referencedHistory = referencedHistory,
            spokenCallMode = spokenCallMode,
            recentAutomationDigest = digest
        )
        return replyText
    }

    private fun buildRecentAutomationDigest(maxThreads: Int = 8): String {
        val threads = repository.getAllThreads().take(maxThreads)
        if (threads.isEmpty()) return ""
        val draftsByThread = repository.getPendingDrafts().groupBy { it.threadId }

        return buildString {
            for (thread in threads) {
                val recentMessages = repository.getMessagesForThread(thread.id, limit = 3)
                val latestIncoming = recentMessages.lastOrNull { it.isIncoming }
                val latestOutgoing = recentMessages.lastOrNull { !it.isIncoming }
                val pendingDraft = draftsByThread[thread.id]?.firstOrNull()

                val parts = mutableListOf<String>()
                if (latestIncoming != null) {
                    parts.add("Incoming: \"${latestIncoming.text.trim().replace('\n', ' ').take(90)}\"")
                }
                if (latestOutgoing != null) {
                    val label = if (latestOutgoing.isAiGenerated) {
                        "AI Replied (${latestOutgoing.agentName ?: latestOutgoing.senderName})"
                    } else {
                        "You Replied"
                    }
                    parts.add("$label: \"${latestOutgoing.text.trim().replace('\n', ' ').take(90)}\"")
                }
                if (pendingDraft != null) {
                    parts.add("Pending Draft: \"${pendingDraft.primaryDraft.trim().replace('\n', ' ').take(80)}\"")
                }
                if (parts.isNotEmpty()) {
                    appendLine("- [${thread.appName}] ${thread.contactName}: ${parts.joinToString(" | ")}")
                }
            }
        }.trim()
    }

    private suspend fun executeScreenCommand(
        context: Context?,
        command: ScreenCommand
    ): String {
        val taskTitle = when (command) {
            is ScreenCommand.OpenApp -> "Open ${command.appQuery}"
            is ScreenCommand.SearchInApp -> if (command.appQuery != null) {
                "Search ${command.appQuery}: ${command.searchQuery}"
            } else {
                "Search: ${command.searchQuery}"
            }
            is ScreenCommand.TypeText -> "Type text"
            is ScreenCommand.TapTarget -> "Tap ${command.targetText}"
            is ScreenCommand.Scroll -> "Scroll ${command.direction}"
            is ScreenCommand.GlobalNav -> "Go ${command.action}"
            ScreenCommand.ReadScreen -> "Read screen"
        }
        val taskId = recordCallTask(taskTitle, "RUNNING")

        if (command is ScreenCommand.OpenApp) {
            val service = FriendPulseAccessibilityService.instance
            val launched = when {
                service != null -> service.openApp(command.appQuery)
                context != null -> FriendPulseAccessibilityService.openAppWithContext(context, command.appQuery)
                else -> false
            }
            updateCallTaskStatus(taskId, if (launched) "DONE" else "FAILED")
            return if (launched) {
                _islandStatus.value = "Opened ${command.appQuery}"
                "Opened ${command.appQuery} for you!"
            } else {
                "I couldn't find an installed app matching \"${command.appQuery}\"."
            }
        }

        val service = FriendPulseAccessibilityService.instance
        if (service == null) {
            updateCallTaskStatus(taskId, "BLOCKED")
            return "Please enable FriendPulse Screen Control in Home -> Screen Access so I can control your screen."
        }

        return when (command) {
            is ScreenCommand.SearchInApp -> {
                if (!command.appQuery.isNullOrBlank()) {
                    val opened = service.openApp(command.appQuery)
                    if (!opened) {
                        updateCallTaskStatus(taskId, "FAILED")
                        return "I couldn't find \"${command.appQuery}\" on your device."
                    }
                    delay(1_300L)
                }
                var typed = service.typeText(command.searchQuery, submitSearch = true)
                if (!typed) {
                    service.clickByText("Search")
                    delay(450L)
                    typed = service.typeText(command.searchQuery, submitSearch = true)
                }
                updateCallTaskStatus(taskId, if (typed) "DONE" else "INFO")
                if (typed) {
                    _islandStatus.value = "Searched ${command.searchQuery}"
                    val targetLabel = command.appQuery?.let { " in $it" }.orEmpty()
                    "Searched \"${command.searchQuery}\"$targetLabel!"
                } else {
                    "Opened${command.appQuery?.let { " $it" }.orEmpty()}, but couldn't find an active search box."
                }
            }

            is ScreenCommand.TypeText -> {
                val ok = service.typeText(command.text, submitSearch = command.submit)
                updateCallTaskStatus(taskId, if (ok) "DONE" else "INFO")
                if (ok) "Typed \"${command.text}\"." else "I couldn't find an active text input box on screen."
            }

            is ScreenCommand.TapTarget -> {
                val ok = service.clickByText(command.targetText)
                updateCallTaskStatus(taskId, if (ok) "DONE" else "INFO")
                if (ok) "Tapped \"${command.targetText}\"." else "I couldn't find \"${command.targetText}\" on screen."
            }

            is ScreenCommand.Scroll -> {
                val ok = service.scroll(command.direction)
                updateCallTaskStatus(taskId, if (ok) "DONE" else "INFO")
                if (ok) "Scrolled ${command.direction}." else "Couldn't scroll ${command.direction} on this screen."
            }

            is ScreenCommand.GlobalNav -> {
                val ok = service.performNav(command.action)
                updateCallTaskStatus(taskId, if (ok) "DONE" else "INFO")
                if (ok) "Performed ${command.action}." else "Couldn't perform ${command.action}."
            }

            ScreenCommand.ReadScreen -> {
                val summary = service.readScreenSummary(maxItems = 20)
                updateCallTaskStatus(taskId, "DONE")
                if (summary.isBlank()) {
                    "I don't see readable text on the current screen."
                } else {
                    "On your screen right now:\n$summary"
                }
            }

            is ScreenCommand.OpenApp -> ""
        }
    }

    private fun executeDirectReplyCommand(
        context: Context?,
        settings: AppSettings,
        contactQuery: String,
        appHint: String?,
        messageText: String
    ): String {
        val cleanMsg = messageText.trim()
        if (cleanMsg.isEmpty()) {
            return "Tell me what message you want me to send, e.g. \"Reply to ${contactQuery.trim()}: on my way\"."
        }
        val threads = repository.getAllThreads()
        val thread = findBestMatchingThread(
            threads = threads,
            contactQuery = contactQuery,
            appHint = appHint
        ) ?: return "I couldn't find an existing chat matching \"$contactQuery\"" +
            "${appHint?.takeIf { it.isNotBlank() }?.let { " on $it" }.orEmpty()}. " +
            "Once they message you (or appear in Chats), I can reply directly!"

        val sentLive = context != null && RemoteInputCache.sendReply(context, thread.id, cleanMsg)
        val now = System.currentTimeMillis()
        val deliveryStatus = if (sentLive) STATUS_SENT else STATUS_LOGGED_LOCAL

        val outgoingMsg = ChatMessage(
            threadId = thread.id,
            senderName = settings.userDisplayName.trim().ifEmpty { "You" },
            isIncoming = false,
            isAiGenerated = false,
            text = cleanMsg,
            timestamp = now,
            deliveryStatus = deliveryStatus
        )
        repository.insertMessageAndUpdateThread(
            thread = thread.copy(
                lastMessagePreview = cleanMsg.take(160),
                lastTimestamp = now,
                unreadCount = 0
            ),
            message = outgoingMsg
        )

        if (sentLive) {
            RemoteInputCache.recordSentReply(thread.packageName, cleanMsg)
            settingsStore.clearCooldown(thread.id)
            _islandStatus.value = "Replied to ${thread.contactName}"
            return "Sent live to ${thread.contactName} on ${thread.appName}: \"$cleanMsg\""
        }

        _islandStatus.value = "Saved reply for ${thread.contactName}"
        return "Saved reply to ${thread.contactName} on ${thread.appName} locally: \"$cleanMsg\" " +
            "(no live notification reply handle was active right now)."
    }

    private fun findBestMatchingThread(
        threads: List<ConversationThread>,
        contactQuery: String,
        appHint: String?
    ): ConversationThread? {
        val query = contactQuery.trim().lowercase(Locale.ROOT)
        if (query.isEmpty()) return null
        val normalizedHint = expandAppHint(appHint)

        val candidates = threads.mapNotNull { thread ->
            val contactLower = thread.contactName.trim().lowercase(Locale.ROOT)
            val contactScore = when {
                contactLower == query -> 100
                contactLower.startsWith(query) -> 70
                contactLower.contains(query) -> 45
                query.contains(contactLower) && contactLower.length >= 2 -> 25
                else -> return@mapNotNull null
            }

            if (normalizedHint != null) {
                val appLower = thread.appName.trim().lowercase(Locale.ROOT)
                val pkgLower = thread.packageName.trim().lowercase(Locale.ROOT)
                val appMatches = appLower.contains(normalizedHint) || pkgLower.contains(normalizedHint)
                if (!appMatches) return@mapNotNull null
            }

            val liveBonus = if (RemoteInputCache.hasLiveReplyAction(thread.id)) 20 else 0
            Triple(thread, contactScore + liveBonus, thread.lastTimestamp)
        }

        return candidates.maxWithOrNull(
            compareBy<Triple<ConversationThread, Int, Long>> { it.second }
                .thenBy { it.third }
        )?.first
    }

    private fun expandAppHint(appHint: String?): String? {
        val cleaned = appHint?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return when (cleaned) {
            "wa", "wapp" -> "whatsapp"
            "ig", "insta" -> "instagram"
            "tg" -> "telegram"
            "fb", "fbm" -> "messenger"
            "sms" -> "messages"
            else -> cleaned
        }
    }

    private suspend fun prepareReplySuggestions(
        settings: AppSettings,
        threadId: String,
        packageName: String,
        appName: String,
        contactName: String,
        incomingText: String,
        isGroup: Boolean,
        timestamp: Long,
        excludeMessageId: Long
    ): PreparedReply {
        val thread = repository.getThread(threadId) ?: ConversationThread(
            id = threadId,
            packageName = packageName,
            appName = appName,
            contactName = contactName,
            isGroup = isGroup,
            lastMessagePreview = incomingText.take(160),
            lastTimestamp = timestamp,
            unreadCount = 1
        )
        val agents = repository.getAllAgents()
        val agent = AgentRouter.selectAgent(
            agents = agents,
            thread = thread,
            packageName = packageName,
            contactName = contactName,
            incomingText = incomingText,
            defaultAgentId = settings.defaultAgentId
        )
        val style = AgentRouter.resolveReplyStyle(agent, thread, settings)
        val priorHistory = repository.getMessagesForThread(threadId, limit = 20)
            .filter { it.id != excludeMessageId }

        val suggestions = aiClient.generateAutoReplySuggestions(
            settings = settings,
            agent = agent,
            style = style,
            thread = thread,
            history = priorHistory,
            incomingText = incomingText
        )
        return PreparedReply(
            thread = thread,
            agent = agent,
            style = style,
            suggestions = suggestions
        )
    }

    private fun storeIncomingMessage(
        threadId: String,
        packageName: String,
        appName: String,
        contactName: String,
        incomingText: String,
        isGroup: Boolean,
        timestamp: Long
    ): ChatMessage {
        val existingThread = repository.getThread(threadId)
        val message = ChatMessage(
            threadId = threadId,
            senderName = contactName,
            isIncoming = true,
            isAiGenerated = false,
            text = incomingText,
            timestamp = timestamp,
            deliveryStatus = STATUS_RECEIVED
        )
        val threadToSave = ConversationThread(
            id = threadId,
            packageName = packageName,
            appName = appName,
            contactName = contactName,
            isGroup = isGroup,
            lastMessagePreview = incomingText.take(160),
            lastTimestamp = timestamp,
            unreadCount = (existingThread?.unreadCount ?: 0) + 1,
            preferredStyle = existingThread?.preferredStyle,
            assignedAgentId = existingThread?.assignedAgentId,
            contactNotes = existingThread?.contactNotes.orEmpty(),
            isVip = existingThread?.isVip == true,
            isBlocked = existingThread?.isBlocked == true,
            replyMode = existingThread?.replyMode ?: ContactReplyMode.DEFAULT
        )
        val rowId = repository.insertMessageAndUpdateThread(threadToSave, message)
        return message.copy(id = rowId)
    }

    private fun logOutgoingAiReply(
        thread: ConversationThread,
        agent: AiAgent,
        replyText: String,
        deliveryStatus: String,
        timestamp: Long
    ) {
        val msg = ChatMessage(
            threadId = thread.id,
            senderName = agent.name,
            isIncoming = false,
            isAiGenerated = true,
            agentId = agent.id,
            agentName = agent.name,
            text = replyText,
            timestamp = timestamp,
            deliveryStatus = deliveryStatus
        )
        repository.insertMessageAndUpdateThread(
            thread = thread.copy(
                lastMessagePreview = replyText.take(160),
                lastTimestamp = timestamp,
                unreadCount = 0
            ),
            message = msg
        )
    }

    private fun createAndStorePendingDraft(
        thread: ConversationThread,
        incomingText: String,
        agent: AiAgent,
        suggestions: ReplySuggestions
    ): Long {
        val draft = PendingDraft(
            threadId = thread.id,
            packageName = thread.packageName,
            appName = thread.appName,
            contactName = thread.contactName,
            incomingMessage = incomingText,
            agentId = agent.id,
            agentName = agent.name,
            primaryDraft = suggestions.primaryReply,
            altFriendDraft = suggestions.friendOption,
            altChillDraft = suggestions.chillOption,
            altPoliteDraft = suggestions.politeOption,
            createdAt = System.currentTimeMillis(),
            status = STATUS_PENDING
        )
        return repository.insertPendingDraft(draft)
    }

    private fun resolveAppName(packageName: String): String {
        val matched = repository.getConnectedApps()
            .firstOrNull { it.packageName.equals(packageName, ignoreCase = true) }
        return matched?.displayName ?: ConnectedAppsCatalog.displayNameForPackage(packageName)
    }

    @SuppressLint("MissingPermission")
    private fun postDraftHelperNotification(
        context: Context,
        threadId: String,
        contactName: String,
        appName: String,
        agent: AiAgent,
        primaryDraft: String
    ) {
        val appContext = context.applicationContext ?: context
        if (!canPostNotifications(appContext)) return

        try {
            ensureDraftNotificationChannel(appContext)
            val notifId = draftNotificationId(threadId)
            val launchIntent = Intent(appContext, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            val pendingIntent = PendingIntent.getActivity(
                appContext,
                notifId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(appContext, CHANNEL_DRAFTS)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle("Draft for $contactName ($appName)")
                .setContentText(primaryDraft)
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText("${agent.emoji} ${agent.name} drafted:\n\"$primaryDraft\"\nTap to send or switch tone.")
                )
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()

            NotificationManagerCompat.from(appContext).notify(notifId, notification)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to post helper draft notification", t)
        }
    }

    private fun cancelDraftHelperNotification(context: Context, threadId: String) {
        val appContext = context.applicationContext ?: context
        try {
            NotificationManagerCompat.from(appContext).cancel(draftNotificationId(threadId))
        } catch (_: Throwable) {
            // Safe no-op if notifications are disabled
        }
    }

    private fun ensureDraftNotificationChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (manager != null && manager.getNotificationChannel(CHANNEL_DRAFTS) == null) {
            val channel = NotificationChannel(
                CHANNEL_DRAFTS,
                "AI Reply Drafts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifies you when FriendPulse AI prepares reply drafts for review"
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    suspend fun buildDailyCatchUpDigest(): String {
        val settings = resolveActiveSettings(settingsStore.currentSettings())
        val startOfDayMs = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val todayThreads = repository.getAllThreads()
            .filter { it.lastTimestamp >= startOfDayMs || it.unreadCount > 0 }
            .take(12)
        val openFollowUps = repository.getFollowUps(includeCompleted = false).take(10)

        if (todayThreads.isEmpty() && openFollowUps.isEmpty()) {
            return "All caught up! No new messages or open follow-ups today."
        }

        val rawDigest = buildString {
            if (todayThreads.isNotEmpty()) {
                appendLine("Today's Active Chats:")
                for (thread in todayThreads) {
                    val vipTag = if (thread.isVip) " [VIP]" else ""
                    val unreadTag = if (thread.unreadCount > 0) " (${thread.unreadCount} unread)" else ""
                    val preview = thread.lastMessagePreview.trim().replace('\n', ' ').take(100)
                    appendLine("- [${thread.appName}] ${thread.contactName}$vipTag$unreadTag: $preview")
                }
            }
            if (openFollowUps.isNotEmpty()) {
                if (isNotEmpty()) appendLine()
                appendLine("Open Follow-Up Reminders:")
                for (item in openFollowUps) {
                    appendLine("- ${item.contactName} (${item.appName}): ${item.summary}")
                }
            }
        }.trim()

        return aiClient.summarizeDailyCatchUp(settings, rawDigest)
    }

    private fun resolveActiveSettings(settings: AppSettings): AppSettings {
        val now = System.currentTimeMillis()
        if (settings.quickStatusMode != QuickStatusMode.NONE &&
            settings.quickStatusExpiresAtMs in 1L..now
        ) {
            return settingsStore.updateSettings {
                it.copy(
                    quickStatusMode = QuickStatusMode.NONE,
                    quickStatusExpiresAtMs = 0L
                )
            }
        }
        return settings
    }

    private fun isContactBlocked(contactName: String, blockedContactsCsv: String): Boolean {
        if (blockedContactsCsv.isBlank()) return false
        val cleanContact = contactName.trim()
        if (cleanContact.isEmpty()) return false
        return blockedContactsCsv.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .any { blocked ->
                cleanContact.equals(blocked, ignoreCase = true) ||
                    cleanContact.contains(blocked, ignoreCase = true)
            }
    }

    private fun findMatchingVoiceMacro(userText: String): VoiceMacro? {
        val clean = userText.trim()
        if (clean.isEmpty()) return null
        val macros = repository.getVoiceMacros()
        return macros.firstOrNull { macro ->
            val phrase = macro.triggerPhrase.trim()
            phrase.isNotEmpty() && (
                clean.equals(phrase, ignoreCase = true) ||
                    clean.contains(phrase, ignoreCase = true)
                )
        }
    }

    private suspend fun executeVoiceMacro(macro: VoiceMacro): String {
        val actions = macro.actionsCsv.split(',')
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .distinct()

        if (actions.isEmpty()) {
            return "Voice macro \"${macro.title}\" has no actions configured."
        }

        val sections = mutableListOf<String>()
        for (action in actions) {
            when (action) {
                "CATCH_UP" -> sections.add(buildDailyCatchUpDigest())
                "NEWS" -> sections.add(fetchNewsFriendSummary(null))
                "REPORT" -> sections.add(buildReplyReportSummary())
            }
        }
        return if (sections.isEmpty()) {
            "Voice macro \"${macro.title}\" ran, but had no supported actions."
        } else {
            "⚡ ${macro.title}\n\n${sections.joinToString("\n\n")}"
        }
    }

    private fun isDailyCatchUpQuery(text: String): Boolean {
        val lower = text.trim().lowercase(Locale.ROOT)
        return lower.contains("daily catch up") ||
            lower.contains("daily catch-up") ||
            lower.contains("what did i miss") ||
            lower.contains("catch me up")
    }

    private fun draftNotificationId(threadId: String): Int =
        (threadId.hashCode() and 0x7FFFFFFF).coerceAtLeast(1001)

    companion object {
        private const val TAG = "AutoReplyOrchestrator"
        private const val CHANNEL_DRAFTS = "friendpulse_reply_drafts"

        const val ACTION_APP_DISABLED = "APP_DISABLED"
        const val ACTION_SAVED_MASTER_OFF = "SAVED_MASTER_OFF"
        const val ACTION_SKIPPED_OTP_SHIELD = "SKIPPED_OTP_SHIELD"
        const val ACTION_SKIPPED_SILENT = "SKIPPED_SILENT"
        const val ACTION_SKIPPED_BLOCKED = "SKIPPED_BLOCKED"
        const val ACTION_SKIPPED_NOT_VIP = "SKIPPED_NOT_VIP"
        const val ACTION_SKIPPED_GROUP = "SKIPPED_GROUP"
        const val ACTION_SKIPPED_QUIET_HOURS = "SKIPPED_QUIET_HOURS"
        const val ACTION_SKIPPED_COOLDOWN = "SKIPPED_COOLDOWN"
        const val ACTION_BATCHED_MERGED = "BATCHED_MERGED"
        const val ACTION_AUTO_SENT = "AUTO_SENT"
        const val ACTION_SIMULATED_AUTO_SENT = "SIMULATED_AUTO_SENT"
        const val ACTION_DRAFT_CREATED = "DRAFT_CREATED"

        private const val STATUS_RECEIVED = "RECEIVED"
        private const val STATUS_SENT = "SENT"
        private const val STATUS_AUTO_SENT = "AUTO_SENT"
        private const val STATUS_LOGGED_LOCAL = "LOGGED_LOCAL"
        private const val STATUS_PENDING = "PENDING"
        private const val STATUS_DISMISSED = "DISMISSED"
    }
}
