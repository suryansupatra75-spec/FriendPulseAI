package com.friendpulse.ai.service

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MediaTrackState(
    val packageName: String,
    val appName: String,
    val title: String,
    val artist: String,
    val isPlaying: Boolean = true,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class IslandActivityBanner(
    val emoji: String,
    val text: String,
    val accentColor: Int,
    val expiresAtMs: Long
)

/**
 * Shared reactive state backing the Dynamic Island pill, music mini-player controls,
 * and transient device/message activity banners.
 */
object DynamicIslandState {

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _mediaTrack = MutableStateFlow<MediaTrackState?>(null)
    val mediaTrack: StateFlow<MediaTrackState?> = _mediaTrack.asStateFlow()

    private val _activityBanner = MutableStateFlow<IslandActivityBanner?>(null)
    val activityBanner: StateFlow<IslandActivityBanner?> = _activityBanner.asStateFlow()

    private var prevAction: Notification.Action? = null
    private var playPauseAction: Notification.Action? = null
    private var nextAction: Notification.Action? = null

    private var bannerToken = 0L
    private var clearBannerRunnable: Runnable? = null

    fun updateMedia(
        packageName: String,
        appName: String,
        title: String,
        artist: String,
        isPlaying: Boolean,
        prevAction: Notification.Action?,
        playPauseAction: Notification.Action?,
        nextAction: Notification.Action?
    ) {
        val cleanPkg = packageName.trim()
        val cleanTitle = title.trim()
        if (cleanPkg.isEmpty() || cleanTitle.isEmpty()) return

        synchronized(lock) {
            this.prevAction = prevAction
            this.playPauseAction = playPauseAction
            this.nextAction = nextAction
            _mediaTrack.value = MediaTrackState(
                packageName = cleanPkg,
                appName = appName.trim().ifEmpty { "Music" },
                title = cleanTitle,
                artist = artist.trim(),
                isPlaying = isPlaying,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun clearMedia(packageName: String?) {
        synchronized(lock) {
            val current = _mediaTrack.value ?: return
            if (packageName == null || current.packageName.equals(packageName.trim(), ignoreCase = true)) {
                prevAction = null
                playPauseAction = null
                nextAction = null
                _mediaTrack.value = null
            }
        }
    }

    fun triggerPrev(context: Context): Boolean = triggerMediaAction(context, prevAction)

    fun triggerPlayPause(context: Context): Boolean {
        val sent = triggerMediaAction(context, playPauseAction)
        if (sent) {
            synchronized(lock) {
                _mediaTrack.value = _mediaTrack.value?.let { current ->
                    current.copy(isPlaying = !current.isPlaying, updatedAtMs = System.currentTimeMillis())
                }
            }
        }
        return sent
    }

    fun triggerNext(context: Context): Boolean = triggerMediaAction(context, nextAction)

    fun postBanner(
        emoji: String,
        text: String,
        accentColor: Int,
        durationMs: Long = 4500L
    ) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return
        val safeDuration = durationMs.coerceAtLeast(500L)
        val expiresAt = System.currentTimeMillis() + safeDuration

        synchronized(lock) {
            bannerToken++
            val token = bannerToken
            clearBannerRunnable?.let { mainHandler.removeCallbacks(it) }
            _activityBanner.value = IslandActivityBanner(
                emoji = emoji.trim().ifEmpty { "✨" },
                text = cleanText,
                accentColor = accentColor,
                expiresAtMs = expiresAt
            )
            val runnable = Runnable {
                synchronized(lock) {
                    if (bannerToken == token) {
                        _activityBanner.value = null
                        clearBannerRunnable = null
                    }
                }
            }
            clearBannerRunnable = runnable
            mainHandler.postDelayed(runnable, safeDuration)
        }
    }

    private fun triggerMediaAction(context: Context, action: Notification.Action?): Boolean {
        val pendingIntent = action?.actionIntent ?: return false
        val appContext = context.applicationContext ?: context
        return try {
            pendingIntent.send(appContext, 0, Intent())
            true
        } catch (_: Throwable) {
            false
        }
    }
}
