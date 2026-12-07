package com.friendpulse.ai.service

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory cache of live notification inline-reply PendingIntents and RemoteInput handles
 * keyed by deterministic thread ID.
 */
object RemoteInputCache {

    private const val TAG = "RemoteInputCache"
    private const val MAX_AGE_MS = 6L * 60L * 60L * 1000L

    private data class CachedReplyAction(
        val action: Notification.Action,
        val remoteInputs: Array<RemoteInput>,
        val cachedAtMs: Long
    )

    private val cache = ConcurrentHashMap<String, CachedReplyAction>()

    fun put(threadId: String, action: Notification.Action) {
        if (threadId.isBlank()) return
        if (action.actionIntent == null) return
        val remoteInputs = action.remoteInputs
        if (remoteInputs.isNullOrEmpty()) return

        val now = System.currentTimeMillis()
        pruneExpired(now)
        cache[threadId] = CachedReplyAction(
            action = action,
            remoteInputs = remoteInputs.copyOf(),
            cachedAtMs = now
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
        return try {
            pendingIntent.send(appContext, 0, replyIntent)
            true
        } catch (e: PendingIntent.CanceledException) {
            Log.w(TAG, "Cached reply PendingIntent canceled for thread=$threadId", e)
            cache.remove(threadId, entry)
            false
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to fire RemoteInput reply for thread=$threadId", t)
            false
        }
    }

    fun remove(threadId: String) {
        if (threadId.isNotBlank()) {
            cache.remove(threadId)
        }
    }

    fun clear() {
        cache.clear()
    }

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
}
