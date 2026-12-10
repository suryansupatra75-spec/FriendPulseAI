package com.friendpulse.ai.ai

import java.util.Locale

sealed class ScreenCommand {
    data class OpenApp(val appQuery: String) : ScreenCommand()
    data class SearchInApp(val appQuery: String?, val searchQuery: String) : ScreenCommand()
    data class TypeText(val text: String, val submit: Boolean = false) : ScreenCommand()
    data class TapTarget(val targetText: String) : ScreenCommand()
    data class Scroll(val direction: String) : ScreenCommand()
    data class GlobalNav(val action: String) : ScreenCommand()
    data object ReadScreen : ScreenCommand()
}

/**
 * Pure-Kotlin parser for natural English and Hinglish device screen control commands
 * (open apps, search inside apps, type text, tap UI labels, scroll, global nav, read screen).
 * Defers messaging commands (e.g. "reply to Maya...", "tell Rahul...") to DirectReplyParser.
 */
object ScreenActionParser {

    private val WHITESPACE_REGEX = Regex("\\s+")

    private val OPEN_AND_SEARCH_ENGLISH_REGEX = Regex(
        """^(?:please\s+)?(?:open|launch|start)\s+(.+?)\s+(?:and|&|then)\s+(?:search(?:\s+for)?|find|look\s+up)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val OPEN_AND_SEARCH_HINGLISH_REGEX = Regex(
        """^(.+?)\s+(?:kholo|open\s+karo)\s+(?:aur|and)\s+(.+?)\s+(?:search\s+karo|search|dhundo)$""",
        RegexOption.IGNORE_CASE
    )

    private val SEARCH_ON_APP_REGEX = Regex(
        """^(?:please\s+)?(?:search(?:\s+for)?|find|look\s+up)\s+(.+?)\s+(?:on|in)\s+([a-zA-Z0-9 ._-]{2,40})$""",
        RegexOption.IGNORE_CASE
    )

    private val SEARCH_DIRECT_REGEX = Regex(
        """^(?:please\s+)?search(?:\s+for)?\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val OPEN_APP_ENGLISH_REGEX = Regex(
        """^(?:please\s+)?(?:open|launch|start)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val OPEN_APP_HINGLISH_REGEX = Regex(
        """^(.+?)\s+(?:kholo|khol\s+do|open\s+karo)$""",
        RegexOption.IGNORE_CASE
    )

    private val TYPE_TEXT_REGEX = Regex(
        """^(?:please\s+)?(?:type|write|enter|likho|likh\s+do)\s+(.+)$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val TAP_ENGLISH_REGEX = Regex(
        """^(?:please\s+)?(?:tap(?:\s+on)?|click(?:\s+on)?|press|hit|select)\s+(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val TAP_HINGLISH_REGEX = Regex(
        """^(.+?)\s+(?:pe\s+click\s+karo|par\s+click\s+karo|pe\s+tap\s+karo|dabao)$""",
        RegexOption.IGNORE_CASE
    )

    private val SCROLL_REGEX = Regex(
        """^(?:please\s+)?(?:scroll|swipe)\s+(down|up|left|right|niche|neeche|upar|oopar)$""",
        RegexOption.IGNORE_CASE
    )

    private val SCROLL_HINGLISH_REGEX = Regex(
        """^(niche|neeche|upar|oopar)\s+(?:scroll\s+karo|jao)$""",
        RegexOption.IGNORE_CASE
    )

    private val READ_SCREEN_PHRASES = setOf(
        "what is on my screen",
        "what's on my screen",
        "whats on my screen",
        "read my screen",
        "read screen",
        "describe my screen",
        "describe screen",
        "check my screen",
        "check screen",
        "screen pe kya hai",
        "screen par kya hai",
        "mere screen pe kya hai"
    )

    private val NON_APP_OPEN_TARGETS = setOf(
        "recents", "recent apps", "notifications", "notification shade", "ai reply report", "reply report"
    )

    fun parse(userText: String): ScreenCommand? {
        val cleaned = userText.trim()
        if (cleaned.isEmpty()) return null

        // Never hijack messaging commands handled by DirectReplyParser.
        if (DirectReplyParser.parseDirectReply(cleaned) != null) {
            return null
        }

        val commandText = cleaned.trimEnd('?', '!', '.').trim()
        if (commandText.isEmpty()) return null

        val lower = commandText.lowercase(Locale.ROOT)
            .replace(WHITESPACE_REGEX, " ")
            .trim()

        // 1. Read screen
        if (lower in READ_SCREEN_PHRASES) {
            return ScreenCommand.ReadScreen
        }

        // 2. Global navigation
        parseGlobalNav(lower)?.let { return it }

        // 3. Scroll
        parseScroll(lower)?.let { return it }

        // 4. Search inside an app ("open YouTube and search lofi music" / "search lofi music on YouTube")
        OPEN_AND_SEARCH_ENGLISH_REGEX.matchEntire(commandText)?.let { match ->
            val app = match.groupValues[1].trim()
            val query = stripOuterQuotes(match.groupValues[2].trim())
            if (app.isNotEmpty() && query.isNotEmpty()) {
                return ScreenCommand.SearchInApp(appQuery = app, searchQuery = query)
            }
        }
        OPEN_AND_SEARCH_HINGLISH_REGEX.matchEntire(commandText)?.let { match ->
            val app = match.groupValues[1].trim()
            val query = stripOuterQuotes(match.groupValues[2].trim())
            if (app.isNotEmpty() && query.isNotEmpty()) {
                return ScreenCommand.SearchInApp(appQuery = app, searchQuery = query)
            }
        }
        SEARCH_ON_APP_REGEX.matchEntire(commandText)?.let { match ->
            val query = stripOuterQuotes(match.groupValues[1].trim())
            val app = match.groupValues[2].trim()
            if (query.isNotEmpty() && app.isNotEmpty()) {
                return ScreenCommand.SearchInApp(appQuery = app, searchQuery = query)
            }
        }
        SEARCH_DIRECT_REGEX.matchEntire(commandText)?.let { match ->
            val query = stripOuterQuotes(match.groupValues[1].trim())
            if (query.isNotEmpty()) {
                return ScreenCommand.SearchInApp(appQuery = null, searchQuery = query)
            }
        }

        // 5. Open app
        OPEN_APP_ENGLISH_REGEX.matchEntire(commandText)?.let { match ->
            val app = match.groupValues[1].trim()
            if (app.isNotEmpty() && app.lowercase(Locale.ROOT) !in NON_APP_OPEN_TARGETS) {
                return ScreenCommand.OpenApp(app)
            }
        }
        OPEN_APP_HINGLISH_REGEX.matchEntire(commandText)?.let { match ->
            val app = match.groupValues[1].trim()
            if (app.isNotEmpty() && app.lowercase(Locale.ROOT) !in NON_APP_OPEN_TARGETS) {
                return ScreenCommand.OpenApp(app)
            }
        }

        // 6. Tap / Click target
        TAP_ENGLISH_REGEX.matchEntire(commandText)?.let { match ->
            val target = stripOuterQuotes(match.groupValues[1].trim())
            if (target.isNotEmpty()) {
                return ScreenCommand.TapTarget(target)
            }
        }
        TAP_HINGLISH_REGEX.matchEntire(commandText)?.let { match ->
            val target = stripOuterQuotes(match.groupValues[1].trim())
            if (target.isNotEmpty()) {
                return ScreenCommand.TapTarget(target)
            }
        }

        // 7. Type text
        TYPE_TEXT_REGEX.matchEntire(cleaned)?.let { match ->
            var textToType = stripOuterQuotes(match.groupValues[1].trim())
            var submit = false
            val lowerText = textToType.lowercase(Locale.ROOT)
            when {
                lowerText.endsWith(" and send") -> {
                    textToType = textToType.dropLast(" and send".length).trim()
                    submit = true
                }
                lowerText.endsWith(" and search") -> {
                    textToType = textToType.dropLast(" and search".length).trim()
                    submit = true
                }
                lowerText.endsWith(" and submit") -> {
                    textToType = textToType.dropLast(" and submit".length).trim()
                    submit = true
                }
            }
            if (textToType.isNotEmpty()) {
                return ScreenCommand.TypeText(text = textToType, submit = submit)
            }
        }

        return null
    }

    private fun parseGlobalNav(lower: String): ScreenCommand.GlobalNav? {
        return when (lower) {
            "go back", "back", "navigate back", "press back", "peeche jao", "piche jao", "wapas jao" ->
                ScreenCommand.GlobalNav("back")
            "go home", "home screen", "press home", "home pe jao", "go to home" ->
                ScreenCommand.GlobalNav("home")
            "open recents", "recents", "recent apps", "show recents", "switch apps" ->
                ScreenCommand.GlobalNav("recents")
            "open notifications", "show notifications", "pull down notifications", "notification shade" ->
                ScreenCommand.GlobalNav("notifications")
            else -> null
        }
    }

    private fun parseScroll(lower: String): ScreenCommand.Scroll? {
        SCROLL_REGEX.matchEntire(lower)?.let { match ->
            return ScreenCommand.Scroll(normalizeDirection(match.groupValues[1]))
        }
        SCROLL_HINGLISH_REGEX.matchEntire(lower)?.let { match ->
            return ScreenCommand.Scroll(normalizeDirection(match.groupValues[1]))
        }
        return null
    }

    private fun normalizeDirection(raw: String): String {
        return when (raw.trim().lowercase(Locale.ROOT)) {
            "up", "upar", "oopar" -> "up"
            "left" -> "left"
            "right" -> "right"
            else -> "down"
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
}
