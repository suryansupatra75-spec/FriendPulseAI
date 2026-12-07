package com.friendpulse.ai.service

import android.app.Notification
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.friendpulse.ai.FriendPulseApp
import com.friendpulse.ai.data.ConnectedAppsCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Listens for incoming messaging notifications, extracts conversation text + RemoteInput reply
 * handles, records enabled app messages into local history, and triggers AI auto-reply orchestration.
 */
class AutoFriendNotificationService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dedupLock = Any()
    private val recentFingerprints = ConcurrentHashMap<String, Long>()

    private data class ExtractedMessage(
        val contactName: String,
        val text: String,
        val isGroup: Boolean,
        val timestamp: Long,
        val replyAction: Notification.Action?
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName?.trim().orEmpty()
        if (pkg.isEmpty() || pkg == applicationContext.packageName) return

        val notification = sbn.notification ?: return
        val flags = notification.flags
        if (sbn.isOngoing ||
            (flags and Notification.FLAG_GROUP_SUMMARY) != 0 ||
            (flags and Notification.FLAG_ONGOING_EVENT) != 0
        ) {
            return
        }

        val extracted = extractMessagePayload(notification, sbn.postTime) ?: return

        serviceScope.launch {
            try {
                val app = applicationContext as? FriendPulseApp ?: return@launch
                val container = app.container

                val isEnabledApp = container.repository.getConnectedApps().any {
                    it.packageName.equals(pkg, ignoreCase = true) && it.enabled
                }
                if (!isEnabledApp) return@launch

                val threadId = ConnectedAppsCatalog.makeThreadId(pkg, extracted.contactName)
                if (isDuplicateWithinWindow(threadId, extracted.text)) {
                    return@launch
                }

                val replyAction = extracted.replyAction
                if (replyAction != null) {
                    RemoteInputCache.put(threadId, replyAction)
                }

                container.orchestrator.handleIncomingNotificationMessage(
                    context = applicationContext,
                    packageName = pkg,
                    contactName = extracted.contactName,
                    incomingText = extracted.text,
                    isGroup = extracted.isGroup,
                    hasReplyAction = replyAction != null,
                    timestamp = extracted.timestamp
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Error handling notification from $pkg", t)
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun extractMessagePayload(
        notification: Notification,
        postTime: Long
    ): ExtractedMessage? {
        val extras = notification.extras ?: Bundle.EMPTY
        val messagingStyle = NotificationCompat.MessagingStyle
            .extractMessagingStyleFromNotification(notification)

        val messages = messagingStyle?.messages.orEmpty()
        val latestStyleMessage = messages.lastOrNull()

        if (messagingStyle != null && latestStyleMessage != null) {
            val userName = messagingStyle.user.name?.toString()?.trim().orEmpty()
            val userKey = messagingStyle.user.key?.trim().orEmpty()
            val senderPerson = latestStyleMessage.person

            val isLocalUserEcho = when {
                senderPerson == null && messages.any { it.person != null } -> true
                senderPerson != null && userKey.isNotEmpty() && senderPerson.key == userKey -> true
                senderPerson != null && userName.isNotEmpty() &&
                    senderPerson.name?.toString()?.trim().equals(userName, ignoreCase = true) -> true
                else -> false
            }
            if (isLocalUserEcho) return null
        }

        val extraTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val extraConvTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?.toString()?.trim().orEmpty()
        val extraBigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?.toString()?.trim().orEmpty()
        val extraText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val extraIsGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)

        val styleSender = latestStyleMessage?.person?.name?.toString()?.trim().orEmpty()
        val styleText = latestStyleMessage?.text?.toString()?.trim().orEmpty()
        val styleConvTitle = messagingStyle?.conversationTitle?.toString()?.trim().orEmpty()

        val rawMessageText = styleText
            .ifEmpty { extraBigText }
            .ifEmpty { extraText }
            .trim()
        if (rawMessageText.isEmpty()) return null

        val convTitle = styleConvTitle.ifEmpty { extraConvTitle }
        val isGroup = (messagingStyle?.isGroupConversation == true) ||
            extraIsGroup ||
            (convTitle.isNotEmpty() && extraTitle.isNotEmpty() &&
                !convTitle.equals(extraTitle, ignoreCase = true))

        val contactName = if (isGroup) {
            convTitle
                .ifEmpty { extraTitle }
                .ifEmpty { "Group Chat" }
        } else {
            styleSender
                .ifEmpty { convTitle }
                .ifEmpty { extraTitle }
                .ifEmpty { "Unknown Contact" }
        }

        val finalText = if (isGroup &&
            styleSender.isNotEmpty() &&
            !styleSender.equals(contactName, ignoreCase = true) &&
            !rawMessageText.startsWith("$styleSender:")
        ) {
            "$styleSender: $rawMessageText"
        } else {
            rawMessageText
        }

        val messageTimestamp = latestStyleMessage?.timestamp?.takeIf { it > 0L }
            ?: postTime.takeIf { it > 0L }
            ?: System.currentTimeMillis()

        val replyAction = findReplyAction(notification)

        return ExtractedMessage(
            contactName = contactName,
            text = finalText,
            isGroup = isGroup,
            timestamp = messageTimestamp,
            replyAction = replyAction
        )
    }

    private fun findReplyAction(notification: Notification): Notification.Action? {
        val actions = notification.actions ?: return null
        val candidates = actions.filter { action ->
            action.actionIntent != null && !action.remoteInputs.isNullOrEmpty()
        }
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { action ->
            action.title?.toString()?.contains("reply", ignoreCase = true) == true
        } ?: candidates.first()
    }

    private fun isDuplicateWithinWindow(threadId: String, text: String): Boolean {
        val now = System.currentTimeMillis()
        val key = "$threadId::${text.trim()}"
        synchronized(dedupLock) {
            pruneOldFingerprints(now)
            val previous = recentFingerprints[key]
            if (previous != null && (now - previous) < DEDUP_WINDOW_MS) {
                return true
            }
            recentFingerprints[key] = now
            return false
        }
    }

    private fun pruneOldFingerprints(now: Long) {
        val cutoff = now - (DEDUP_WINDOW_MS * 4L)
        val iterator = recentFingerprints.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value < cutoff) {
                iterator.remove()
            }
        }
    }

    companion object {
        private const val TAG = "AutoFriendNotifService"
        private const val DEDUP_WINDOW_MS = 8_000L
    }
}

/**
 * Helpers for checking Notification Listener permission and opening Android system settings screens.
 */
object NotificationAccessHelper {

    fun isNotificationServiceEnabled(context: Context): Boolean {
        val appContext = context.applicationContext ?: context
        if (NotificationManagerCompat.getEnabledListenerPackages(appContext)
                .contains(appContext.packageName)
        ) {
            return true
        }
        val flat = Settings.Secure.getString(
            appContext.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        if (flat.isBlank()) return false
        val expectedComponent = ComponentName(appContext, AutoFriendNotificationService::class.java)
        return flat.split(':').any { token ->
            ComponentName.unflattenFromString(token.trim()) == expectedComponent
        }
    }

    fun openNotificationListenerSettings(context: Context) {
        val appContext = context.applicationContext ?: context
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            appContext.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            openAppDetailsSettings(appContext)
        }
    }

    fun openAppDetailsSettings(context: Context) {
        val appContext = context.applicationContext ?: context
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", appContext.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            appContext.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(fallback)
        }
    }
}
