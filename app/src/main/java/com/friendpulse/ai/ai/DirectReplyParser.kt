package com.friendpulse.ai.ai

import java.util.Locale

data class ParsedDirectReply(
    val contactQuery: String,
    val appHint: String?,
    val messageText: String
)

enum class FloatingCommandIntent {
    DIRECT_REPLY,
    NEWS_REQUEST,
    REPORT_REQUEST,
    NORMAL_CHAT
}

/**
 * Parses natural English and Hinglish commands from Friend Chat / Floating Assistant:
 * direct-reply instructions, live RSS news requests, and reply activity reports.
 */
object DirectReplyParser {

    private val ENGLISH_CMD_REGEX = Regex(
        """^(?:please\s+)?(?:reply(?:\s+to)?|respond(?:\s+to)?|tell|send(?:\s+(?:a\s+)?(?:message|msg|reply|text))?\s+to|message|text|msg|dm)\s+(.+)$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val HINGLISH_CMD_REGEX = Regex(
        """^(.+?)\s+ko\s+(?:(?:([a-zA-Z0-9 ._-]+?)\s+(?:pe|par|mein|me)\s+)?(?:bolo|bol\s+do|bol|likh\s+do|likho|likh|bata\s+do|batao|reply\s+(?:kar\s+do|bhej\s+do|karo|do|bhejo)|msg\s+(?:kar\s+do|bhej\s+do|karo|bhejo)|message\s+(?:kar\s+do|bhej\s+do|karo|bhejo)|bhej\s+do|send\s+(?:kar\s+do|karo)))\s*(?::\s*|\s+(?:ki|that)(?:\s*:\s*|\s+)|\s+)(.+)$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val SELF_TARGET_TOKENS = setOf(
        "me", "myself", "us", "mujh", "mujhe", "hum", "hume", "khud",
        "kisi", "sab", "sabko", "mat", "kuch", "koi", "kisiko"
    )

    private val THAT_SAYING_REGEX = Regex(
        """^(.+?)\s+(?:that|saying)\s+(.+)$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val KNOWN_APP_SUFFIX_REGEX = Regex(
        """^(.+?)\s+(?:on|in|via)\s+(whatsapp business|google messages|samsung messages|telegram x|whatsapp|w4b|telegram|tg|instagram|insta|ig|messenger|discord|signal|sms|messages|wa)$""",
        RegexOption.IGNORE_CASE
    )

    private val IMPLICIT_KNOWN_APP_SPLIT_REGEX = Regex(
        """^(.+?)\s+(?:on|in|via)\s+(whatsapp business|google messages|samsung messages|telegram x|whatsapp|w4b|telegram|tg|instagram|insta|ig|messenger|discord|signal|sms|messages|wa)\s+(.+)$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val GENERIC_APP_SUFFIX_REGEX = Regex(
        """^(.+?)\s+(?:on|in|via)\s+([a-zA-Z0-9 ._-]{2,30})$""",
        RegexOption.IGNORE_CASE
    )

    private val NEWS_TOPIC_PREPOSITION_REGEX = Regex(
        """(?:news|headlines|samachar|khabar|khabarein)\s+(?:about|on|for|regarding|of)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val REPORT_PHRASES = listOf(
        "ai reply report",
        "reply report",
        "auto reply report",
        "auto-reply report",
        "activity report",
        "daily report",
        "summary report",
        "who did you reply",
        "who did ai reply",
        "show report",
        "my report",
        "get report",
        "give report",
        "give me report",
        "give me a report",
        "replies today",
        "kisko reply",
        "kitne reply",
        "aaj ka report",
        "aaj ke reply"
    )

    private val NEWS_KEYWORDS = listOf(
        "news",
        "headlines",
        "samachar",
        "khabar",
        "khabarein"
    )

    private val NEWS_FILLER_WORDS = setOf(
        "latest", "top", "breaking", "todays", "today's", "today", "current",
        "fresh", "give", "show", "tell", "get", "fetch", "read", "me", "us",
        "some", "the", "a", "an", "please", "pls", "now", "about", "on", "for",
        "aaj", "ki", "taaza", "taza", "news", "headlines", "headline",
        "samachar", "khabar", "khabarein", "updates", "update", "batao", "bata"
    )

    fun detectIntent(userText: String): FloatingCommandIntent {
        val cleaned = userText.trim()
        if (cleaned.isEmpty()) return FloatingCommandIntent.NORMAL_CHAT

        if (parseDirectReply(cleaned) != null) {
            return FloatingCommandIntent.DIRECT_REPLY
        }

        val lower = cleaned.lowercase(Locale.ROOT)
        if (isReportIntent(lower)) {
            return FloatingCommandIntent.REPORT_REQUEST
        }

        if (isNewsIntent(lower)) {
            return FloatingCommandIntent.NEWS_REQUEST
        }

        return FloatingCommandIntent.NORMAL_CHAT
    }

    fun parseDirectReply(userText: String): ParsedDirectReply? {
        val cleaned = userText.trim()
        if (cleaned.isEmpty()) return null

        // Check Hinglish "<contact> ko [app pe] bolo/likh do [ki] <message>" first.
        HINGLISH_CMD_REGEX.matchEntire(cleaned)?.let { match ->
            val contactRaw = match.groupValues[1].trim()
            val appRaw = match.groupValues[2].trim()
            val messageRaw = stripOuterQuotes(match.groupValues[3].trim())
            if (isValidContactQuery(contactRaw) && messageRaw.isNotEmpty()) {
                return ParsedDirectReply(
                    contactQuery = contactRaw,
                    appHint = normalizeAppHint(appRaw),
                    messageText = messageRaw
                )
            }
        }

        val englishMatch = ENGLISH_CMD_REGEX.matchEntire(cleaned) ?: return null
        val rest = englishMatch.groupValues[1].trim()
        if (rest.isEmpty()) return null

        // 1. Colon separator: "Sara: good morning!" or "Rahul on instagram: hey!"
        val colonIdx = rest.indexOf(':')
        if (colonIdx in 1..64) {
            val left = rest.substring(0, colonIdx).trim()
            val right = stripOuterQuotes(rest.substring(colonIdx + 1).trim())
            if (left.isNotEmpty() && right.isNotEmpty()) {
                val (contact, appHint) = extractContactAndApp(left)
                if (isValidContactQuery(contact)) {
                    return ParsedDirectReply(contact, appHint, right)
                }
            }
        }

        // 2. Explicit "that" / "saying" separator: "Maya that I am on my way"
        THAT_SAYING_REGEX.matchEntire(rest)?.let { match ->
            val left = match.groupValues[1].trim()
            val right = stripOuterQuotes(match.groupValues[2].trim())
            if (left.isNotEmpty() && right.isNotEmpty()) {
                val (contact, appHint) = extractContactAndApp(left)
                if (isValidContactQuery(contact)) {
                    return ParsedDirectReply(contact, appHint, right)
                }
            }
        }

        // 3. Implicit known app separator: "tell Rahul on instagram haan bhai 5 min"
        IMPLICIT_KNOWN_APP_SPLIT_REGEX.matchEntire(rest)?.let { match ->
            val contact = match.groupValues[1].trim()
            val appRaw = match.groupValues[2].trim()
            val message = stripOuterQuotes(match.groupValues[3].trim())
            if (isValidContactQuery(contact) && message.isNotEmpty()) {
                return ParsedDirectReply(
                    contactQuery = contact,
                    appHint = normalizeAppHint(appRaw),
                    messageText = message
                )
            }
        }

        return null
    }

    private fun isValidContactQuery(contact: String): Boolean {
        val cleaned = contact.trim().lowercase(Locale.ROOT)
        return cleaned.isNotEmpty() && cleaned !in SELF_TARGET_TOKENS
    }

    fun extractNewsTopic(userText: String): String? {
        val cleaned = userText
            .replace("📰", " ")
            .replace(Regex("[?!.,:;]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return null

        NEWS_TOPIC_PREPOSITION_REGEX.find(cleaned)?.let { match ->
            val afterPreposition = match.groupValues[1]
                .split(' ')
                .filter { it.isNotBlank() && it.lowercase(Locale.ROOT) !in NEWS_FILLER_WORDS }
                .joinToString(" ")
                .trim()
            if (afterPreposition.isNotEmpty()) {
                return afterPreposition
            }
        }

        val topicTokens = cleaned.split(' ')
            .filter { token ->
                token.isNotBlank() && token.lowercase(Locale.ROOT) !in NEWS_FILLER_WORDS
            }
        return if (topicTokens.isEmpty()) null else topicTokens.joinToString(" ")
    }

    private fun extractContactAndApp(targetPart: String): Pair<String, String?> {
        val trimmed = targetPart.trim()
        KNOWN_APP_SUFFIX_REGEX.matchEntire(trimmed)?.let { match ->
            val contact = match.groupValues[1].trim()
            val app = normalizeAppHint(match.groupValues[2])
            if (contact.isNotEmpty()) return contact to app
        }
        GENERIC_APP_SUFFIX_REGEX.matchEntire(trimmed)?.let { match ->
            val contact = match.groupValues[1].trim()
            val app = normalizeAppHint(match.groupValues[2])
            if (contact.isNotEmpty()) return contact to app
        }
        return trimmed to null
    }

    private fun normalizeAppHint(raw: String): String? {
        val cleaned = raw.trim().lowercase(Locale.ROOT)
        if (cleaned.isEmpty()) return null
        return when (cleaned) {
            "wa" -> "whatsapp"
            "ig", "insta" -> "instagram"
            "tg" -> "telegram"
            "sms" -> "messages"
            else -> cleaned
        }
    }

    private fun stripOuterQuotes(text: String): String {
        if (text.length >= 2) {
            val first = text.first()
            val last = text.last()
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return text.substring(1, text.length - 1).trim()
            }
        }
        return text
    }

    private fun isReportIntent(lower: String): Boolean {
        val stripped = lower.replace("?", "").replace("!", "").trim()
        if (stripped == "report" || stripped == "📊" || stripped == "📊 report") return true
        return REPORT_PHRASES.any { lower.contains(it) }
    }

    private fun isNewsIntent(lower: String): Boolean {
        if (lower.contains("📰")) return true
        val words = Regex("[a-zA-Z]+").findAll(lower).map { it.value }.toSet()
        return NEWS_KEYWORDS.any { it in words }
    }
}
