package com.friendpulse.ai.model

/**
 * Built-in and custom tone presets used when generating or drafting replies.
 */
enum class ReplyStyle(
    val label: String,
    val badge: String,
    val description: String,
    val promptDirective: String
) {
    FRIEND(
        label = "Friend",
        badge = "😊",
        description = "Warm, supportive, and natural like a close friend.",
        promptDirective = "Reply like a warm, supportive close friend. Keep it natural, conversational, and concise."
    ),
    CHILL(
        label = "Chill",
        badge = "😎",
        description = "Laid-back, relaxed, and easygoing vibe.",
        promptDirective = "Reply in a relaxed, laid-back, low-key chill tone. Keep it effortless and brief."
    ),
    POLITE(
        label = "Polite",
        badge = "🙏",
        description = "Respectful, clear, and thoughtful for work or acquaintances.",
        promptDirective = "Reply politely, respectfully, and clearly. Keep a warm yet courteous tone."
    ),
    WITTY(
        label = "Witty",
        badge = "⚡",
        description = "Playful banter, light humor, and upbeat energy.",
        promptDirective = "Reply with light, friendly wit and playful banter while staying kind and relevant."
    ),
    BUSY(
        label = "Busy",
        badge = "🌙",
        description = "Quick heads-up that you are occupied and will reply properly soon.",
        promptDirective = "Reply briefly to let them know you are currently busy or stepped away and will follow up soon."
    ),
    CUSTOM(
        label = "Custom",
        badge = "✨",
        description = "Follows your custom style instructions and agent persona.",
        promptDirective = "Follow the user's custom style notes and agent persona instructions closely."
    );

    companion object {
        fun fromName(name: String?, fallback: ReplyStyle = FRIEND): ReplyStyle {
            val cleaned = name?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) } ?: fallback
        }
    }
}

/**
 * Language matching mode for AI auto-replies and friend chats.
 */
enum class ReplyLanguageMode(
    val label: String,
    val directive: String
) {
    AUTO_DETECT(
        "Auto-Match Sender",
        "Detect the exact language and script of the incoming message (Hindi Devanagari, Hinglish/Roman Hindi, English, etc.) and ALWAYS reply in that same language and script."
    ),
    ENGLISH(
        "English",
        "Always reply in natural, clear English."
    ),
    HINDI(
        "Hindi (हिन्दी)",
        "Always reply in natural Hindi written in Devanagari script."
    ),
    HINGLISH(
        "Hinglish",
        "Always reply in natural Hinglish (Hindi written in Roman/English letters, e.g. 'haan bhai', 'thik hai')."
    );

    companion object {
        fun fromName(name: String?, fallback: ReplyLanguageMode = AUTO_DETECT): ReplyLanguageMode {
            val cleaned = name?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) } ?: fallback
        }
    }
}

/**
 * 1-tap user availability status modes that shape AI auto-replies until expired or turned off.
 */
enum class QuickStatusMode(
    val label: String,
    val emoji: String,
    val autoReplyNote: String
) {
    NONE(
        label = "Normal",
        emoji = "✨",
        autoReplyNote = ""
    ),
    DRIVING(
        label = "Driving",
        emoji = "🚗",
        autoReplyNote = "User is currently driving and cannot text safely. Reply briefly letting the sender know you will get back once parked."
    ),
    STUDYING(
        label = "Studying",
        emoji = "📚",
        autoReplyNote = "User is studying right now. Reply politely and concisely that you will follow up after the study session."
    ),
    SLEEPING(
        label = "Sleeping",
        emoji = "😴",
        autoReplyNote = "User is currently asleep or resting. Let the sender know kindly that you will reply once awake."
    ),
    GAMING(
        label = "Gaming",
        emoji = "🎮",
        autoReplyNote = "User is currently in a game. Keep the reply short and friendly, saying you will text back right after the match."
    ),
    MEETING(
        label = "In a Meeting",
        emoji = "💼",
        autoReplyNote = "User is currently in a meeting. Reply courteously and briefly that you will follow up as soon as the meeting wraps up."
    );

    companion object {
        fun fromName(name: String?, fallback: QuickStatusMode = NONE): QuickStatusMode {
            val cleaned = name?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) } ?: fallback
        }
    }
}

/**
 * Target verbosity for generated replies.
 */
enum class ReplyLength(
    val label: String,
    val directive: String
) {
    SHORT(
        label = "Short",
        directive = "Keep the reply ultra-brief: 1 short sentence or a few natural words."
    ),
    NORMAL(
        label = "Balanced",
        directive = "Keep the reply natural and conversational in 1 to 2 sentences."
    ),
    DETAILED(
        label = "Detailed",
        directive = "Write a slightly fuller, thoughtful reply (2 to 4 natural sentences) addressing every point."
    );

    companion object {
        fun fromName(name: String?, fallback: ReplyLength = NORMAL): ReplyLength {
            val cleaned = name?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) } ?: fallback
        }
    }
}

/**
 * Emoji usage preference for generated replies.
 */
enum class EmojiLevel(
    val label: String,
    val directive: String
) {
    NONE(
        label = "None",
        directive = "Do NOT include any emojis in the reply."
    ),
    LIGHT(
        label = "Light",
        directive = "Use at most 0 or 1 subtle emoji where natural."
    ),
    EXPRESSIVE(
        label = "Expressive",
        directive = "Use 1 to 3 warm, expressive emojis naturally."
    );

    companion object {
        fun fromName(name: String?, fallback: EmojiLevel = LIGHT): EmojiLevel {
            val cleaned = name?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) } ?: fallback
        }
    }
}

/**
 * Visual theme for the floating animated AI orb.
 */
enum class OrbVisualStyle(val label: String) {
    NEON_NEBULA("Neon Nebula"),
    CUTE_KAWAII("Cute Kawaii"),
    EMERALD_WAVE("Emerald Wave"),
    SOLAR_GOLD("Solar Gold");

    companion object {
        fun fromName(name: String?, fallback: OrbVisualStyle = NEON_NEBULA): OrbVisualStyle {
            val cleaned = name?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) } ?: fallback
        }
    }
}

/**
 * Per-contact auto-reply behavior override.
 */
enum class ContactReplyMode(val label: String) {
    DEFAULT("Global"),
    AUTO("Auto"),
    MANUAL("Manual"),
    SILENT("Off");

    companion object {
        fun fromName(name: String?, fallback: ContactReplyMode = DEFAULT): ContactReplyMode {
            val cleaned = name?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) } ?: fallback
        }
    }
}

/**
 * Supported AI backends, starting with the zero-cost offline fallback engine.
 */
enum class AiProviderType(
    val label: String,
    val subtitle: String,
    val defaultModel: String,
    val defaultBaseUrl: String,
    val requiresKey: Boolean
) {
    OFFLINE_FRIEND(
        label = "Offline Friend Brain",
        subtitle = "100% free, zero setup, works without internet",
        defaultModel = "local-friend-v1",
        defaultBaseUrl = "",
        requiresKey = false
    ),
    GEMINI_FREE(
        label = "Google Gemini (Free Tier)",
        subtitle = "Free API key from Google AI Studio (aistudio.google.com)",
        defaultModel = "gemini-2.5-flash",
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        requiresKey = true
    ),
    GROQ_FREE(
        label = "Groq Cloud (Free Tier)",
        subtitle = "Fast free Llama 3.3 key from console.groq.com",
        defaultModel = "llama-3.3-70b-versatile",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        requiresKey = true
    ),
    OPENAI_COMPATIBLE(
        label = "OpenRouter Free / Ollama",
        subtitle = "Any free OpenAI-compatible or local Ollama endpoint",
        defaultModel = "meta-llama/llama-3.3-70b-instruct:free",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        requiresKey = false
    );

    companion object {
        fun fromName(name: String?, fallback: AiProviderType = OFFLINE_FRIEND): AiProviderType {
            val cleaned = name?.trim().orEmpty()
            return entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) } ?: fallback
        }
    }
}

/**
 * Messaging application monitored by the notification listener when enabled.
 */
data class ConnectedApp(
    val packageName: String,
    val displayName: String,
    val category: String,
    val enabled: Boolean = false,
    val isCustom: Boolean = false
)

/**
 * Configurable AI reply persona / automation agent.
 */
data class AiAgent(
    val id: String,
    val name: String,
    val emoji: String,
    val roleSummary: String,
    val systemPrompt: String,
    val replyStyle: ReplyStyle = ReplyStyle.FRIEND,
    val customStyleNote: String = "",
    val autoSend: Boolean = false,
    val enabled: Boolean = true,
    val targetPackagesCsv: String = "",
    val contactFilterCsv: String = "",
    val triggerKeywordsCsv: String = "",
    val isBuiltIn: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun targetPackages(): List<String> = splitCsv(targetPackagesCsv)

    fun contactFilters(): List<String> = splitCsv(contactFilterCsv)

    fun triggerKeywords(): List<String> = splitCsv(triggerKeywordsCsv)
}

/**
 * Persisted conversation thread grouped by messaging app and contact/chat title.
 */
data class ConversationThread(
    val id: String,
    val packageName: String,
    val appName: String,
    val contactName: String,
    val isGroup: Boolean = false,
    val lastMessagePreview: String = "",
    val lastTimestamp: Long = System.currentTimeMillis(),
    val unreadCount: Int = 0,
    val preferredStyle: ReplyStyle? = null,
    val assignedAgentId: String? = null,
    val contactNotes: String = "",
    val isVip: Boolean = false,
    val isBlocked: Boolean = false,
    val replyMode: ContactReplyMode = ContactReplyMode.DEFAULT
)

/**
 * Single incoming or outgoing message stored for thread memory and UI history.
 */
data class ChatMessage(
    val id: Long = 0L,
    val threadId: String,
    val senderName: String,
    val isIncoming: Boolean,
    val isAiGenerated: Boolean = false,
    val agentId: String? = null,
    val agentName: String? = null,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val deliveryStatus: String = "RECEIVED"
)

/**
 * Generated reply awaiting user review or one-tap sending.
 */
data class PendingDraft(
    val id: Long = 0L,
    val threadId: String,
    val packageName: String,
    val appName: String,
    val contactName: String,
    val incomingMessage: String,
    val agentId: String,
    val agentName: String,
    val primaryDraft: String,
    val altFriendDraft: String,
    val altChillDraft: String,
    val altPoliteDraft: String,
    val createdAt: Long = System.currentTimeMillis(),
    val status: String = "PENDING"
)

/**
 * Direct chat turn between the user and their AI friend companion.
 */
data class FriendChatEntry(
    val id: Long = 0L,
    val sessionKey: String,
    val agentId: String,
    val agentName: String,
    val isUser: Boolean,
    val text: String,
    val referencedThreadId: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Multi-style reply bundle produced by an AI provider or offline fallback.
 */
data class ReplySuggestions(
    val primaryReply: String,
    val friendOption: String,
    val chillOption: String,
    val politeOption: String,
    val providerUsed: String,
    val usedFallback: Boolean = false,
    val errorNote: String? = null
)

/**
 * User preferences and automation guardrails persisted via SharedPreferences.
 */
data class AppSettings(
    val masterAutoReplyEnabled: Boolean = false,
    val autoSendGlobal: Boolean = false,
    val providerType: AiProviderType = AiProviderType.OFFLINE_FRIEND,
    val apiKey: String = "",
    val customBaseUrl: String = "",
    val modelName: String = "",
    val defaultStyle: ReplyStyle = ReplyStyle.FRIEND,
    val defaultAgentId: String = "agent_buddy",
    val userDisplayName: String = "Friend",
    val userPersonaNotes: String = "",
    val cooldownSeconds: Int = 20,
    val ignoreGroupChats: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7,
    val replyLanguageMode: ReplyLanguageMode = ReplyLanguageMode.AUTO_DETECT,
    val floatingOverlayEnabled: Boolean = false,
    val floatingIslandMode: Boolean = true,
    val voiceAutoSpeakTextReplies: Boolean = true,
    val voiceLanguageTag: String = "en-IN",
    val elevenLabsEnabled: Boolean = false,
    val elevenLabsApiKey: String = "",
    val elevenLabsVoiceId: String = "21m00Tcm4TlvDq8ikWAM",
    val elevenLabsModelId: String = "eleven_multilingual_v2",
    val vipOnlyMode: Boolean = false,
    val blockedContactsCsv: String = "",
    val otpShieldEnabled: Boolean = true,
    val batchDelaySeconds: Int = 3,
    val quickStatusMode: QuickStatusMode = QuickStatusMode.NONE,
    val quickStatusExpiresAtMs: Long = 0L,
    val replyLength: ReplyLength = ReplyLength.NORMAL,
    val emojiLevel: EmojiLevel = EmojiLevel.LIGHT,
    val orbVisualStyle: OrbVisualStyle = OrbVisualStyle.NEON_NEBULA
) {
    fun effectiveBaseUrl(): String = customBaseUrl.trim().ifEmpty { providerType.defaultBaseUrl }

    fun effectiveModelName(): String = modelName.trim().ifEmpty { providerType.defaultModel }
}

/**
 * Smart follow-up reminder extracted from incoming messages.
 */
data class FollowUpReminder(
    val id: Long = 0L,
    val threadId: String,
    val contactName: String,
    val appName: String,
    val summary: String,
    val sourceText: String,
    val completed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * User-defined spoken macro phrase triggering one or more FriendPulse actions.
 */
data class VoiceMacro(
    val id: String,
    val triggerPhrase: String,
    val title: String,
    val actionsCsv: String
)

/**
 * Curated ElevenLabs female voice preset for live voice calls and read-aloud replies.
 */
data class ElevenLabsVoicePreset(
    val name: String,
    val voiceId: String,
    val description: String
)

val ELEVEN_LABS_FEMALE_PRESETS: List<ElevenLabsVoicePreset> = listOf(
    ElevenLabsVoicePreset("Rachel", "21m00Tcm4TlvDq8ikWAM", "Warm, calm female"),
    ElevenLabsVoicePreset("Bella", "EXAVITQu4vr4xnSDxMaL", "Soft, friendly female"),
    ElevenLabsVoicePreset("Elli", "MF3mGyEYCl7XYWbV9V6O", "Young, cheerful female"),
    ElevenLabsVoicePreset("Aria", "9BWtsMINqrJLrRacOk9x", "Expressive female")
)

/**
 * Outgoing reply entry summarized in FriendPulse AI reply reports.
 */
data class ReplyReportItem(
    val threadId: String,
    val contactName: String,
    val appName: String,
    val agentName: String,
    val replyText: String,
    val incomingPreview: String,
    val deliveryStatus: String,
    val timestamp: Long
)

/**
 * Aggregate counts displayed on the home dashboard.
 */
data class AutomationStats(
    val totalThreads: Int = 0,
    val totalMessages: Int = 0,
    val totalAutoReplies: Int = 0,
    val pendingDrafts: Int = 0
)

private fun splitCsv(csv: String): List<String> =
    csv.split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
