package com.friendpulse.ai.ai

import java.util.Locale

/**
 * Pure-Kotlin speech command detection, TTS text sanitization, and locale selection helpers
 * shared across Continuous Voice Mode and Text-to-Speech replies.
 */
object VoiceCommandHelper {

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val URL_REGEX = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)
    private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]\n]+)\]\((?:https?://|www\.)[^)\s]+\)""", RegexOption.IGNORE_CASE)
    private val INLINE_ITALIC_UNDERSCORE_REGEX = Regex("""(?<!\w)_([^_\n]+)_(?!\w)""")
    private val BULLET_PREFIX_REGEX = Regex("""(?m)^\s*[•‣▪◦\-*]+\s+""")
    private val NON_ALNUM_PUNCT_EDGE_REGEX = Regex("""^[\p{Punct}\s]+|[\p{Punct}\s]+$""")
    private val WORD_SPLIT_REGEX = Regex("""[\s,;:.!?'"-]+""")

    private val EXACT_STOP_PHRASES = setOf(
        "stop",
        "stop listening",
        "stop talking",
        "stop voice",
        "stop now",
        "stop it",
        "stop please",
        "please stop",
        "ok stop",
        "okay stop",
        "buddy stop",
        "stop buddy",
        "hey buddy stop",
        "chup",
        "chup ho jao",
        "chup ho ja",
        "chup raho",
        "bas",
        "bas karo",
        "bas kar",
        "band karo",
        "band kar",
        "ruk jao",
        "quiet",
        "be quiet",
        "shut up",
        "bye buddy",
        "exit voice",
        "रुक जाओ",
        "बस करो",
        "चुप",
        "बंद करो"
    )

    private val CONTAINED_STOP_PHRASES = listOf(
        "stop listening",
        "stop talking",
        "stop voice",
        "chup ho jao",
        "chup ho ja",
        "bas karo",
        "band karo",
        "ruk jao",
        "shut up",
        "bye buddy",
        "exit voice",
        "रुक जाओ",
        "बस करो",
        "बंद करो"
    )

    private val NON_STOP_PRECEDING_WORDS = setOf(
        "bus", "train", "metro", "tram", "truck", "auto", "cab", "taxi",
        "pit", "full", "next", "last", "first", "one", "a", "an", "the",
        "to", "at", "don't", "dont", "never", "cannot", "can't", "cant", "won't", "wont"
    )

    private val NON_STOP_FOLLOWING_WORDS = setOf(
        "by", "over", "at", "in", "on", "near", "sign", "light", "watch", "motion", "gap", "par"
    )

    fun isStopVoiceCommand(text: String): Boolean {
        val cleaned = text.trim()
            .lowercase(Locale.ROOT)
            .replace(WHITESPACE_REGEX, " ")
            .replace(NON_ALNUM_PUNCT_EDGE_REGEX, "")
            .trim()
        if (cleaned.isEmpty()) return false

        if (cleaned in EXACT_STOP_PHRASES) return true
        if (CONTAINED_STOP_PHRASES.any { cleaned.contains(it) }) return true

        val tokens = cleaned.split(WORD_SPLIT_REGEX).filter { it.isNotBlank() }
        if (tokens.isEmpty() || tokens.size > 4) return false

        if (tokens.first() == "stop") {
            val next = tokens.getOrNull(1)
            return next == null || next !in NON_STOP_FOLLOWING_WORDS
        }

        if (tokens.last() == "stop") {
            val prev = tokens.getOrNull(tokens.size - 2)
            return prev == null || prev !in NON_STOP_PRECEDING_WORDS
        }

        return false
    }

    fun sanitizeForSpeech(text: String): String {
        if (text.isBlank()) return ""

        var cleaned = text
        cleaned = MARKDOWN_LINK_REGEX.replace(cleaned) { it.groupValues[1] }
        cleaned = URL_REGEX.replace(cleaned, "link")
        cleaned = BULLET_PREFIX_REGEX.replace(cleaned, "")
        cleaned = cleaned
            .replace("```", " ")
            .replace("**", "")
            .replace("__", "")
            .replace("~~", "")
            .replace("*", "")
            .replace("`", "")
            .replace("#", "")
        cleaned = INLINE_ITALIC_UNDERSCORE_REGEX.replace(cleaned) { it.groupValues[1] }

        // Strip emojis, surrogate symbols, dingbats, and variation selectors while preserving speech text.
        val sb = StringBuilder(cleaned.length)
        var i = 0
        while (i < cleaned.length) {
            val ch = cleaned[i]
            when {
                Character.isHighSurrogate(ch) -> {
                    i += if (i + 1 < cleaned.length && Character.isLowSurrogate(cleaned[i + 1])) 2 else 1
                    sb.append(' ')
                }
                Character.isLowSurrogate(ch) -> {
                    i++
                }
                isSpeechIgnoredSymbol(ch) -> {
                    sb.append(' ')
                    i++
                }
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }

        val lines = sb.toString()
            .split('\n')
            .map { it.replace(WHITESPACE_REGEX, " ").trim() }
            .filter { it.isNotEmpty() }

        if (lines.isEmpty()) return ""

        return buildString {
            for (index in lines.indices) {
                val line = lines[index]
                append(line)
                if (index < lines.lastIndex) {
                    val lastChar = line.last()
                    if (lastChar !in setOf('.', '!', '?', ':', ';', '।')) {
                        append('.')
                    }
                    append(' ')
                }
            }
        }.replace(WHITESPACE_REGEX, " ").trim()
    }

    fun preferredTtsLanguageTag(
        text: String,
        configuredTag: String = "en-IN"
    ): String {
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        return if (hasDevanagari) {
            "hi-IN"
        } else {
            configuredTag.trim().ifEmpty { "en-IN" }
        }
    }

    private fun isSpeechIgnoredSymbol(ch: Char): Boolean {
        val code = ch.code
        return ch == '\uFE0F' ||
            ch == '\uFE0E' ||
            ch == '\u200D' ||
            code in 0x2300..0x23FF ||
            code in 0x2600..0x27BF ||
            code in 0x2B00..0x2BFF
    }
}
