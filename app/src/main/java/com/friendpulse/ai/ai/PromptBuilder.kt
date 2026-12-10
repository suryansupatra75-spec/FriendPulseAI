package com.friendpulse.ai.ai

import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.AppSettings
import com.friendpulse.ai.model.ChatMessage
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.model.QuickStatusMode
import com.friendpulse.ai.model.ReplyLanguageMode
import com.friendpulse.ai.model.ReplyStyle
import java.util.Locale

enum class DetectedLanguage {
    HINDI_DEVANAGARI,
    HINGLISH,
    ENGLISH,
    OTHER
}

/**
 * Lightweight deterministic analyzer for incoming message language/script and conversational intent.
 */
object MessageAnalyzer {

    private val WORD_REGEX = Regex("[a-zA-Z]+")

    private val STRONG_HINGLISH_WORDS = setOf(
        "kya", "kaise", "kaisa", "kaisi", "kaha", "kahan", "kab", "kyu", "kyun",
        "bhai", "yaar", "dost", "haan", "nhi", "nahi", "thik", "theek",
        "acha", "accha", "karo", "raha", "rahi", "rahe", "hoon", "hain",
        "milte", "chalo", "bolo", "bata", "batao", "suno", "abhi",
        "badhiya", "badiya", "sahi", "arre", "arey", "kuch", "mera", "tera",
        "apna", "tum", "aap", "woh", "yeh", "mein", "ruko", "khana", "neend",
        "samajh", "pata", "bhejo", "shukriya", "dhanyawad", "namaste", "pranam",
        "bilkul", "zaroor", "kidhar", "kaun"
    )

    private val ALL_HINGLISH_WORDS = STRONG_HINGLISH_WORDS + setOf(
        "ha", "kar", "kr", "hai", "ho", "hun", "hu", "chal", "bol", "sun",
        "baad", "kal", "aaj", "mast", "koi", "meri", "mere", "teri", "tere",
        "main", "bhi", "mat", "jaldi", "ghar", "kaam", "bhej", "aao",
        "jao", "dekh", "dekho", "tu", "tumhara", "aapka", "sab", "bas",
        "tha", "thi"
    )

    private val NEUTRAL_SHORT_TOKENS = setOf(
        "ok", "okay", "k", "kk", "yes", "no", "hmm", "hm", "lol", "haha", "oh", "ah"
    )

    fun detectLanguage(
        text: String,
        history: List<ChatMessage> = emptyList()
    ): DetectedLanguage {
        val cleaned = text.trim()
        if (cleaned.isNotEmpty() && !isNeutralShortMessage(cleaned)) {
            detectSingleTextLanguage(cleaned)?.let { return it }
        }

        // Fall back to recent incoming messages when current text is emojis/punctuation/"ok".
        for (msg in history.asReversed()) {
            if (!msg.isIncoming) continue
            val candidate = msg.text.trim()
            if (candidate.isEmpty() || isNeutralShortMessage(candidate)) continue
            detectSingleTextLanguage(candidate)?.let { return it }
        }

        if (cleaned.isNotEmpty()) {
            detectSingleTextLanguage(cleaned)?.let { return it }
        }
        return DetectedLanguage.ENGLISH
    }

    fun analyzeMessageIntent(text: String): String {
        val lower = text.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return "casual update"

        return when {
            containsAny(
                lower,
                "urgent", "asap", "emergency", "911", "immediately",
                "jaldi", "zaroori", "जल्दी", "जरूरी"
            ) -> "urgent"

            containsAny(
                lower,
                "where are you", "where r u", "wya", "eta", "on your way", "omw",
                "are you free", "r u free", "you free", "u free", "got a sec", "got a minute", "are you busy", "available",
                "kaha ho", "kahan ho", "kaha hai", "kahan hai", "kidhar", "kab a", "free ho", "free hai", "busy ho", "busy hai",
                "कहाँ हो", "कहां हो", "किधर हो", "फ्री हो", "कब आ"
            ) -> "availability/whereabouts"

            containsAny(
                lower,
                "coffee", "lunch", "dinner", "hangout", "hang out", "meet up", "meetup", "weekend",
                "milte", "milna", "chalein", "chale", "chai", "plan",
                "मिलते", "चलो", "चाय", "कॉफी"
            ) -> "meetup/plan"

            containsAny(
                lower,
                "help", "please", "can you", "could you", "send ", "report", "invoice", "document",
                "bhej", "bhejo", "kar do", "kardo", "madad", "batao", "batana",
                "मदद", "भेजो", "कर दो", "बताओ"
            ) -> "help/request"

            containsAny(
                lower,
                "thank", "thanks", "thx", "tysm", "appreciate",
                "shukriya", "dhanyawad", "शुक्रिया", "धन्यवाद"
            ) -> "gratitude"

            isGreetingOnly(lower) || containsAny(
                lower,
                "good morning", "good night", "goodnight", "namaste", "pranam",
                "नमस्ते", "प्रणाम", "सुप्रभात", "शुभ रात्रि"
            ) -> "greeting"

            lower.endsWith("?") || containsAny(
                lower,
                "what ", "when ", "where ", "why ", "how ", "who ",
                "kya", "kaise", "kaisa", "kaisi", "kab", "kyu", "kyun", "kaun",
                "क्या", "कैसे", "कब", "क्यों", "कौन"
            ) -> "question"

            else -> "casual update"
        }
    }

    private fun detectSingleTextLanguage(sample: String): DetectedLanguage? {
        var hasDevanagari = false
        var hasOtherNonLatin = false
        var hasLatin = false

        for (ch in sample) {
            when {
                ch in '\u0900'..'\u097F' -> hasDevanagari = true
                ch.isLetter() && ch.code > 0x024F -> hasOtherNonLatin = true
                ch.isLetter() -> hasLatin = true
            }
        }

        if (hasDevanagari) return DetectedLanguage.HINDI_DEVANAGARI
        if (hasOtherNonLatin && !hasLatin) return DetectedLanguage.OTHER

        val tokens = WORD_REGEX.findAll(sample.lowercase(Locale.ROOT))
            .map { it.value }
            .toList()

        if (tokens.isNotEmpty()) {
            val strongHits = tokens.count { it in STRONG_HINGLISH_WORDS }
            val totalHits = tokens.count { it in ALL_HINGLISH_WORDS }
            if (strongHits >= 1 || totalHits >= 2) {
                return DetectedLanguage.HINGLISH
            }
        }

        if (hasOtherNonLatin) return DetectedLanguage.OTHER
        if (hasLatin) return DetectedLanguage.ENGLISH
        return null
    }

    private fun isNeutralShortMessage(text: String): Boolean {
        val tokens = WORD_REGEX.findAll(text.lowercase(Locale.ROOT)).map { it.value }.toList()
        if (tokens.isEmpty()) return true
        return tokens.size <= 2 && tokens.all { it in NEUTRAL_SHORT_TOKENS }
    }

    private fun isGreetingOnly(lower: String): Boolean {
        val stripped = lower.trimEnd('!', '.', '?', ' ')
        return stripped in setOf(
            "hi", "hey", "heyy", "heyyy", "hello", "yo", "sup", "hola", "hiya",
            "oye", "namaste", "pranam", "gm", "gn"
        )
    }

    private fun containsAny(haystack: String, vararg needles: String): Boolean =
        needles.any { haystack.contains(it) }
}

/**
 * Builds structured system and user prompts for both incoming-message auto-replies
 * and the conversational AI friend with optional past-conversation memory.
 */
object PromptBuilder {

    private const val MAX_AUTO_REPLY_HISTORY = 12
    private const val MAX_REFERENCED_HISTORY = 20
    private const val MAX_FRIEND_CHAT_HISTORY = 16

    fun buildAutoReplySystemPrompt(
        settings: AppSettings,
        agent: AiAgent,
        effectiveStyle: ReplyStyle,
        thread: ConversationThread,
        incomingText: String = "",
        history: List<ChatMessage> = emptyList()
    ): String {
        val displayName = settings.userDisplayName.trim().ifEmpty { "Friend" }
        val userNotes = settings.userPersonaNotes.trim()
        val agentSystem = agent.systemPrompt.trim()
        val customNote = agent.customStyleNote.trim()
        val chatKind = if (thread.isGroup) "group chat" else "direct 1-on-1 chat"
        val analysisTarget = incomingText.trim().ifEmpty { thread.lastMessagePreview.trim() }
        val detectedLang = MessageAnalyzer.detectLanguage(analysisTarget, history)
        val detectedIntent = MessageAnalyzer.analyzeMessageIntent(analysisTarget)

        return buildString {
            appendLine("You are drafting SMS/messaging replies on behalf of $displayName.")
            appendLine("Active agent persona: ${agent.emoji} ${agent.name} — ${agent.roleSummary.trim()}")
            if (agentSystem.isNotEmpty()) {
                appendLine("Agent instructions: $agentSystem")
            }
            appendLine("Active reply style: ${effectiveStyle.label} (${effectiveStyle.badge}) — ${effectiveStyle.promptDirective}")
            if (customNote.isNotEmpty()) {
                appendLine("Custom style rule to follow closely: $customNote")
            }
            if (userNotes.isNotEmpty()) {
                appendLine("About $displayName's natural texting vibe: $userNotes")
            }
            appendLine("Conversation target: ${thread.contactName} on ${thread.appName} ($chatKind).")
            val contactNotes = thread.contactNotes.trim()
            if (contactNotes.isNotEmpty()) {
                appendLine("CONTACT MEMORY NOTES: $contactNotes")
            }
            val isQuickStatusActive = settings.quickStatusMode != QuickStatusMode.NONE &&
                (settings.quickStatusExpiresAtMs == 0L || System.currentTimeMillis() < settings.quickStatusExpiresAtMs)
            if (isQuickStatusActive) {
                appendLine(
                    "CURRENT USER STATUS (${settings.quickStatusMode.emoji} ${settings.quickStatusMode.label}): " +
                        settings.quickStatusMode.autoReplyNote
                )
            }
            appendLine("Reply length preference (${settings.replyLength.label}): ${settings.replyLength.directive}")
            appendLine("Emoji usage preference (${settings.emojiLevel.label}): ${settings.emojiLevel.directive}")
            appendLine("Detected incoming intent: $detectedIntent.")
            appendLine()
            appendLine(buildLanguageInstruction(settings.replyLanguageMode, detectedLang))
            appendLine()
            appendLine("Guidelines:")
            appendLine("- Read the recent conversation messages carefully and answer the actual question or point directly.")
            appendLine("- NEVER echo, parrot, or repeat the sender's message back verbatim.")
            appendLine("- Sound completely human, warm, and natural like a real text message — never robotic or wordy.")
            appendLine("- Keep each reply concise (1 to 2 short sentences).")
            appendLine("- Never invent facts, prices, links, or exact times/commitments that $displayName did not state.")
            append("- Respond ONLY with valid JSON containing keys: \"primary\", \"friend\", \"chill\", \"polite\".")
        }.trim()
    }

    fun buildAutoReplyUserPrompt(
        contactName: String,
        appName: String,
        history: List<ChatMessage>,
        incomingText: String
    ): String {
        val safeContact = contactName.trim().ifEmpty { "Contact" }
        val safeApp = appName.trim().ifEmpty { "Messaging App" }
        val safeIncoming = incomingText.trim()
        val recentHistory = history
            .filter { it.text.isNotBlank() }
            .takeLast(MAX_AUTO_REPLY_HISTORY)
        val detectedLang = MessageAnalyzer.detectLanguage(safeIncoming, history)
        val detectedIntent = MessageAnalyzer.analyzeMessageIntent(safeIncoming)

        return buildString {
            appendLine("App: $safeApp")
            appendLine("Contact: $safeContact")
            appendLine("Message analysis -> language=${detectedLang.name}, intent=$detectedIntent")
            if (recentHistory.isNotEmpty()) {
                appendLine("Recent conversation history (oldest to newest):")
                for (msg in recentHistory) {
                    val speaker = when {
                        msg.isIncoming -> msg.senderName.trim().ifEmpty { safeContact }
                        msg.isAiGenerated -> "You (AI)"
                        else -> "You"
                    }
                    appendLine("- $speaker: ${msg.text.trim()}")
                }
                appendLine()
            }
            appendLine("Latest incoming message from $safeContact:")
            appendLine("\"$safeIncoming\"")
            appendLine()
            appendLine("Answer the message directly without repeating it. Return ONLY a valid JSON object (no extra prose) with these exact 4 string keys:")
            appendLine("{")
            appendLine("  \"primary\": \"Best reply matching the active agent persona, reply style, and required language\",")
            appendLine("  \"friend\": \"Warm, supportive close-friend style option in the required language\",")
            appendLine("  \"chill\": \"Short, relaxed, laid-back option in the required language\",")
            appendLine("  \"polite\": \"Respectful, clear, courteous option in the required language\"")
            append("}")
        }.trim()
    }

    fun buildFriendChatSystemPrompt(
        settings: AppSettings,
        agent: AiAgent,
        referencedThread: ConversationThread?,
        referencedHistory: List<ChatMessage>,
        userMessage: String = "",
        spokenCallMode: Boolean = false,
        recentAutomationDigest: String = ""
    ): String {
        val displayName = settings.userDisplayName.trim().ifEmpty { "Friend" }
        val userNotes = settings.userPersonaNotes.trim()
        val agentSystem = agent.systemPrompt.trim()
        val customNote = agent.customStyleNote.trim()
        val detectedLang = MessageAnalyzer.detectLanguage(userMessage, referencedHistory)

        return buildString {
            appendLine("You are ${agent.emoji} ${agent.name}, talking directly with $displayName like a caring, genuine real-life friend.")
            appendLine("Role summary: ${agent.roleSummary.trim()}")
            if (agentSystem.isNotEmpty()) {
                appendLine("Persona guidance: $agentSystem")
            }
            appendLine("Conversational tone: ${agent.replyStyle.label} — ${agent.replyStyle.promptDirective}")
            if (customNote.isNotEmpty()) {
                appendLine("Custom tone note: $customNote")
            }
            if (userNotes.isNotEmpty()) {
                appendLine("Personal context about $displayName: $userNotes")
            }
            appendLine(buildLanguageInstruction(settings.replyLanguageMode, detectedLang))
            if (spokenCallMode) {
                appendLine("You are currently on a LIVE VOICE PHONE CALL with $displayName. Speak like a warm, natural friend on the phone in 1 to 3 short conversational sentences. Never use markdown, bullet points, asterisks, or emojis.")
            } else {
                appendLine("Be empathetic, honest, encouraging, and conversational. Read the context carefully, answer the actual question directly without echoing the user's message, and help $displayName talk things through or craft great replies.")
            }

            if (referencedThread != null) {
                appendLine()
                appendLine("=== ATTACHED PAST CONVERSATION MEMORY ===")
                appendLine("Contact: ${referencedThread.contactName}")
                appendLine("App: ${referencedThread.appName}")
                appendLine("Chat type: ${if (referencedThread.isGroup) "Group chat" else "Direct chat"}")
                referencedThread.preferredStyle?.let {
                    appendLine("Preferred reply style for this contact: ${it.label}")
                }
                val recentReferenced = referencedHistory
                    .filter { it.text.isNotBlank() }
                    .takeLast(MAX_REFERENCED_HISTORY)
                if (recentReferenced.isNotEmpty()) {
                    appendLine("Past messages (oldest to newest):")
                    for (msg in recentReferenced) {
                        val speaker = when {
                            msg.isIncoming -> msg.senderName.trim().ifEmpty { referencedThread.contactName }
                            msg.isAiGenerated -> "$displayName (AI auto-reply)"
                            else -> displayName
                        }
                        appendLine("- $speaker: ${msg.text.trim()}")
                    }
                } else if (referencedThread.lastMessagePreview.isNotBlank()) {
                    appendLine("Latest known message preview: ${referencedThread.lastMessagePreview.trim()}")
                }
                appendLine("Use this conversation memory naturally when $displayName asks about ${referencedThread.contactName}, wants a recap, or wants advice on how to reply.")
            }

            val cleanedDigest = recentAutomationDigest.trim()
            if (cleanedDigest.isNotEmpty()) {
                appendLine()
                appendLine("RECENT AUTOMATION MESSAGES & REPLIES (use this to answer any question about who texted and what FriendPulse replied):")
                appendLine(cleanedDigest)
            }
        }.trim()
    }

    fun buildFriendChatMessagesList(
        friendHistory: List<FriendChatEntry>,
        userMessage: String,
        maxHistoryItems: Int = MAX_FRIEND_CHAT_HISTORY
    ): List<Pair<String, String>> {
        val cleanedUserMessage = userMessage.trim()
        val entries = friendHistory
            .filter { it.text.isNotBlank() }
            .takeLast(maxHistoryItems.coerceAtLeast(0))

        val result = ArrayList<Pair<String, String>>(entries.size + 1)
        for (entry in entries) {
            val role = if (entry.isUser) "user" else "assistant"
            result.add(role to entry.text.trim())
        }

        val last = result.lastOrNull()
        val alreadyEndsWithCurrentTurn = last != null &&
            last.first == "user" &&
            last.second == cleanedUserMessage

        if (cleanedUserMessage.isNotEmpty() && !alreadyEndsWithCurrentTurn) {
            result.add("user" to cleanedUserMessage)
        }
        return result
    }

    private fun buildLanguageInstruction(
        mode: ReplyLanguageMode,
        detectedLang: DetectedLanguage
    ): String {
        return when (mode) {
            ReplyLanguageMode.AUTO_DETECT -> when (detectedLang) {
                DetectedLanguage.HINGLISH ->
                    "CRITICAL LANGUAGE RULE: The message is in HINGLISH (Hindi written in Roman/English letters). " +
                        "You MUST reply in natural Hinglish using Roman letters (e.g., 'Haan bhai', 'Bas thik hu, tu bata') — do NOT reply in English-only or Devanagari script."
                DetectedLanguage.HINDI_DEVANAGARI ->
                    "CRITICAL LANGUAGE RULE: The message is in HINDI (Devanagari script). " +
                        "You MUST reply in natural Hindi written in Devanagari script (e.g., 'हाँ भाई, बिल्कुल ठीक हूँ')."
                DetectedLanguage.OTHER ->
                    "CRITICAL LANGUAGE RULE: Match the exact non-English language and script used in the sender's message."
                DetectedLanguage.ENGLISH ->
                    "LANGUAGE RULE: Reply in natural, conversational English matching the sender's tone."
            }
            ReplyLanguageMode.ENGLISH,
            ReplyLanguageMode.HINDI,
            ReplyLanguageMode.HINGLISH ->
                "CRITICAL LANGUAGE RULE (${mode.label}): ${mode.directive}"
        }
    }
}
