package com.friendpulse.ai.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.friendpulse.ai.FriendPulseApp
import com.friendpulse.ai.MainActivity
import com.friendpulse.ai.data.DatabaseHelper
import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.voice.VoiceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Foreground overlay service providing either a top-center Dynamic Island status pill or a
 * compact floating AI friend orb that expands into an interactive mini assistant window.
 */
class FloatingFriendService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var rootFrame: FrameLayout
    private lateinit var layoutParams: WindowManager.LayoutParams

    private lateinit var collapsedPillView: LinearLayout
    private lateinit var pillDotView: View
    private lateinit var pillEmojiView: TextView
    private lateinit var pillStatusView: TextView

    private lateinit var collapsedOrbView: CuteOrbView

    private lateinit var speechBubbleFrame: FrameLayout
    private lateinit var speechBubbleView: TextView
    private lateinit var speechBubbleParams: WindowManager.LayoutParams

    private lateinit var expandedCardView: LinearLayout
    private lateinit var headerRow: LinearLayout
    private lateinit var agentSwitcherButton: TextView
    private lateinit var musicMiniBar: LinearLayout
    private lateinit var musicTrackLabel: TextView
    private lateinit var musicPlayPauseBtn: TextView
    private lateinit var transcriptScroll: ScrollView
    private lateinit var transcriptContainer: LinearLayout
    private lateinit var thinkingRow: TextView
    private lateinit var inputField: EditText
    private lateinit var voiceButton: TextView
    private lateinit var sendButton: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private var hideBubbleRunnable: Runnable? = null
    private var bannerExpiryRunnable: Runnable? = null
    private var islandMorphAnimator: ValueAnimator? = null
    private var currentIslandWidthPx = 0
    private var currentIslandHeightPx = 0
    private var isIslandCompactActive = false
    private var speechBubbleAttached = false
    private var receiverRegistered = false

    private var overlayAttached = false
    private var isExpanded = false
    private var isIslandMode = true
    private var hasUserDragged = false
    private var currentStatusText = "Ready"
    private var currentVoiceState = VoiceState.IDLE
    private var currentSpokenText = ""
    private var currentHeardText = ""
    private var currentMediaTrack: MediaTrackState? = null
    private var currentBanner: IslandActivityBanner? = null
    private var isContinuousVoiceActive = false
    private var startedVoiceFromFloating = false
    private var voiceStatusNote: String? = null
    private var activeAgentId = "agent_buddy"
    private var agentInitialized = false
    private var cachedAgents: List<AiAgent> = emptyList()
    private var isSending = false
    private var observersStarted = false
    private var transcriptJob: Job? = null

    private val systemEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_POWER_CONNECTED ->
                    DynamicIslandState.postBanner("⚡", "Charging", 0xFFF59E0B.toInt())
                Intent.ACTION_POWER_DISCONNECTED ->
                    DynamicIslandState.postBanner("🔋", "Unplugged", 0xFF94A3B8.toInt())
                Intent.ACTION_HEADSET_PLUG -> {
                    val state = intent.getIntExtra("state", -1)
                    if (state == 1) {
                        DynamicIslandState.postBanner("🎧", "Headphones Connected", 0xFF38BDF8.toInt())
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        buildOverlayViews()
        initLayoutParams()
        registerSystemEventReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!startForegroundCompat()) {
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_STOP) {
            closeOverlayService()
            return START_NOT_STICKY
        }

        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission missing; stopping FloatingFriendService")
            removeOverlaySafely()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val app = applicationContext as? FriendPulseApp
        if (app == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val settings = app.container.settingsStore.currentSettings()
        isIslandMode = settings.floatingIslandMode
        collapsedOrbView.setOrbVisualStyle(settings.orbVisualStyle)
        if (!agentInitialized) {
            activeAgentId = settings.defaultAgentId.ifBlank { "agent_buddy" }
            agentInitialized = true
        }

        if (!isExpanded && !hasUserDragged) {
            positionForCollapsedMode()
        }
        if (!attachOverlayIfNeeded()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        startStateObservers(app)
        applyModeAppearance()

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (startedVoiceFromFloating) {
            startedVoiceFromFloating = false
            (applicationContext as? FriendPulseApp)?.container?.voiceController?.stopVoice(
                speakGoodbye = false
            )
        }
        unregisterSystemEventReceiver()
        islandMorphAnimator?.cancel()
        islandMorphAnimator = null
        bannerExpiryRunnable?.let { mainHandler.removeCallbacks(it) }
        bannerExpiryRunnable = null
        hideBubbleRunnable?.let { mainHandler.removeCallbacks(it) }
        hideBubbleRunnable = null
        transcriptJob?.cancel()
        serviceScope.cancel()
        removeOverlaySafely()
        super.onDestroy()
    }

    private fun startForegroundCompat(): Boolean {
        ensureChannel()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            NOTIF_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FloatingFriendService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            NOTIF_ID + 1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("FriendPulse AI Floating Assistant")
            .setContentText("Tap Dynamic Island or floating orb to chat, check news, or reply")
            .setContentIntent(contentPendingIntent)
            .addAction(0, "Stop", stopPendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIF_ID, notification)
            }
            true
        } catch (t: Throwable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && t is ForegroundServiceStartNotAllowedException) {
                Log.w(TAG, "Foreground service start not allowed on API 31+", t)
            } else if (t is SecurityException) {
                Log.w(TAG, "SecurityException starting foreground overlay service", t)
            } else {
                Log.e(TAG, "Unable to start foreground overlay service", t)
            }
            stopSelf()
            false
        }
    }

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Floating AI Assistant",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the FriendPulse Dynamic Island & floating assistant visible"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun initLayoutParams() {
        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }
        speechBubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        positionForCollapsedMode()
    }

    private fun positionForCollapsedMode() {
        val screenWidth = resources.displayMetrics.widthPixels
        if (isIslandMode) {
            val pillWidth = currentIslandWidthPx.takeIf { it > 0 }
                ?: dp(if (isIslandCompactActive) ISLAND_ACTIVE_WIDTH_DP else ISLAND_IDLE_WIDTH_DP)
            layoutParams.x = ((screenWidth - pillWidth) / 2).coerceAtLeast(dp(8))
            layoutParams.y = dp(6)
        } else {
            layoutParams.x = (screenWidth - dp(ORB_SIZE_DP + 16)).coerceAtLeast(dp(8))
            layoutParams.y = dp(180)
        }
    }

    private fun attachOverlayIfNeeded(): Boolean {
        if (overlayAttached) return true
        return try {
            windowManager.addView(rootFrame, layoutParams)
            overlayAttached = true
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to add overlay view", t)
            false
        }
    }

    private fun removeOverlaySafely() {
        hideSpeechBubbleImmediately()
        if (!overlayAttached) return
        try {
            hideKeyboard()
            windowManager.removeViewImmediate(rootFrame)
        } catch (_: Throwable) {
            // Safe if already removed
        } finally {
            overlayAttached = false
        }
    }

    private fun startStateObservers(app: FriendPulseApp) {
        if (observersStarted) return
        observersStarted = true

        val container = app.container
        serviceScope.launch {
            container.orchestrator.islandStatus.collectLatest { status ->
                currentStatusText = status.ifBlank { "Ready" }
                updateAgentAndStatusViews()
            }
        }
        serviceScope.launch {
            container.settingsStore.observeSettings().collectLatest { settings ->
                collapsedOrbView.setOrbVisualStyle(settings.orbVisualStyle)
                if (isIslandMode != settings.floatingIslandMode) {
                    isIslandMode = settings.floatingIslandMode
                    if (!hasUserDragged && !isExpanded) {
                        positionForCollapsedMode()
                    }
                    applyModeAppearance()
                }
            }
        }
        serviceScope.launch {
            container.repository.observeDataVersion().collectLatest {
                refreshAgentsAndTranscript(app)
            }
        }
        serviceScope.launch {
            container.voiceController.voiceState.collectLatest { state ->
                currentVoiceState = state
                updateAgentAndStatusViews()
                updateVoiceControls()
            }
        }
        serviceScope.launch {
            container.voiceController.continuousMode.collectLatest { active ->
                isContinuousVoiceActive = active
                if (!active) {
                    startedVoiceFromFloating = false
                }
                updateAgentAndStatusViews()
                updateVoiceControls()
            }
        }
        serviceScope.launch {
            container.voiceController.statusNote.collectLatest { note ->
                voiceStatusNote = note
                updateVoiceControls()
            }
        }
        serviceScope.launch {
            container.voiceController.currentSpokenText.collectLatest { spoken ->
                currentSpokenText = spoken
                updateSpeechBubble()
            }
        }
        serviceScope.launch {
            container.voiceController.lastHeardText.collectLatest { heard ->
                currentHeardText = heard
                updateSpeechBubble()
            }
        }
        serviceScope.launch {
            DynamicIslandState.mediaTrack.collectLatest { track ->
                currentMediaTrack = track
                updateAgentAndStatusViews()
                updateMusicMiniBar()
            }
        }
        serviceScope.launch {
            DynamicIslandState.activityBanner.collectLatest { banner ->
                currentBanner = banner
                updateAgentAndStatusViews()
            }
        }
    }

    private fun refreshAgentsAndTranscript(app: FriendPulseApp) {
        transcriptJob?.cancel()
        transcriptJob = serviceScope.launch {
            val (agents, entries) = withContext(Dispatchers.IO) {
                val allAgents = app.container.repository.getAllAgents()
                val enabled = allAgents.filter { it.enabled }.ifEmpty {
                    DatabaseHelper.builtInAgents()
                }
                val resolvedId = if (enabled.any { it.id == activeAgentId }) {
                    activeAgentId
                } else {
                    val defaultId = app.container.settingsStore.currentSettings().defaultAgentId
                    enabled.firstOrNull { it.id == defaultId }?.id ?: enabled.first().id
                }
                activeAgentId = resolvedId
                val chatHistory = app.container.repository.getFriendChatEntries(
                    sessionKey = friendSessionKey(resolvedId),
                    limit = 20
                )
                enabled to chatHistory
            }
            cachedAgents = agents
            updateAgentAndStatusViews()
            renderTranscript(entries)
        }
    }

    private fun activeAgent(): AiAgent {
        val list = cachedAgents.ifEmpty { DatabaseHelper.builtInAgents() }
        return list.firstOrNull { it.id == activeAgentId } ?: list.first()
    }

    private fun cycleActiveAgent() {
        val list = cachedAgents.ifEmpty { DatabaseHelper.builtInAgents() }
        if (list.isEmpty()) return
        val currentIdx = list.indexOfFirst { it.id == activeAgentId }
        val nextIdx = if (currentIdx < 0) 0 else (currentIdx + 1) % list.size
        activeAgentId = list[nextIdx].id
        val app = applicationContext as? FriendPulseApp ?: return
        refreshAgentsAndTranscript(app)
    }

    private fun updateAgentAndStatusViews() {
        val agent = activeAgent()
        pillEmojiView.text = agent.emoji

        val activeBanner = currentBanner?.takeIf { it.expiresAtMs > System.currentTimeMillis() }
        bannerExpiryRunnable?.let { mainHandler.removeCallbacks(it) }
        bannerExpiryRunnable = null
        if (activeBanner != null) {
            val remainingMs = (activeBanner.expiresAtMs - System.currentTimeMillis()).coerceAtLeast(120L)
            val expiryTask = Runnable {
                bannerExpiryRunnable = null
                updateAgentAndStatusViews()
            }
            bannerExpiryRunnable = expiryTask
            mainHandler.postDelayed(expiryTask, remainingMs)
        }

        val media = currentMediaTrack
        val isMediaPlaying = media?.isPlaying == true
        val isEventActive = currentVoiceState != VoiceState.IDLE ||
            activeBanner != null ||
            isMediaPlaying ||
            isContinuousVoiceActive

        val (pillText, dotColor) = when {
            currentVoiceState == VoiceState.LISTENING ->
                "🎙️ Listening..." to Color.parseColor("#EF4444")
            currentVoiceState == VoiceState.THINKING ->
                "🤔 Thinking..." to Color.parseColor("#F59E0B")
            currentVoiceState == VoiceState.SPEAKING ->
                "🔊 Speaking..." to Color.parseColor("#38BDF8")
            activeBanner != null ->
                "${activeBanner.emoji} ${activeBanner.text}" to activeBanner.accentColor
            media != null && isMediaPlaying -> {
                val trackSummary = if (media.artist.isNotEmpty()) {
                    "🎵 ${media.title} • ${media.artist}"
                } else {
                    "🎵 ${media.title}"
                }
                trackSummary to Color.parseColor("#1DB954")
            }
            isContinuousVoiceActive ->
                "🎙️ Voice Ready" to Color.parseColor("#10B981")
            else ->
                currentStatusText to Color.parseColor("#10B981")
        }

        pillStatusView.text = pillText
        pillDotView.background = roundedDrawable(fillColor = dotColor, cornerDp = 4f)
        morphIslandSize(targetActive = isEventActive, animate = overlayAttached)
        collapsedOrbView.setOrbState(
            voiceState = currentVoiceState,
            isMusicPlaying = isMediaPlaying,
            agentEmoji = agent.emoji
        )
        agentSwitcherButton.text = "${agent.emoji} ${agent.name} ▾"
        updateSpeechBubble()
    }

    private fun morphIslandSize(targetActive: Boolean, animate: Boolean) {
        val targetW = dp(if (targetActive) ISLAND_ACTIVE_WIDTH_DP else ISLAND_IDLE_WIDTH_DP)
        val targetH = dp(if (targetActive) ISLAND_ACTIVE_HEIGHT_DP else ISLAND_IDLE_HEIGHT_DP)
        val startW = currentIslandWidthPx.takeIf { it > 0 } ?: collapsedPillView.layoutParams.width.takeIf { it > 0 } ?: targetW
        val startH = currentIslandHeightPx.takeIf { it > 0 } ?: collapsedPillView.layoutParams.height.takeIf { it > 0 } ?: targetH

        isIslandCompactActive = targetActive
        pillStatusView.visibility = if (targetActive) View.VISIBLE else View.GONE
        collapsedPillView.gravity = if (targetActive) Gravity.CENTER_VERTICAL else Gravity.CENTER

        if (startW == targetW && startH == targetH) {
            currentIslandWidthPx = targetW
            currentIslandHeightPx = targetH
            return
        }

        islandMorphAnimator?.cancel()
        islandMorphAnimator = null

        if (!animate || !overlayAttached) {
            applyIslandDimensions(targetW, targetH)
            return
        }

        islandMorphAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                val w = (startW + (targetW - startW) * f).toInt()
                val h = (startH + (targetH - startH) * f).toInt()
                applyIslandDimensions(w, h)
            }
            start()
        }
    }

    private fun applyIslandDimensions(widthPx: Int, heightPx: Int) {
        currentIslandWidthPx = widthPx
        currentIslandHeightPx = heightPx
        val lp = collapsedPillView.layoutParams
        if (lp.width != widthPx || lp.height != heightPx) {
            lp.width = widthPx
            lp.height = heightPx
            collapsedPillView.layoutParams = lp
            collapsedPillView.requestLayout()
        }
        if (isIslandMode && !isExpanded && overlayAttached) {
            if (!hasUserDragged) {
                val screenWidth = resources.displayMetrics.widthPixels
                layoutParams.x = ((screenWidth - widthPx) / 2).coerceAtLeast(dp(8))
            }
            clampParamsToScreen()
            try {
                windowManager.updateViewLayout(rootFrame, layoutParams)
            } catch (_: Throwable) {
                // Safe no-op if detaching
            }
        }
    }

    private fun updateMusicMiniBar() {
        val track = currentMediaTrack
        if (track == null) {
            musicMiniBar.visibility = View.GONE
            return
        }
        musicMiniBar.visibility = View.VISIBLE
        musicTrackLabel.text = if (track.artist.isNotEmpty()) {
            "🎵 ${track.title} — ${track.artist}"
        } else {
            "🎵 ${track.title}"
        }
        musicPlayPauseBtn.text = if (track.isPlaying) "⏸️" else "▶️"
    }

    private fun updateSpeechBubble() {
        val bubbleText = when {
            isExpanded || !overlayAttached -> null
            currentVoiceState == VoiceState.SPEAKING && currentSpokenText.isNotBlank() ->
                currentSpokenText
            currentVoiceState == VoiceState.LISTENING ->
                if (currentHeardText.isNotBlank()) "🎙️ $currentHeardText" else "🎙️ Listening... speak now"
            currentVoiceState == VoiceState.THINKING ->
                "⚡ Thinking..."
            else -> null
        }

        if (bubbleText != null) {
            hideBubbleRunnable?.let { mainHandler.removeCallbacks(it) }
            hideBubbleRunnable = null
            speechBubbleView.text = bubbleText
            positionSpeechBubble()
            if (!speechBubbleAttached) {
                try {
                    windowManager.addView(speechBubbleFrame, speechBubbleParams)
                    speechBubbleAttached = true
                } catch (_: Throwable) {
                    // Ignore overlay attach errors if permission revoked
                }
            } else {
                try {
                    windowManager.updateViewLayout(speechBubbleFrame, speechBubbleParams)
                } catch (_: Throwable) {
                    // Ignore transient layout error
                }
            }
            return
        }

        if (speechBubbleAttached && hideBubbleRunnable == null) {
            val delayMs = if (isExpanded) 0L else 1_800L
            if (delayMs == 0L) {
                hideSpeechBubbleImmediately()
            } else {
                val runnable = Runnable {
                    hideBubbleRunnable = null
                    hideSpeechBubbleImmediately()
                }
                hideBubbleRunnable = runnable
                mainHandler.postDelayed(runnable, delayMs)
            }
        }
    }

    private fun positionSpeechBubble() {
        val metrics = resources.displayMetrics
        val bubbleWidth = dp(250)
        val anchorWidth = if (isIslandMode) {
            currentIslandWidthPx.takeIf { it > 0 } ?: dp(ISLAND_IDLE_WIDTH_DP)
        } else {
            dp(ORB_SIZE_DP)
        }
        val anchorHeight = if (isIslandMode) {
            currentIslandHeightPx.takeIf { it > 0 } ?: dp(ISLAND_IDLE_HEIGHT_DP)
        } else {
            dp(ORB_SIZE_DP)
        }
        val centeredX = layoutParams.x + (anchorWidth - bubbleWidth) / 2
        val maxX = (metrics.widthPixels - bubbleWidth - dp(8)).coerceAtLeast(dp(8))
        speechBubbleParams.x = centeredX.coerceIn(dp(8), maxX)

        speechBubbleFrame.measure(
            View.MeasureSpec.makeMeasureSpec(bubbleWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val bubbleHeight = speechBubbleFrame.measuredHeight.coerceAtLeast(dp(44))
        val belowY = layoutParams.y + anchorHeight + dp(8)
        speechBubbleParams.y = if (belowY + bubbleHeight < metrics.heightPixels - dp(8)) {
            belowY
        } else {
            (layoutParams.y - bubbleHeight - dp(8)).coerceAtLeast(dp(8))
        }
    }

    private fun hideSpeechBubbleImmediately() {
        hideBubbleRunnable?.let { mainHandler.removeCallbacks(it) }
        hideBubbleRunnable = null
        if (!speechBubbleAttached) return
        try {
            windowManager.removeViewImmediate(speechBubbleFrame)
        } catch (_: Throwable) {
            // Safe no-op
        } finally {
            speechBubbleAttached = false
        }
    }

    private fun registerSystemEventReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_HEADSET_PLUG)
        }
        try {
            ContextCompat.registerReceiver(
                this,
                systemEventReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            receiverRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to register system event receiver", t)
        }
    }

    private fun unregisterSystemEventReceiver() {
        if (!receiverRegistered) return
        try {
            unregisterReceiver(systemEventReceiver)
        } catch (_: Throwable) {
            // Safe no-op
        } finally {
            receiverRegistered = false
        }
    }

    private fun updateVoiceControls() {
        val voiceRunning = isContinuousVoiceActive || currentVoiceState != VoiceState.IDLE
        if (voiceRunning) {
            voiceButton.text = "⏹️"
            voiceButton.background = roundedDrawable(
                fillColor = Color.parseColor("#DC2626"),
                cornerDp = 12f
            )
        } else {
            voiceButton.text = "🎙️"
            voiceButton.background = roundedDrawable(
                fillColor = Color.parseColor("#1E293B"),
                strokeColor = Color.parseColor("#334155"),
                strokeDp = 1f,
                cornerDp = 12f
            )
        }

        if (isSending) {
            thinkingRow.text = "Thinking..."
            thinkingRow.visibility = View.VISIBLE
            return
        }

        val bannerText = when (currentVoiceState) {
            VoiceState.LISTENING -> "🎙️ Listening... (say 'stop' to end)"
            VoiceState.THINKING -> "🤔 Thinking..."
            VoiceState.SPEAKING -> "🔊 Speaking..."
            VoiceState.IDLE -> voiceStatusNote?.takeIf { it.isNotBlank() }
        }
        if (bannerText != null) {
            thinkingRow.text = bannerText
            thinkingRow.visibility = View.VISIBLE
        } else {
            thinkingRow.visibility = View.GONE
        }
    }

    private fun toggleFloatingVoice() {
        val app = applicationContext as? FriendPulseApp ?: return
        val voiceController = app.container.voiceController
        if (voiceController.continuousMode.value || voiceController.voiceState.value != VoiceState.IDLE) {
            startedVoiceFromFloating = false
            voiceController.stopVoice(speakGoodbye = false)
            return
        }
        if (!voiceController.hasRecordAudioPermission()) {
            val msg = "Grant Mic permission in FriendPulse AI"
            voiceStatusNote = msg
            updateVoiceControls()
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            return
        }
        hideKeyboard()
        collapseToIcon()
        startedVoiceFromFloating = true
        voiceController.startContinuousVoice(spokenCallMode = true) { spokenText ->
            val aiEntry = app.container.orchestrator.sendFriendChatMessage(
                sessionKey = friendSessionKey(activeAgentId),
                agentId = activeAgentId,
                userText = spokenText,
                referencedThreadId = null,
                context = applicationContext,
                spokenCallMode = true
            )
            aiEntry.text
        }
    }

    private fun collapseToIcon() {
        collapsePanel()
    }

    private fun launchFullScreenCall() {
        collapsePanel()
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_START_LIVE_CALL, true)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
        }
        startActivity(intent)
    }

    private fun applyModeAppearance() {
        if (!isExpanded) {
            expandedCardView.visibility = View.GONE
            if (isIslandMode) {
                collapsedPillView.visibility = View.VISIBLE
                collapsedOrbView.visibility = View.GONE
            } else {
                collapsedPillView.visibility = View.GONE
                collapsedOrbView.visibility = View.VISIBLE
            }
            layoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        } else {
            collapsedPillView.visibility = View.GONE
            collapsedOrbView.visibility = View.GONE
            expandedCardView.visibility = View.VISIBLE
            layoutParams.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        }
        clampParamsToScreen()
        if (overlayAttached) {
            try {
                windowManager.updateViewLayout(rootFrame, layoutParams)
            } catch (_: Throwable) {
                // Safe no-op if detaching
            }
        }
    }

    private fun expandPanel() {
        if (isExpanded) return
        hideSpeechBubbleImmediately()
        isExpanded = true
        val screenWidth = resources.displayMetrics.widthPixels
        if (layoutParams.x + dp(EXPANDED_WIDTH_DP) > screenWidth - dp(8)) {
            layoutParams.x = ((screenWidth - dp(EXPANDED_WIDTH_DP)) / 2).coerceAtLeast(dp(8))
        }
        applyModeAppearance()
        (applicationContext as? FriendPulseApp)?.let { refreshAgentsAndTranscript(it) }
    }

    private fun collapsePanel() {
        if (!isExpanded) return
        hideKeyboard()
        isExpanded = false
        if (!hasUserDragged) {
            positionForCollapsedMode()
        }
        applyModeAppearance()
    }

    private fun closeOverlayService() {
        val app = applicationContext as? FriendPulseApp
        startedVoiceFromFloating = false
        app?.container?.voiceController?.stopVoice(speakGoodbye = false)
        app?.container?.settingsStore?.updateSettings {
            it.copy(floatingOverlayEnabled = false)
        }
        removeOverlaySafely()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun clampParamsToScreen() {
        val metrics = resources.displayMetrics
        val approxWidth = when {
            isExpanded -> dp(EXPANDED_WIDTH_DP)
            isIslandMode -> currentIslandWidthPx.takeIf { it > 0 }
                ?: dp(if (isIslandCompactActive) ISLAND_ACTIVE_WIDTH_DP else ISLAND_IDLE_WIDTH_DP)
            else -> dp(ORB_SIZE_DP)
        }
        val approxHeight = if (isExpanded) dp(340) else dp(52)
        val maxX = (metrics.widthPixels - approxWidth).coerceAtLeast(0)
        val maxY = (metrics.heightPixels - approxHeight).coerceAtLeast(0)
        layoutParams.x = layoutParams.x.coerceIn(0, maxX)
        layoutParams.y = layoutParams.y.coerceIn(0, maxY)
    }

    private fun sendFloatingMessage(rawText: String) {
        val cleanText = rawText.trim()
        if (cleanText.isEmpty() || isSending) return
        val app = applicationContext as? FriendPulseApp ?: return

        isSending = true
        updateVoiceControls()
        sendButton.isEnabled = false
        sendButton.alpha = 0.55f

        serviceScope.launch {
            try {
                val aiEntry = withContext(Dispatchers.IO) {
                    app.container.orchestrator.sendFriendChatMessage(
                        sessionKey = friendSessionKey(activeAgentId),
                        agentId = activeAgentId,
                        userText = cleanText,
                        referencedThreadId = null,
                        context = applicationContext
                    )
                }
                val settings = app.container.settingsStore.currentSettings()
                if (settings.voiceAutoSpeakTextReplies && !app.container.voiceController.continuousMode.value) {
                    app.container.voiceController.speakText(aiEntry.text)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Floating chat send failed", t)
            } finally {
                isSending = false
                updateVoiceControls()
                sendButton.isEnabled = true
                sendButton.alpha = 1f
                refreshAgentsAndTranscript(app)
            }
        }
    }

    private fun renderTranscript(entries: List<FriendChatEntry>) {
        transcriptContainer.removeAllViews()
        if (entries.isEmpty()) {
            val emptyHint = TextView(this).apply {
                text = "Tap News or Report above, or type:\n\"Reply to Maya: on my way\""
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(4), dp(8), dp(4), dp(8))
            }
            transcriptContainer.addView(emptyHint)
            return
        }

        for (entry in entries) {
            val rowWrapper = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = if (entry.isUser) Gravity.END else Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(6)
                }
            }

            val bubble = TextView(this).apply {
                text = entry.text
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(if (entry.isUser) Color.WHITE else Color.parseColor("#F1F5F9"))
                background = roundedDrawable(
                    fillColor = if (entry.isUser) Color.parseColor("#4F46E5") else Color.parseColor("#1E293B"),
                    cornerDp = 12f
                )
                setPadding(dp(10), dp(7), dp(10), dp(7))
                maxWidth = dp(248)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            rowWrapper.addView(bubble)
            transcriptContainer.addView(rowWrapper)
        }

        transcriptScroll.post {
            transcriptScroll.fullScroll(View.FOCUS_DOWN)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildOverlayViews() {
        rootFrame = object : FrameLayout(this) {
            override fun onTouchEvent(event: MotionEvent?): Boolean {
                if (isExpanded && event?.action == MotionEvent.ACTION_OUTSIDE) {
                    collapsePanel()
                    return true
                }
                return super.onTouchEvent(event)
            }

            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (isExpanded &&
                    event.keyCode == KeyEvent.KEYCODE_BACK &&
                    event.action == KeyEvent.ACTION_UP
                ) {
                    collapsePanel()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isFocusableInTouchMode = true
        }

        // 1. Collapsed iPhone-style Morphing Dynamic Island Pill
        currentIslandWidthPx = dp(ISLAND_IDLE_WIDTH_DP)
        currentIslandHeightPx = dp(ISLAND_IDLE_HEIGHT_DP)
        collapsedPillView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumWidth = 0
            minimumHeight = 0
            background = roundedDrawable(
                fillColor = Color.parseColor("#000000"),
                strokeColor = Color.parseColor("#26FFFFFF"),
                strokeDp = 1f,
                cornerDp = 21f
            )
            elevation = dp(8).toFloat()
            setPadding(dp(12), dp(4), dp(12), dp(4))
            layoutParams = FrameLayout.LayoutParams(
                currentIslandWidthPx,
                currentIslandHeightPx
            )
        }

        pillDotView = View(this).apply {
            background = roundedDrawable(
                fillColor = Color.parseColor("#10B981"),
                cornerDp = 4f
            )
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                marginEnd = dp(7)
            }
        }

        pillEmojiView = TextView(this).apply {
            text = "😊"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(6)
            }
        }

        pillStatusView = TextView(this).apply {
            text = currentStatusText
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        collapsedPillView.addView(pillDotView)
        collapsedPillView.addView(pillEmojiView)
        collapsedPillView.addView(pillStatusView)
        attachDragAndTapListener(
            target = collapsedPillView,
            onTap = { expandPanel() },
            onLongPress = { toggleFloatingVoice() }
        )

        // 2. Collapsed Cute Glassy Orb
        collapsedOrbView = CuteOrbView(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(ORB_SIZE_DP), dp(ORB_SIZE_DP))
        }
        attachDragAndTapListener(
            target = collapsedOrbView,
            onTap = { expandPanel() },
            onLongPress = { toggleFloatingVoice() }
        )

        // 2b. Floating Glassy Speech Bubble Caption
        speechBubbleFrame = FrameLayout(this)
        speechBubbleView = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxWidth = dp(250)
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            background = roundedDrawable(
                fillColor = 0xCC11162B.toInt(),
                strokeColor = 0x66FFFFFF,
                strokeDp = 1f,
                cornerDp = 18f
            )
            elevation = dp(10).toFloat()
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { hideSpeechBubbleImmediately() }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        speechBubbleFrame.addView(speechBubbleView)

        // 3. Expanded Compact Floating Friend Popup
        expandedCardView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(
                fillColor = Color.parseColor("#0F172A"),
                strokeColor = Color.parseColor("#334155"),
                strokeDp = 1.2f,
                cornerDp = 20f
            )
            elevation = dp(12).toFloat()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                dp(EXPANDED_WIDTH_DP),
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Header row (agent switcher + collapse + close)
        headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        agentSwitcherButton = TextView(this).apply {
            text = "😊 Buddy ▾"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(typeface, Typeface.BOLD)
            background = roundedDrawable(
                fillColor = Color.parseColor("#1E293B"),
                cornerDp = 12f
            )
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener { cycleActiveAgent() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val callButton = TextView(this).apply {
            text = "📞 Call"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            background = roundedDrawable(
                fillColor = Color.parseColor("#059669"),
                cornerDp = 12f
            )
            setPadding(dp(9), dp(5), dp(9), dp(5))
            setOnClickListener { launchFullScreenCall() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(6)
            }
        }

        val headerSpacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        val collapseButton = TextView(this).apply {
            text = "—"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = roundedDrawable(
                fillColor = Color.parseColor("#1E293B"),
                cornerDp = 10f
            )
            setPadding(dp(9), dp(4), dp(9), dp(4))
            setOnClickListener { collapsePanel() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(6)
            }
        }

        val closeButton = TextView(this).apply {
            text = "×"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = roundedDrawable(
                fillColor = Color.parseColor("#3B1822"),
                cornerDp = 10f
            )
            setPadding(dp(9), dp(3), dp(9), dp(3))
            setOnClickListener { closeOverlayService() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        headerRow.addView(agentSwitcherButton)
        headerRow.addView(callButton)
        headerRow.addView(headerSpacer)
        headerRow.addView(collapseButton)
        headerRow.addView(closeButton)
        attachDragAndTapListener(headerRow, onTap = null)

        // Quick Action Chips Row
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        quickRow.addView(createQuickChip("📰 News") {
            sendFloatingMessage("Latest news")
        })
        quickRow.addView(createQuickChip("📊 Report") {
            sendFloatingMessage("Give me my AI reply report")
        })
        quickRow.addView(createQuickChip("💬 How to Reply", isLast = true) {
            inputField.setText("Reply to ")
            inputField.setSelection(inputField.text.length)
            focusInputAndShowKeyboard()
        })

        // Glassy Music Mini-Bar (visible when Spotify / music track is active)
        musicMiniBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            background = roundedDrawable(
                fillColor = Color.parseColor("#16221C"),
                strokeColor = 0x551DB954,
                strokeDp = 1f,
                cornerDp = 12f
            )
            setPadding(dp(10), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        musicTrackLabel = TextView(this).apply {
            setTextColor(Color.parseColor("#DCFCE7"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setOnClickListener {
                val pkg = currentMediaTrack?.packageName ?: return@setOnClickListener
                val launchIntent = packageManager.getLaunchIntentForPackage(pkg)?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (launchIntent != null) {
                    runCatching { startActivity(launchIntent) }
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                marginEnd = dp(6)
            }
        }

        val musicPrevBtn = createMediaControlButton("⏮️") {
            DynamicIslandState.triggerPrev(this)
        }
        musicPlayPauseBtn = createMediaControlButton("⏯️") {
            DynamicIslandState.triggerPlayPause(this)
        }
        val musicNextBtn = createMediaControlButton("⏭️", isLast = true) {
            DynamicIslandState.triggerNext(this)
        }

        musicMiniBar.addView(musicTrackLabel)
        musicMiniBar.addView(musicPrevBtn)
        musicMiniBar.addView(musicPlayPauseBtn)
        musicMiniBar.addView(musicNextBtn)

        // Transcript ScrollView
        transcriptContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        transcriptScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            background = roundedDrawable(
                fillColor = Color.parseColor("#0B1120"),
                cornerDp = 12f
            )
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(180)
            ).apply {
                bottomMargin = dp(6)
            }
            addView(transcriptContainer)
        }

        thinkingRow = TextView(this).apply {
            text = "Thinking..."
            setTextColor(Color.parseColor("#93C5FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(4)
            }
        }

        // Input bar
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        inputField = EditText(this).apply {
            hint = "Ask or \"Reply to Name: msg\"..."
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 3
            imeOptions = EditorInfo.IME_ACTION_SEND
            isFocusable = true
            isFocusableInTouchMode = true
            background = roundedDrawable(
                fillColor = Color.parseColor("#1E293B"),
                strokeColor = Color.parseColor("#334155"),
                strokeDp = 1f,
                cornerDp = 12f
            )
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setOnClickListener { focusInputAndShowKeyboard() }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    val txt = text.toString()
                    setText("")
                    sendFloatingMessage(txt)
                    true
                } else {
                    false
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                marginEnd = dp(6)
            }
        }

        voiceButton = TextView(this).apply {
            text = "🎙️"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            background = roundedDrawable(
                fillColor = Color.parseColor("#1E293B"),
                strokeColor = Color.parseColor("#334155"),
                strokeDp = 1f,
                cornerDp = 12f
            )
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setOnClickListener { toggleFloatingVoice() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(6)
            }
        }

        sendButton = TextView(this).apply {
            text = "Send"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = roundedDrawable(
                fillColor = Color.parseColor("#4F46E5"),
                cornerDp = 12f
            )
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener {
                val txt = inputField.text.toString()
                inputField.setText("")
                sendFloatingMessage(txt)
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        inputRow.addView(inputField)
        inputRow.addView(voiceButton)
        inputRow.addView(sendButton)

        expandedCardView.addView(headerRow)
        expandedCardView.addView(quickRow)
        expandedCardView.addView(musicMiniBar)
        expandedCardView.addView(transcriptScroll)
        expandedCardView.addView(thinkingRow)
        expandedCardView.addView(inputRow)

        rootFrame.addView(collapsedPillView)
        rootFrame.addView(collapsedOrbView)
        rootFrame.addView(expandedCardView)
    }

    private fun createMediaControlButton(
        label: String,
        isLast: Boolean = false,
        onClick: () -> Unit
    ): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        gravity = Gravity.CENTER
        background = roundedDrawable(
            fillColor = Color.parseColor("#1E3A2A"),
            cornerDp = 8f
        )
        setPadding(dp(7), dp(4), dp(7), dp(4))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            if (!isLast) marginEnd = dp(4)
        }
    }

    private fun createQuickChip(
        label: String,
        isLast: Boolean = false,
        onClick: () -> Unit
    ): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.parseColor("#E2E8F0"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        background = roundedDrawable(
            fillColor = Color.parseColor("#1E293B"),
            strokeColor = Color.parseColor("#334155"),
            strokeDp = 1f,
            cornerDp = 10f
        )
        setPadding(dp(8), dp(5), dp(8), dp(5))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        ).apply {
            if (!isLast) marginEnd = dp(6)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragAndTapListener(
        target: View,
        onTap: (() -> Unit)?,
        onLongPress: (() -> Unit)? = null
    ) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val longPressTimeoutMs = ViewConfiguration.getLongPressTimeout().toLong()
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false
        var longPressTriggered = false
        var longPressRunnable: Runnable? = null

        fun cancelLongPress() {
            longPressRunnable?.let { mainHandler.removeCallbacks(it) }
            longPressRunnable = null
        }

        target.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams.x
                    initialY = layoutParams.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    longPressTriggered = false
                    cancelLongPress()
                    if (onLongPress != null) {
                        val runnable = Runnable {
                            longPressRunnable = null
                            if (!moved) {
                                longPressTriggered = true
                                target.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                onLongPress.invoke()
                            }
                        }
                        longPressRunnable = runnable
                        mainHandler.postDelayed(runnable, longPressTimeoutMs)
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        moved = true
                        hasUserDragged = true
                        cancelLongPress()
                    }
                    if (moved && overlayAttached) {
                        layoutParams.x = initialX + dx
                        layoutParams.y = initialY + dy
                        clampParamsToScreen()
                        try {
                            windowManager.updateViewLayout(rootFrame, layoutParams)
                            if (speechBubbleAttached) {
                                positionSpeechBubble()
                                windowManager.updateViewLayout(speechBubbleFrame, speechBubbleParams)
                            }
                        } catch (_: Throwable) {
                            // Ignore transient window update error
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    cancelLongPress()
                    if (!moved && !longPressTriggered) {
                        onTap?.invoke()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    cancelLongPress()
                    false
                }
                else -> false
            }
        }
    }

    private fun focusInputAndShowKeyboard() {
        inputField.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(inputField, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(inputField.windowToken, 0)
    }

    private fun roundedDrawable(
        fillColor: Int,
        strokeColor: Int? = null,
        strokeDp: Float = 0f,
        cornerDp: Float = 12f
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fillColor)
        cornerRadius = dpFloat(cornerDp)
        if (strokeColor != null && strokeDp > 0f) {
            setStroke(dpFloat(strokeDp).toInt().coerceAtLeast(1), strokeColor)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()

    private fun dpFloat(value: Float): Float =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            resources.displayMetrics
        )

    private fun friendSessionKey(agentId: String): String =
        "friend_session_${agentId.ifBlank { "agent_buddy" }}"

    companion object {
        private const val TAG = "FloatingFriendService"
        private const val CHANNEL_ID = "friendpulse_floating_assistant"
        private const val NOTIF_ID = 4201

        private const val ISLAND_IDLE_WIDTH_DP = 114
        private const val ISLAND_IDLE_HEIGHT_DP = 30
        private const val ISLAND_ACTIVE_WIDTH_DP = 268
        private const val ISLAND_ACTIVE_HEIGHT_DP = 42
        private const val ORB_SIZE_DP = 60
        private const val EXPANDED_WIDTH_DP = 310

        const val ACTION_START = "com.friendpulse.ai.action.FLOATING_START"
        const val ACTION_STOP = "com.friendpulse.ai.action.FLOATING_STOP"
        const val ACTION_REFRESH_MODE = "com.friendpulse.ai.action.FLOATING_REFRESH"
        const val EXTRA_START_LIVE_CALL = "extra_start_live_call"
    }
}
