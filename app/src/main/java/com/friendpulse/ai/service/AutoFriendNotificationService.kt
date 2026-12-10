package com.friendpulse.ai.service

import android.annotation.SuppressLint
import android.app.Notification
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.friendpulse.ai.FriendPulseApp
import com.friendpulse.ai.data.ConnectedAppsCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Listens for incoming messaging notifications, extracts conversation text + RemoteInput reply
 * handles, guards against self-echoes / bundled multi-sender notifications / Doze throttling,
 * records enabled app messages into local history, and triggers AI auto-reply orchestration.
 */
class AutoFriendNotificationService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dedupLock = Any()
    private val recentFingerprints = ConcurrentHashMap<String, Long>()

    private data class ExtractedMessage(
        val contactName: String,
        val senderName: String,
        val text: String,
        val rawText: String,
        val isGroup: Boolean,
        val timestamp: Long,
        val replyAction: Notification.Action?
    )

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName?.trim().orEmpty()
        if (pkg.isEmpty() || pkg == applicationContext.packageName) return

        val notification = sbn.notification ?: return
        if (tryHandleMediaNotification(pkg, notification)) {
            return
        }

        val flags = notification.flags
        if (sbn.isOngoing ||
            (flags and Notification.FLAG_GROUP_SUMMARY) != 0 ||
            (flags and Notification.FLAG_ONGOING_EVENT) != 0
        ) {
            return
        }

        val extracted = extractMessagePayload(notification, sbn.postTime) ?: return
        val sbnKey = sbn.key.orEmpty()
        val postTime = sbn.postTime
        val wakeLock = acquireShortWakeLock()

        try {
            serviceScope.launch {
                try {
                    val app = applicationContext as? FriendPulseApp ?: return@launch
                    val container = app.container

                    val isEnabledApp = container.repository.getConnectedApps().any {
                        it.packageName.equals(pkg, ignoreCase = true) && it.enabled
                    }
                    if (!isEnabledApp) return@launch

                    val settings = container.settingsStore.currentSettings()
                    val selfDisplayName = settings.userDisplayName.trim()
                    if (selfDisplayName.isNotEmpty() &&
                        (extracted.senderName.equals(selfDisplayName, ignoreCase = true) ||
                            (!extracted.isGroup && extracted.contactName.equals(selfDisplayName, ignoreCase = true)))
                    ) {
                        return@launch
                    }

                    if (RemoteInputCache.wasRecentlySentByUs(pkg, extracted.text) ||
                        RemoteInputCache.wasRecentlySentByUs(pkg, extracted.rawText)
                    ) {
                        return@launch
                    }

                    val threadId = ConnectedAppsCatalog.makeThreadId(pkg, extracted.contactName)
                    val replyAction = extracted.replyAction
                    if (isDuplicateWithinWindow(sbnKey, threadId, extracted.text, replyAction != null)) {
                        return@launch
                    }

                    if (replyAction != null) {
                        RemoteInputCache.put(
                            threadId = threadId,
                            action = replyAction,
                            sbnKey = sbnKey,
                            postTime = postTime
                        )
                    }

                    DynamicIslandState.postBanner(
                        emoji = "📩",
                        text = "${extracted.contactName}: ${extracted.text.take(28)}",
                        accentColor = 0xFF6366F1.toInt()
                    )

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
                } finally {
                    releaseWakeLock(wakeLock)
                }
            }
        } catch (t: Throwable) {
            releaseWakeLock(wakeLock)
            Log.e(TAG, "Failed to dispatch notification coroutine for $pkg", t)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        val pkg = sbn?.packageName?.trim().orEmpty()
        if (pkg.isNotEmpty()) {
            DynamicIslandState.clearMedia(pkg)
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        try {
            NotificationListenerService.requestRebind(
                ComponentName(this, AutoFriendNotificationService::class.java)
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to request NotificationListenerService rebind", t)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun tryHandleMediaNotification(
        packageName: String,
        notification: Notification
    ): Boolean {
        val extras = notification.extras ?: Bundle.EMPTY
        val isMediaApp = packageName.lowercase(Locale.ROOT) in MEDIA_PACKAGES ||
            notification.category == Notification.CATEGORY_TRANSPORT ||
            extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        if (!isMediaApp) return false

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        if (title.isEmpty()) return true

        val artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            .ifEmpty { extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty() }

        val actions = notification.actions?.toList().orEmpty()
        var prevAction: Notification.Action? = null
        var playPauseAction: Notification.Action? = null
        var nextAction: Notification.Action? = null

        for (action in actions) {
            val label = action.title?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            when {
                prevAction == null && (label.contains("prev") || label.contains("rewind") || label.contains("back")) ->
                    prevAction = action
                playPauseAction == null && (label.contains("pause") || label.contains("play") || label.contains("resume")) ->
                    playPauseAction = action
                nextAction == null && (label.contains("next") || label.contains("forward") || label.contains("skip")) ->
                    nextAction = action
            }
        }

        if (playPauseAction == null && actions.isNotEmpty()) {
            when {
                actions.size >= 3 -> {
                    if (prevAction == null) prevAction = actions[0]
                    playPauseAction = actions[1]
                    if (nextAction == null) nextAction = actions[2]
                }
                actions.size == 2 -> {
                    playPauseAction = actions[0]
                    if (nextAction == null) nextAction = actions[1]
                }
                else -> playPauseAction = actions[0]
            }
        }

        val playPauseTitle = playPauseAction?.title?.toString()?.trim().orEmpty()
        val isPlaying = when {
            playPauseTitle.contains("pause", ignoreCase = true) -> true
            playPauseTitle.contains("play", ignoreCase = true) -> false
            else -> true
        }

        DynamicIslandState.updateMedia(
            packageName = packageName,
            appName = ConnectedAppsCatalog.displayNameForPackage(packageName),
            title = title,
            artist = artist,
            isPlaying = isPlaying,
            prevAction = prevAction,
            playPauseAction = playPauseAction,
            nextAction = nextAction
        )
        return true
    }

    private fun extractMessagePayload(
        notification: Notification,
        postTime: Long
    ): ExtractedMessage? {
        val extras = notification.extras ?: Bundle.EMPTY
        val extraTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()

        val messagingStyle = NotificationCompat.MessagingStyle
            .extractMessagingStyleFromNotification(notification)

        val messages = messagingStyle?.messages.orEmpty()
        val latestStyleMessage = messages.lastOrNull()
        val userName = messagingStyle?.user?.name?.toString()?.trim().orEmpty()
        val userKey = messagingStyle?.user?.key?.trim().orEmpty()

        if (messagingStyle != null && latestStyleMessage != null) {
            val senderPerson = latestStyleMessage.person
            val isLocalUserEcho = when {
                senderPerson == null && messages.any { it.person != null } -> true
                senderPerson != null && isSelfPerson(senderPerson, userName, userKey) -> true
                else -> false
            }
            if (isLocalUserEcho) return null
        }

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
        if (rawMessageText.isEmpty() || isSelfOrStatusText(rawMessageText)) return null

        val convTitle = styleConvTitle.ifEmpty { extraConvTitle }
        val isGroup = (messagingStyle?.isGroupConversation == true) ||
            extraIsGroup ||
            (convTitle.isNotEmpty() && extraTitle.isNotEmpty() &&
                !convTitle.equals(extraTitle, ignoreCase = true))

        if (!isGroup && messagingStyle != null) {
            val distinctSenders = messages.mapNotNull { msg ->
                val person = msg.person ?: return@mapNotNull null
                val name = person.name?.toString()?.trim().orEmpty()
                if (name.isEmpty() || isSelfPerson(person, userName, userKey)) {
                    null
                } else {
                    name.lowercase(Locale.ROOT)
                }
            }.distinct()

            if (distinctSenders.size > 1) {
                val explicitContactHeader = convTitle.ifEmpty { extraTitle }
                val latestPerson = latestStyleMessage?.person
                val latestIsExplicitNonSelf = latestPerson != null &&
                    styleSender.isNotEmpty() &&
                    !isSelfPerson(latestPerson, userName, userKey)
                val matchesHeader = latestIsExplicitNonSelf &&
                    explicitContactHeader.isNotEmpty() &&
                    styleSender.equals(explicitContactHeader, ignoreCase = true)
                if (!matchesHeader) {
                    Log.d(TAG, "Skipping bundled multi-sender notification to avoid mismatched RemoteInput")
                    return null
                }
            }
        }

        val rawContactName = if (isGroup) {
            convTitle
                .ifEmpty { extraTitle }
                .ifEmpty { "Group Chat" }
        } else {
            styleSender
                .ifEmpty { convTitle }
                .ifEmpty { extraTitle }
                .ifEmpty { "Unknown Contact" }
        }

        var contactName = rawContactName
        var resolvedRawText = rawMessageText
        if (isGenericOrSelfTitle(contactName)) {
            val colonIdx = rawMessageText.indexOf(": ")
            if (colonIdx in 1..40 && messagingStyle == null) {
                val parsedSender = rawMessageText.substring(0, colonIdx).trim()
                val parsedBody = rawMessageText.substring(colonIdx + 2).trim()
                if (parsedSender.isNotEmpty() && parsedBody.isNotEmpty() && !isGenericOrSelfTitle(parsedSender)) {
                    contactName = parsedSender
                    resolvedRawText = parsedBody
                } else {
                    return null
                }
            } else {
                return null
            }
        }

        val finalText = if (isGroup &&
            styleSender.isNotEmpty() &&
            !styleSender.equals(contactName, ignoreCase = true) &&
            !resolvedRawText.startsWith("$styleSender:")
        ) {
            "$styleSender: $resolvedRawText"
        } else {
            resolvedRawText
        }

        if (isSelfOrStatusText(finalText)) return null

        val messageTimestamp = latestStyleMessage?.timestamp?.takeIf { it > 0L }
            ?: postTime.takeIf { it > 0L }
            ?: System.currentTimeMillis()

        val replyAction = findReplyAction(notification)

        return ExtractedMessage(
            contactName = contactName,
            senderName = styleSender.ifEmpty { contactName },
            text = finalText,
            rawText = rawMessageText,
            isGroup = isGroup,
            timestamp = messageTimestamp,
            replyAction = replyAction
        )
    }

    private fun isSelfPerson(
        person: Person,
        userName: String,
        userKey: String
    ): Boolean {
        val personKey = person.key?.trim().orEmpty()
        if (userKey.isNotEmpty() && personKey == userKey) return true
        val personName = person.name?.toString()?.trim().orEmpty()
        if (userName.isNotEmpty() && personName.equals(userName, ignoreCase = true)) return true
        return personName.equals("You", ignoreCase = true)
    }

    private fun isGenericOrSelfTitle(rawTitle: String): Boolean {
        val title = rawTitle.trim()
        if (title.isEmpty()) return false
        val lower = title.lowercase(Locale.ROOT)
        if (lower in GENERIC_OR_SYSTEM_TITLES) return true
        return SUMMARY_COUNT_MESSAGES_REGEX.matches(title) ||
            SUMMARY_COUNT_CHATS_REGEX.matches(title) ||
            SELF_TITLE_PREFIX_REGEX.matches(title)
    }

    private fun isSelfOrStatusText(rawText: String): Boolean {
        val lower = rawText.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return true
        return SELF_TEXT_PREFIXES.any { prefix -> lower.startsWith(prefix) }
    }

    private fun findReplyAction(notification: Notification): Notification.Action? {
        val primaryActions = notification.actions?.toList().orEmpty()
        val primaryMatch = pickReplyAction(primaryActions)
        if (primaryMatch != null) return primaryMatch

        val wearableActions = try {
            Notification.WearableExtender(notification).actions
        } catch (_: Throwable) {
            emptyList()
        }
        return pickReplyAction(wearableActions)
    }

    private fun pickReplyAction(actions: List<Notification.Action>): Notification.Action? {
        val candidates = actions.filter { action ->
            action.actionIntent != null && !action.remoteInputs.isNullOrEmpty()
        }
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { action ->
            action.title?.toString()?.contains("reply", ignoreCase = true) == true
        } ?: candidates.first()
    }

    private fun isDuplicateWithinWindow(
        sbnKey: String,
        threadId: String,
        text: String,
        hasReplyAction: Boolean
    ): Boolean {
        val now = System.currentTimeMillis()
        val normalizedText = text.trim().replace(WHITESPACE_REGEX, " ").lowercase(Locale.ROOT)
        val sbnKeyNorm = sbnKey.trim()
        val sbnFingerprint = "sbn::$sbnKeyNorm::$threadId::$normalizedText"
        val threadFingerprint = "msg::$threadId::$normalizedText"
        synchronized(dedupLock) {
            pruneOldFingerprints(now)
            val prevSbn = if (sbnKeyNorm.isNotEmpty()) recentFingerprints[sbnFingerprint] else null
            val prevThread = recentFingerprints[threadFingerprint]
            val seenRecently = (prevSbn != null && (now - prevSbn) < DEDUP_WINDOW_MS) ||
                (prevThread != null && (now - prevThread) < DEDUP_WINDOW_MS)
            if (seenRecently && !(hasReplyAction && !RemoteInputCache.hasLiveReplyAction(threadId))) {
                return true
            }
            if (sbnKeyNorm.isNotEmpty()) {
                recentFingerprints[sbnFingerprint] = now
            }
            recentFingerprints[threadFingerprint] = now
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

    private fun acquireShortWakeLock(): PowerManager.WakeLock? = try {
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)?.apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
    } catch (t: Throwable) {
        Log.w(TAG, "Unable to acquire partial WakeLock", t)
        null
    }

    private fun releaseWakeLock(wakeLock: PowerManager.WakeLock?) {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock.release()
            }
        } catch (_: Throwable) {
            // Safe no-op if timeout already released the WakeLock
        }
    }

    companion object {
        private const val TAG = "AutoFriendNotifService"
        private const val DEDUP_WINDOW_MS = 45_000L
        private const val WAKE_LOCK_TAG = "FriendPulse:AutoReplyWake"
        private const val WAKE_LOCK_TIMEOUT_MS = 25_000L
        private val WHITESPACE_REGEX = Regex("\\s+")

        private val MEDIA_PACKAGES = setOf(
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "com.apple.android.music",
            "com.amazon.mp3",
            "com.jio.media.jiobeats",
            "com.gaana",
            "com.bsbportal.music",
            "com.sec.android.app.music"
        )

        private val GENERIC_OR_SYSTEM_TITLES = setOf(
            "unknown contact",
            "you",
            "instagram",
            "whatsapp",
            "whatsapp business",
            "telegram",
            "messenger",
            "messages",
            "discord",
            "signal"
        )
        private val SUMMARY_COUNT_MESSAGES_REGEX =
            Regex("^\\d+\\s+(new\\s+)?messages?.*", RegexOption.IGNORE_CASE)
        private val SUMMARY_COUNT_CHATS_REGEX =
            Regex("^\\d+\\s+chats?.*", RegexOption.IGNORE_CASE)
        private val SELF_TITLE_PREFIX_REGEX =
            Regex("^you(\\s+sent|\\s*:).*", RegexOption.IGNORE_CASE)

        private val SELF_TEXT_PREFIXES = listOf(
            "you:",
            "you sent",
            "you reacted",
            "typing...",
            "typing…",
            "recording...",
            "recording…"
        )
    }
}

/**
 * Helpers for checking Notification Listener & Battery Optimization permissions and opening
 * the corresponding Android system settings screens.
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

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val appContext = context.applicationContext ?: context
        val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return true
        return powerManager.isIgnoringBatteryOptimizations(appContext.packageName)
    }

    @SuppressLint("BatteryLife")
    fun openBatteryOptimizationSettings(context: Context) {
        val appContext = context.applicationContext ?: context
        val requestIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${appContext.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            appContext.startActivity(requestIntent)
        } catch (_: Throwable) {
            val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                appContext.startActivity(listIntent)
            } catch (_: Throwable) {
                openAppDetailsSettings(appContext)
            }
        }
    }

    fun canDrawOverlays(context: Context): Boolean {
        val appContext = context.applicationContext ?: context
        return Settings.canDrawOverlays(appContext)
    }

    fun openOverlaySettings(context: Context) {
        val appContext = context.applicationContext ?: context
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${appContext.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            appContext.startActivity(intent)
        } catch (_: Throwable) {
            openAppDetailsSettings(appContext)
        }
    }

    fun startFloatingService(context: Context) {
        val appContext = context.applicationContext ?: context
        if (!canDrawOverlays(appContext)) return
        val intent = Intent(appContext, FloatingFriendService::class.java).apply {
            action = FloatingFriendService.ACTION_START
        }
        try {
            ContextCompat.startForegroundService(appContext, intent)
        } catch (t: Throwable) {
            Log.w("NotificationAccessHelper", "Unable to start FloatingFriendService", t)
        }
    }

    fun stopFloatingService(context: Context) {
        val appContext = context.applicationContext ?: context
        val intent = Intent(appContext, FloatingFriendService::class.java).apply {
            action = FloatingFriendService.ACTION_STOP
        }
        try {
            appContext.stopService(intent)
        } catch (_: Throwable) {
            // Safe no-op if service is not running
        }
    }
}
