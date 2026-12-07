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
import com.friendpulse.ai.data.ConnectedAppsCatalog
import com.friendpulse.ai.data.ConversationRepository
import com.friendpulse.ai.data.DatabaseHelper
import com.friendpulse.ai.data.SettingsStore
import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.AppSettings
import com.friendpulse.ai.model.ChatMessage
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.model.PendingDraft
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.model.ReplySuggestions
import java.util.Calendar

/**
 * Coordinates incoming message persistence, agent/style routing, AI reply generation,
 * live RemoteInput auto-sending, pending draft approvals, and friend-mode chats.
 */
class AutoReplyOrchestrator(
    val repository: ConversationRepository,
    val settingsStore: SettingsStore,
    val aiClient: AiProviderClient
) {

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
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_APP_DISABLED,
                note = "Saved message; $appName is paused in Connected Apps."
            )
        }

        val settings = settingsStore.currentSettings()
        if (!settings.masterAutoReplyEnabled) {
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SAVED_MASTER_OFF,
                note = "Saved to past conversations (Auto-Reply master switch is OFF)."
            )
        }

        if (isGroup && settings.ignoreGroupChats) {
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SKIPPED_GROUP,
                note = "Saved to history (group chats are ignored)."
            )
        }

        val hour24 = Calendar.getInstance().apply { timeInMillis = timestamp }.get(Calendar.HOUR_OF_DAY)
        if (AgentRouter.isWithinQuietHours(settings, hour24)) {
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SKIPPED_QUIET_HOURS,
                note = "Saved to history (Quiet Hours active)."
            )
        }

        val lastAutoReplyMs = settingsStore.getLastReplyTimestamp(threadId)
        val isStalePreReply = lastAutoReplyMs > 0L && timestamp > 0L && timestamp <= lastAutoReplyMs
        if (isStalePreReply) {
            return AutoReplyResult(
                threadId = threadId,
                storedMessage = storedMessage,
                actionTaken = ACTION_SKIPPED_COOLDOWN,
                note = "Skipped stale notification predating last auto-reply."
            )
        }

        val prepared = prepareReplySuggestions(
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
        val shouldAutoSend = settings.autoSendGlobal &&
            agent.autoSend &&
            canLiveReply &&
            remainingCooldown <= 0L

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
                return AutoReplyResult(
                    threadId = threadId,
                    storedMessage = storedMessage,
                    actionTaken = ACTION_AUTO_SENT,
                    sentText = suggestions.primaryReply,
                    note = "${agent.emoji} ${agent.name} auto-replied (${style.label}, ${suggestions.providerUsed})."
                )
            }
        }

        val draftId = createAndStorePendingDraft(
            thread = thread,
            incomingText = cleanText,
            agent = agent,
            suggestions = suggestions
        )
        postDraftHelperNotification(
            context = context,
            threadId = threadId,
            contactName = cleanContact,
            appName = appName,
            agent = agent,
            primaryDraft = suggestions.primaryReply
        )
        val reasonSuffix = when {
            !settings.autoSendGlobal -> "Safe Draft Mode"
            !agent.autoSend -> "${agent.name} requires approval"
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

        val settings = settingsStore.currentSettings()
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
        // Manual approval must never freeze the thread behind an auto-send cooldown.
        settingsStore.clearCooldown(draft.threadId)
        cancelDraftHelperNotification(context, draft.threadId)
        return sentLive
    }

    fun dismissPendingDraft(draftId: Long) {
        repository.updateDraftStatus(draftId, STATUS_DISMISSED)
    }

    suspend fun sendFriendChatMessage(
        sessionKey: String,
        agentId: String,
        userText: String,
        referencedThreadId: String?
    ): FriendChatEntry {
        val cleanText = userText.trim()
        val settings = settingsStore.currentSettings()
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

        val referencedThread = cleanRefId?.let { repository.getThread(it) }
        val referencedHistory = referencedThread
            ?.let { repository.getMessagesForThread(it.id, limit = 30) }
            .orEmpty()

        val (replyText, _) = aiClient.generateFriendChatReply(
            settings = settings,
            agent = agent,
            userMessage = cleanText,
            friendHistory = priorFriendHistory,
            referencedThread = referencedThread,
            referencedHistory = referencedHistory
        )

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
        val settings = settingsStore.currentSettings()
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
        // Manual reply must never trigger an auto-reply cooldown against the friend's next message.
        settingsStore.clearCooldown(threadId)
        return sentLive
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
            unreadCount = 1,
            preferredStyle = existingThread?.preferredStyle,
            assignedAgentId = existingThread?.assignedAgentId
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

    private fun draftNotificationId(threadId: String): Int =
        (threadId.hashCode() and 0x7FFFFFFF).coerceAtLeast(1001)

    companion object {
        private const val TAG = "AutoReplyOrchestrator"
        private const val CHANNEL_DRAFTS = "friendpulse_reply_drafts"

        const val ACTION_APP_DISABLED = "APP_DISABLED"
        const val ACTION_SAVED_MASTER_OFF = "SAVED_MASTER_OFF"
        const val ACTION_SKIPPED_GROUP = "SKIPPED_GROUP"
        const val ACTION_SKIPPED_QUIET_HOURS = "SKIPPED_QUIET_HOURS"
        const val ACTION_SKIPPED_COOLDOWN = "SKIPPED_COOLDOWN"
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
