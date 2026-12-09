package com.friendpulse.ai.data

import android.content.Context
import android.content.SharedPreferences
import com.friendpulse.ai.model.AiProviderType
import com.friendpulse.ai.model.AppSettings
import com.friendpulse.ai.model.EmojiLevel
import com.friendpulse.ai.model.OrbVisualStyle
import com.friendpulse.ai.model.QuickStatusMode
import com.friendpulse.ai.model.ReplyLanguageMode
import com.friendpulse.ai.model.ReplyLength
import com.friendpulse.ai.model.ReplyStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * SharedPreferences-backed store for app configuration and per-thread auto-reply cooldowns.
 */
class SettingsStore(context: Context) {

    private val appContext: Context = context.applicationContext ?: context
    private val settingsPrefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
    private val cooldownPrefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_COOLDOWNS, Context.MODE_PRIVATE)

    private val settingsLock = Any()
    private val cooldownTimestamps = ConcurrentHashMap<String, Long>()
    private val _settings: MutableStateFlow<AppSettings>

    init {
        loadCooldownsFromPrefs()
        _settings = MutableStateFlow(readSettingsFromPrefs())
    }

    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun observeSettings(): StateFlow<AppSettings> = settings

    fun currentSettings(): AppSettings = _settings.value

    fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings {
        val updated = synchronized(settingsLock) {
            val current = _settings.value
            val next = sanitizeSettings(transform(current))
            writeSettingsToPrefs(next)
            _settings.value = next
            next
        }
        return updated
    }

    fun resetSettings(): AppSettings = updateSettings { AppSettings() }

    fun getLastReplyTimestamp(threadId: String): Long = cooldownTimestamps[threadId] ?: 0L

    fun recordReplyTimestamp(threadId: String, timestampMs: Long = System.currentTimeMillis()) {
        if (threadId.isBlank()) return
        cooldownTimestamps[threadId] = timestampMs
        cooldownPrefs.edit().putLong(threadId, timestampMs).apply()
    }

    fun isCooldownActive(
        threadId: String,
        cooldownSeconds: Int = _settings.value.cooldownSeconds,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean = remainingCooldownSeconds(threadId, cooldownSeconds, nowMs) > 0L

    fun remainingCooldownSeconds(
        threadId: String,
        cooldownSeconds: Int = _settings.value.cooldownSeconds,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        if (cooldownSeconds <= 0) return 0L
        val lastReplyMs = cooldownTimestamps[threadId] ?: return 0L
        val elapsedMs = nowMs - lastReplyMs
        if (elapsedMs < 0L) return 0L
        val remainingMs = (cooldownSeconds * 1000L) - elapsedMs
        return if (remainingMs <= 0L) 0L else (remainingMs + 999L) / 1000L
    }

    fun clearCooldown(threadId: String) {
        cooldownTimestamps.remove(threadId)
        cooldownPrefs.edit().remove(threadId).apply()
    }

    fun getAllCooldownTimestamps(): Map<String, Long> = cooldownTimestamps.toMap()

    private fun loadCooldownsFromPrefs() {
        val cutoffMs = System.currentTimeMillis() - COOLDOWN_RETENTION_MS
        val staleKeys = mutableListOf<String>()
        for ((key, rawValue) in cooldownPrefs.all) {
            val timestamp = (rawValue as? Number)?.toLong()
            if (timestamp != null && timestamp >= cutoffMs) {
                cooldownTimestamps[key] = timestamp
            } else {
                staleKeys.add(key)
            }
        }
        if (staleKeys.isNotEmpty()) {
            val editor = cooldownPrefs.edit()
            staleKeys.forEach { editor.remove(it) }
            editor.apply()
        }
    }

    private fun readSettingsFromPrefs(): AppSettings {
        val defaults = AppSettings()
        return sanitizeSettings(
            AppSettings(
                masterAutoReplyEnabled = settingsPrefs.getBoolean(
                    KEY_MASTER_AUTO_REPLY,
                    defaults.masterAutoReplyEnabled
                ),
                autoSendGlobal = settingsPrefs.getBoolean(
                    KEY_AUTO_SEND_GLOBAL,
                    defaults.autoSendGlobal
                ),
                providerType = AiProviderType.fromName(
                    settingsPrefs.getString(KEY_PROVIDER_TYPE, defaults.providerType.name),
                    defaults.providerType
                ),
                apiKey = settingsPrefs.getString(KEY_API_KEY, defaults.apiKey).orEmpty(),
                customBaseUrl = settingsPrefs.getString(KEY_CUSTOM_BASE_URL, defaults.customBaseUrl)
                    .orEmpty(),
                modelName = settingsPrefs.getString(KEY_MODEL_NAME, defaults.modelName).orEmpty(),
                defaultStyle = ReplyStyle.fromName(
                    settingsPrefs.getString(KEY_DEFAULT_STYLE, defaults.defaultStyle.name),
                    defaults.defaultStyle
                ),
                defaultAgentId = settingsPrefs.getString(KEY_DEFAULT_AGENT_ID, defaults.defaultAgentId)
                    ?.ifBlank { defaults.defaultAgentId }
                    ?: defaults.defaultAgentId,
                userDisplayName = settingsPrefs.getString(
                    KEY_USER_DISPLAY_NAME,
                    defaults.userDisplayName
                ) ?: defaults.userDisplayName,
                userPersonaNotes = settingsPrefs.getString(
                    KEY_USER_PERSONA_NOTES,
                    defaults.userPersonaNotes
                ).orEmpty(),
                cooldownSeconds = settingsPrefs.getInt(
                    KEY_COOLDOWN_SECONDS,
                    defaults.cooldownSeconds
                ),
                ignoreGroupChats = settingsPrefs.getBoolean(
                    KEY_IGNORE_GROUP_CHATS,
                    defaults.ignoreGroupChats
                ),
                quietHoursEnabled = settingsPrefs.getBoolean(
                    KEY_QUIET_HOURS_ENABLED,
                    defaults.quietHoursEnabled
                ),
                quietStartHour = settingsPrefs.getInt(KEY_QUIET_START_HOUR, defaults.quietStartHour),
                quietEndHour = settingsPrefs.getInt(KEY_QUIET_END_HOUR, defaults.quietEndHour),
                replyLanguageMode = ReplyLanguageMode.fromName(
                    settingsPrefs.getString(
                        KEY_REPLY_LANGUAGE_MODE,
                        defaults.replyLanguageMode.name
                    ),
                    defaults.replyLanguageMode
                ),
                floatingOverlayEnabled = settingsPrefs.getBoolean(
                    KEY_FLOATING_OVERLAY_ENABLED,
                    defaults.floatingOverlayEnabled
                ),
                floatingIslandMode = settingsPrefs.getBoolean(
                    KEY_FLOATING_ISLAND_MODE,
                    defaults.floatingIslandMode
                ),
                voiceAutoSpeakTextReplies = settingsPrefs.getBoolean(
                    KEY_VOICE_AUTO_SPEAK,
                    defaults.voiceAutoSpeakTextReplies
                ),
                voiceLanguageTag = settingsPrefs.getString(
                    KEY_VOICE_LANGUAGE_TAG,
                    defaults.voiceLanguageTag
                )?.ifBlank { defaults.voiceLanguageTag } ?: defaults.voiceLanguageTag,
                elevenLabsEnabled = settingsPrefs.getBoolean(
                    KEY_ELEVEN_LABS_ENABLED,
                    defaults.elevenLabsEnabled
                ),
                elevenLabsApiKey = settingsPrefs.getString(
                    KEY_ELEVEN_LABS_API_KEY,
                    defaults.elevenLabsApiKey
                ).orEmpty(),
                elevenLabsVoiceId = settingsPrefs.getString(
                    KEY_ELEVEN_LABS_VOICE_ID,
                    defaults.elevenLabsVoiceId
                )?.ifBlank { defaults.elevenLabsVoiceId } ?: defaults.elevenLabsVoiceId,
                elevenLabsModelId = settingsPrefs.getString(
                    KEY_ELEVEN_LABS_MODEL_ID,
                    defaults.elevenLabsModelId
                )?.ifBlank { defaults.elevenLabsModelId } ?: defaults.elevenLabsModelId,
                vipOnlyMode = settingsPrefs.getBoolean(
                    KEY_VIP_ONLY_MODE,
                    defaults.vipOnlyMode
                ),
                blockedContactsCsv = settingsPrefs.getString(
                    KEY_BLOCKED_CONTACTS_CSV,
                    defaults.blockedContactsCsv
                ).orEmpty(),
                otpShieldEnabled = settingsPrefs.getBoolean(
                    KEY_OTP_SHIELD_ENABLED,
                    defaults.otpShieldEnabled
                ),
                batchDelaySeconds = settingsPrefs.getInt(
                    KEY_BATCH_DELAY_SECONDS,
                    defaults.batchDelaySeconds
                ),
                quickStatusMode = QuickStatusMode.fromName(
                    settingsPrefs.getString(
                        KEY_QUICK_STATUS_MODE,
                        defaults.quickStatusMode.name
                    ),
                    defaults.quickStatusMode
                ),
                quickStatusExpiresAtMs = settingsPrefs.getLong(
                    KEY_QUICK_STATUS_EXPIRES_AT_MS,
                    defaults.quickStatusExpiresAtMs
                ),
                replyLength = ReplyLength.fromName(
                    settingsPrefs.getString(
                        KEY_REPLY_LENGTH,
                        defaults.replyLength.name
                    ),
                    defaults.replyLength
                ),
                emojiLevel = EmojiLevel.fromName(
                    settingsPrefs.getString(
                        KEY_EMOJI_LEVEL,
                        defaults.emojiLevel.name
                    ),
                    defaults.emojiLevel
                ),
                orbVisualStyle = OrbVisualStyle.fromName(
                    settingsPrefs.getString(
                        KEY_ORB_VISUAL_STYLE,
                        defaults.orbVisualStyle.name
                    ),
                    defaults.orbVisualStyle
                )
            )
        )
    }

    private fun writeSettingsToPrefs(settings: AppSettings) {
        settingsPrefs.edit()
            .putBoolean(KEY_MASTER_AUTO_REPLY, settings.masterAutoReplyEnabled)
            .putBoolean(KEY_AUTO_SEND_GLOBAL, settings.autoSendGlobal)
            .putString(KEY_PROVIDER_TYPE, settings.providerType.name)
            .putString(KEY_API_KEY, settings.apiKey)
            .putString(KEY_CUSTOM_BASE_URL, settings.customBaseUrl)
            .putString(KEY_MODEL_NAME, settings.modelName)
            .putString(KEY_DEFAULT_STYLE, settings.defaultStyle.name)
            .putString(KEY_DEFAULT_AGENT_ID, settings.defaultAgentId)
            .putString(KEY_USER_DISPLAY_NAME, settings.userDisplayName)
            .putString(KEY_USER_PERSONA_NOTES, settings.userPersonaNotes)
            .putInt(KEY_COOLDOWN_SECONDS, settings.cooldownSeconds)
            .putBoolean(KEY_IGNORE_GROUP_CHATS, settings.ignoreGroupChats)
            .putBoolean(KEY_QUIET_HOURS_ENABLED, settings.quietHoursEnabled)
            .putInt(KEY_QUIET_START_HOUR, settings.quietStartHour)
            .putInt(KEY_QUIET_END_HOUR, settings.quietEndHour)
            .putString(KEY_REPLY_LANGUAGE_MODE, settings.replyLanguageMode.name)
            .putBoolean(KEY_FLOATING_OVERLAY_ENABLED, settings.floatingOverlayEnabled)
            .putBoolean(KEY_FLOATING_ISLAND_MODE, settings.floatingIslandMode)
            .putBoolean(KEY_VOICE_AUTO_SPEAK, settings.voiceAutoSpeakTextReplies)
            .putString(KEY_VOICE_LANGUAGE_TAG, settings.voiceLanguageTag)
            .putBoolean(KEY_ELEVEN_LABS_ENABLED, settings.elevenLabsEnabled)
            .putString(KEY_ELEVEN_LABS_API_KEY, settings.elevenLabsApiKey)
            .putString(KEY_ELEVEN_LABS_VOICE_ID, settings.elevenLabsVoiceId)
            .putString(KEY_ELEVEN_LABS_MODEL_ID, settings.elevenLabsModelId)
            .putBoolean(KEY_VIP_ONLY_MODE, settings.vipOnlyMode)
            .putString(KEY_BLOCKED_CONTACTS_CSV, settings.blockedContactsCsv)
            .putBoolean(KEY_OTP_SHIELD_ENABLED, settings.otpShieldEnabled)
            .putInt(KEY_BATCH_DELAY_SECONDS, settings.batchDelaySeconds)
            .putString(KEY_QUICK_STATUS_MODE, settings.quickStatusMode.name)
            .putLong(KEY_QUICK_STATUS_EXPIRES_AT_MS, settings.quickStatusExpiresAtMs)
            .putString(KEY_REPLY_LENGTH, settings.replyLength.name)
            .putString(KEY_EMOJI_LEVEL, settings.emojiLevel.name)
            .putString(KEY_ORB_VISUAL_STYLE, settings.orbVisualStyle.name)
            .apply()
    }

    private fun sanitizeSettings(settings: AppSettings): AppSettings = settings.copy(
        defaultAgentId = settings.defaultAgentId.ifBlank { "agent_buddy" },
        cooldownSeconds = settings.cooldownSeconds.coerceAtLeast(0),
        quietStartHour = settings.quietStartHour.coerceIn(0, 23),
        quietEndHour = settings.quietEndHour.coerceIn(0, 23),
        voiceLanguageTag = settings.voiceLanguageTag.ifBlank { "en-IN" },
        batchDelaySeconds = settings.batchDelaySeconds.coerceIn(0, 30),
        quickStatusExpiresAtMs = settings.quickStatusExpiresAtMs.coerceAtLeast(0L)
    )

    companion object {
        private const val PREFS_SETTINGS = "friendpulse_settings"
        private const val PREFS_COOLDOWNS = "friendpulse_cooldowns"
        private const val COOLDOWN_RETENTION_MS = 7L * 24L * 60L * 60L * 1000L

        private const val KEY_MASTER_AUTO_REPLY = "master_auto_reply_enabled"
        private const val KEY_AUTO_SEND_GLOBAL = "auto_send_global"
        private const val KEY_PROVIDER_TYPE = "provider_type"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_CUSTOM_BASE_URL = "custom_base_url"
        private const val KEY_MODEL_NAME = "model_name"
        private const val KEY_DEFAULT_STYLE = "default_style"
        private const val KEY_DEFAULT_AGENT_ID = "default_agent_id"
        private const val KEY_USER_DISPLAY_NAME = "user_display_name"
        private const val KEY_USER_PERSONA_NOTES = "user_persona_notes"
        private const val KEY_COOLDOWN_SECONDS = "cooldown_seconds"
        private const val KEY_IGNORE_GROUP_CHATS = "ignore_group_chats"
        private const val KEY_QUIET_HOURS_ENABLED = "quiet_hours_enabled"
        private const val KEY_QUIET_START_HOUR = "quiet_start_hour"
        private const val KEY_QUIET_END_HOUR = "quiet_end_hour"
        private const val KEY_REPLY_LANGUAGE_MODE = "reply_language_mode"
        private const val KEY_FLOATING_OVERLAY_ENABLED = "floating_overlay_enabled"
        private const val KEY_FLOATING_ISLAND_MODE = "floating_island_mode"
        private const val KEY_VOICE_AUTO_SPEAK = "voice_auto_speak"
        private const val KEY_VOICE_LANGUAGE_TAG = "voice_language_tag"
        private const val KEY_ELEVEN_LABS_ENABLED = "eleven_labs_enabled"
        private const val KEY_ELEVEN_LABS_API_KEY = "eleven_labs_api_key"
        private const val KEY_ELEVEN_LABS_VOICE_ID = "eleven_labs_voice_id"
        private const val KEY_ELEVEN_LABS_MODEL_ID = "eleven_labs_model_id"
        private const val KEY_VIP_ONLY_MODE = "vip_only_mode"
        private const val KEY_BLOCKED_CONTACTS_CSV = "blocked_contacts_csv"
        private const val KEY_OTP_SHIELD_ENABLED = "otp_shield_enabled"
        private const val KEY_BATCH_DELAY_SECONDS = "batch_delay_seconds"
        private const val KEY_QUICK_STATUS_MODE = "quick_status_mode"
        private const val KEY_QUICK_STATUS_EXPIRES_AT_MS = "quick_status_expires_at_ms"
        private const val KEY_REPLY_LENGTH = "reply_length"
        private const val KEY_EMOJI_LEVEL = "emoji_level"
        private const val KEY_ORB_VISUAL_STYLE = "orb_visual_style"
    }
}
