package com.friendpulse.ai.ai

import java.util.Locale

/**
 * Pure-Kotlin helpers for OTP/Bank shield detection, follow-up reminder extraction,
 * and offline Hinglish/Hindi gloss translation (zero Android dependencies).
 */
object SpecialFeaturesAnalyzer {

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val OTP_WORD_REGEX = Regex("""\b(?:otp|2fa|cvv)\b""", RegexOption.IGNORE_CASE)
    private val NUMERIC_CODE_REGEX = Regex("""\b\d{4,8}\b""")
    private val TIME_AT_DIGIT_REGEX = Regex("""\bat\s+\d{1,2}(?::\d{2})?\s*(?:am|pm)?\b""", RegexOption.IGNORE_CASE)

    private val SENSITIVE_PHRASES = listOf(
        "one time password",
        "one-time password",
        "verification code",
        "security code",
        "pin is",
        "debited",
        "credited",
        "account ending"
    )

    private val AUTH_OR_BANK_KEYWORDS = listOf(
        "code", "pin", "passcode", "login", "sign in", "signin", "verify",
        "bank", "card", "a/c", "acct", "upi", "txn", "transaction",
        "hdfc", "sbi", "icici", "axis", "kotak", "paytm", "gpay", "phonepe",
        "rs.", "inr", "usd"
    )

    private val FOLLOW_UP_PHRASES = listOf(
        "call me",
        "meet at",
        "tomorrow",
        "tonight",
        "remind me",
        "send me",
        "bhej dena",
        "kal milte",
        "shaam ko"
    )

    private val PHRASE_GLOSSARY = linkedMapOf(
        "kya kar raha hai" to "what are you doing",
        "kya kar rahe ho" to "what are you doing",
        "क्या कर रहे हो" to "what are you doing",
        "क्या कर रहा है" to "what are you doing",
        "kaise ho" to "how are you",
        "kaisa hai" to "how are you",
        "kaisi ho" to "how are you",
        "कैसे हो" to "how are you",
        "कैसी हो" to "how are you",
        "kaha ho" to "where are you",
        "kahan ho" to "where are you",
        "कहाँ हो" to "where are you",
        "कहां हो" to "where are you",
        "kal milte hai" to "let's meet tomorrow",
        "kal milte" to "let's meet tomorrow",
        "कल मिलते हैं" to "let's meet tomorrow",
        "shaam ko" to "in the evening",
        "शाम को" to "in the evening",
        "abhi busy hu" to "I'm busy right now",
        "अभी व्यस्त हूँ" to "I'm busy right now",
        "bhej dena" to "please send it",
        "bhej do" to "please send it",
        "भेज देना" to "please send it",
        "shukriya" to "thank you",
        "dhanyawad" to "thank you",
        "शुक्रिया" to "thank you",
        "धन्यवाद" to "thank you"
    )

    private val WORD_GLOSSARY = mapOf(
        "haan" to "yes",
        "nahi" to "no",
        "nhi" to "no",
        "thik" to "fine",
        "theek" to "fine",
        "badhiya" to "great",
        "mast" to "awesome",
        "bhai" to "bro",
        "yaar" to "friend",
        "dost" to "friend",
        "ghar" to "home",
        "kaam" to "work",
        "khana" to "food",
        "jaldi" to "quickly",
        "ruko" to "wait",
        "accha" to "okay",
        "acha" to "okay",
        "kal" to "tomorrow",
        "aaj" to "today",
        "milte" to "meet",
        "हाँ" to "yes",
        "नहीं" to "no",
        "ठीक" to "fine",
        "बढ़िया" to "great",
        "भाई" to "bro",
        "दोस्त" to "friend",
        "घर" to "home",
        "काम" to "work",
        "जल्दी" to "quickly",
        "रुको" to "wait",
        "कल" to "tomorrow",
        "आज" to "today"
    )

    fun isSensitiveOtpOrBankMessage(text: String): Boolean {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return false
        val lower = cleaned.lowercase(Locale.ROOT)

        if (OTP_WORD_REGEX.containsMatchIn(lower)) return true
        if (SENSITIVE_PHRASES.any { lower.contains(it) }) return true

        val hasNumericCode = NUMERIC_CODE_REGEX.containsMatchIn(lower)
        if (hasNumericCode && AUTH_OR_BANK_KEYWORDS.any { lower.contains(it) }) {
            return true
        }
        return false
    }

    fun extractFollowUpHint(text: String): String? {
        val singleLine = text.replace(WHITESPACE_REGEX, " ").trim()
        if (singleLine.isEmpty()) return null
        val lower = singleLine.lowercase(Locale.ROOT)

        val matched = FOLLOW_UP_PHRASES.any { lower.contains(it) } ||
            TIME_AT_DIGIT_REGEX.containsMatchIn(lower)
        if (!matched) return null

        val snippet = if (singleLine.length <= 90) {
            singleLine
        } else {
            singleLine.take(87).trimEnd() + "..."
        }
        return "Follow up: $snippet"
    }

    fun offlineTranslateToEnglish(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""

        return when (MessageAnalyzer.detectLanguage(trimmed)) {
            DetectedLanguage.ENGLISH -> "Already in English: $trimmed"
            DetectedLanguage.OTHER ->
                "Offline translation unavailable for this script (connect Gemini/Groq for full translation): $trimmed"
            DetectedLanguage.HINGLISH,
            DetectedLanguage.HINDI_DEVANAGARI -> {
                var translated = trimmed.lowercase(Locale.ROOT)
                for ((phrase, gloss) in PHRASE_GLOSSARY) {
                    if (translated.contains(phrase)) {
                        translated = translated.replace(phrase, gloss)
                    }
                }
                val tokens = translated.split(WHITESPACE_REGEX).filter { it.isNotBlank() }
                val mapped = tokens.joinToString(" ") { token ->
                    val stripped = token.trimEnd('?', '!', '.', ',')
                    val suffix = token.drop(stripped.length)
                    val replacement = WORD_GLOSSARY[stripped] ?: stripped
                    replacement + suffix
                }
                val formatted = mapped.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
                }
                "English gloss: $formatted"
            }
        }
    }
}
