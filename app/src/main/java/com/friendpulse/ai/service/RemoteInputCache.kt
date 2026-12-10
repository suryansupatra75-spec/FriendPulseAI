package com.friendpulse.ai.service

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory cache of live notification inline-reply PendingIntents and RemoteInput handles
 * keyed by deterministic thread ID, plus a short-lived echo guard for replies we just sent.
 */
object RemoteInputCache {

    private const val TAG = "RemoteInputCache"
    private const val MAX_AGE_MS = 6L * 60L * 60L * 1000L
    private const val SENT_ECHO_RETENTION_MS = 5L * 60L * 1000L
    private val WHITESPACE_REGEX = Regex("\\s+")

    private data class CachedReplyAction(
        val action: Notification.Action,
        val remoteInputs: Array<RemoteInput>,
        val cachedAtMs: Long,
        val sbnKey: String,
        val postTime: Long
    )

    private val cache = ConcurrentHashMap<String, CachedReplyAction>()
    private val sentReplyTimestamps = ConcurrentHashMap<String, Long>()
    @Volatile
    var lastSendFailureReason: String? = null
        private set

    fun put(
        threadId: String,
        action: Notification.Action,
        sbnKey: String = "",
        postTime: Long = 0L
    ) {
        if (threadId.isBlank()) return
        if (action.actionIntent == null) return
        val remoteInputs = action.remoteInputs
        if (remoteInputs.isNullOrEmpty()) return

        val now = System.currentTimeMillis()
        pruneExpired(now)
        cache[threadId] = CachedReplyAction(
            action = action,
            remoteInputs = remoteInputs.copyOf(),
            cachedAtMs = now,
            sbnKey = sbnKey.trim(),
            postTime = postTime
        )
    }

    fun hasLiveReplyAction(threadId: String): Boolean {
        if (threadId.isBlank()) return false
        val now = System.currentTimeMillis()
        pruneExpired(now)
        val entry = cache[threadId] ?: return false
        if (isExpired(entry, now)) {
            cache.remove(threadId, entry)
            return false
        }
        return entry.action.actionIntent != null && entry.remoteInputs.isNotEmpty()
    }

    fun sendReply(context: Context, threadId: String, replyText: String): Boolean {
        val trimmedText = replyText.trim()
        if (threadId.isBlank() || trimmedText.isEmpty()) return false

        val now = System.currentTimeMillis()
        pruneExpired(now)
        val entry = cache[threadId] ?: return false
        if (isExpired(entry, now)) {
            cache.remove(threadId, entry)
            return false
        }

        val pendingIntent = entry.action.actionIntent ?: run {
            cache.remove(threadId, entry)
            return false
        }
        val remoteInputs = entry.remoteInputs
        if (remoteInputs.isEmpty()) {
            cache.remove(threadId, entry)
            return false
        }

        val replyIntent = Intent().apply {
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        }
        val results = Bundle()
        for (remoteInput in remoteInputs) {
            results.putCharSequence(remoteInput.resultKey, trimmedText)
        }
        RemoteInput.addResultsToIntent(remoteInputs, replyIntent, results)

        if (replyIntent.clipData == null) {
            val clipIntent = Intent().putExtra(RemoteInput.EXTRA_RESULTS_DATA, results)
            replyIntent.clipData = ClipData.newIntent(RemoteInput.RESULTS_CLIP_LABEL, clipIntent)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            RemoteInput.setResultsSource(replyIntent, RemoteInput.SOURCE_FREE_FORM_INPUT)
        }

        val appContext = context.applicationContext ?: context
        lastSendFailureReason = null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                    .toBundle()
                pendingIntent.send(appContext, 0, replyIntent, null, null, null, options)
            } else {
                pendingIntent.send(appContext, 0, replyIntent)
            }
            // Single-use PendingIntent guard: remove immediately so it can never be reused/replayed.
            cache.remove(threadId, entry)
            true
        } catch (e: PendingIntent.CanceledException) {
            Log.w(TAG, "Cached reply PendingIntent canceled for thread=$threadId", e)
            lastSendFailureReason = "Notification reply expired/canceled"
            cache.remove(threadId, entry)
            false
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to fire RemoteInput reply for thread=$threadId", t)
            lastSendFailureReason = t.javaClass.simpleName + ": " + (t.message ?: "send error")
            false
        }
    }

    fun recordSentReply(packageName: String, text: String) {
        val pkg = packageName.trim().lowercase(Locale.ROOT)
        val norm = normalizeEchoText(text)
        if (pkg.isEmpty() || norm.isEmpty()) return

        val now = System.currentTimeMillis()
        pruneSentReplies(now, SENT_ECHO_RETENTION_MS)
        sentReplyTimestamps["$pkg::$norm"] = now
    }

    fun wasRecentlySentByUs(
        packageName: String,
        text: String,
        windowMs: Long = 120_000L
    ): Boolean {
        if (windowMs <= 0L) return false
        val pkg = packageName.trim().lowercase(Locale.ROOT)
        val norm = normalizeEchoText(text)
        if (pkg.isEmpty() || norm.isEmpty()) return false

        val now = System.currentTimeMillis()
        pruneSentReplies(now, maxOf(windowMs, SENT_ECHO_RETENTION_MS))

        val candidateTexts = buildList {
            add(norm)
            stripKnownSelfPrefix(norm)?.let { add(it) }
        }
        for (candidate in candidateTexts) {
            val ts = sentReplyTimestamps["$pkg::$candidate"] ?: continue
            val elapsed = now - ts
            if (elapsed in 0L..windowMs) {
                return true
            }
        }
        return false
    }

    fun remove(threadId: String) {
        if (threadId.isNotBlank()) {
            cache.remove(threadId)
        }
    }

    fun clear() {
        cache.clear()
        sentReplyTimestamps.clear()
    }

    private fun normalizeEchoText(text: String): String =
        text.trim().replace(WHITESPACE_REGEX, " ").lowercase(Locale.ROOT)

    private fun stripKnownSelfPrefix(normalized: String): String? = when {
        normalized.startsWith("you: ") -> normalized.removePrefix("you: ").trim()
        normalized.startsWith("you sent: ") -> normalized.removePrefix("you sent: ").trim()
        normalized.startsWith("you sent ") -> normalized.removePrefix("you sent ").trim()
        else -> null
    }?.takeIf { it.isNotEmpty() }

    private fun isExpired(entry: CachedReplyAction, nowMs: Long): Boolean =
        (nowMs - entry.cachedAtMs) > MAX_AGE_MS

    private fun pruneExpired(nowMs: Long) {
        val iterator = cache.entries.iterator()
        while (iterator.hasNext()) {
            val item = iterator.next()
            if (isExpired(item.value, nowMs)) {
                iterator.remove()
            }
        }
    }

    private fun pruneSentReplies(nowMs: Long, maxAgeMs: Long) {
        val iterator = sentReplyTimestamps.entries.iterator()
        while (iterator.hasNext()) {
            val elapsed = nowMs - iterator.next().value
            if (elapsed > maxAgeMs || elapsed < 0L) {
                iterator.remove()
            }
        }
    }
}
