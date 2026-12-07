package com.friendpulse.ai.ai

import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.AppSettings
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.ReplyStyle
import java.util.Locale

/**
 * Selects the best enabled AI agent, reply style, and quiet-hours status for incoming messages.
 */
object AgentRouter {

    private val FALLBACK_BUDDY = AiAgent(
        id = "agent_buddy",
        name = "Buddy",
        emoji = "😊",
        roleSummary = "Warm, supportive everyday friend",
        systemPrompt = "You are Buddy, a warm, caring, and natural friend. Reply like a thoughtful human text message, remember recent conversation history, and keep replies concise and friendly.",
        replyStyle = ReplyStyle.FRIEND,
        customStyleNote = "",
        autoSend = true,
        enabled = true,
        isBuiltIn = true,
        createdAt = 1_000L
    )

    fun selectAgent(
        agents: List<AiAgent>,
        thread: ConversationThread?,
        packageName: String,
        contactName: String,
        incomingText: String,
        defaultAgentId: String
    ): AiAgent {
        val enabledAgents = agents.filter { it.enabled }
        if (enabledAgents.isEmpty()) {
            return FALLBACK_BUDDY
        }

        // 1. Thread-assigned agent takes highest priority if it is enabled.
        val assignedId = thread?.assignedAgentId?.trim().orEmpty()
        if (assignedId.isNotEmpty()) {
            enabledAgents.firstOrNull { it.id == assignedId }?.let { return it }
        }

        val normalizedPackage = packageName.trim().lowercase(Locale.ROOT)
        val normalizedContact = contactName.trim().lowercase(Locale.ROOT)
        val normalizedText = incomingText.trim().lowercase(Locale.ROOT)

        // 2 & 3. Score enabled agents with explicit contact, keyword, or package filters.
        // Non-built-in (custom) agents receive a tie-breaker boost over built-in agents.
        val bestMatch = enabledAgents
            .mapNotNull { agent ->
                scoreRuleMatch(
                    agent = agent,
                    normalizedPackage = normalizedPackage,
                    normalizedContact = normalizedContact,
                    normalizedText = normalizedText
                )?.let { score -> agent to score }
            }
            .maxByOrNull { (_, score) -> score }
            ?.first

        if (bestMatch != null) {
            return bestMatch
        }

        // 4. Configured default agent if enabled.
        val cleanedDefaultId = defaultAgentId.trim()
        if (cleanedDefaultId.isNotEmpty()) {
            enabledAgents.firstOrNull { it.id == cleanedDefaultId }?.let { return it }
        }

        // 5. First enabled agent, or Buddy fallback if none exist.
        return enabledAgents.firstOrNull { it.id == "agent_buddy" } ?: enabledAgents.first()
    }

    fun resolveReplyStyle(
        agent: AiAgent,
        thread: ConversationThread?,
        settings: AppSettings
    ): ReplyStyle {
        thread?.preferredStyle?.let { return it }
        val isUncustomizedDefaultBuddy =
            agent.id == settings.defaultAgentId &&
                agent.id == "agent_buddy" &&
                agent.replyStyle == ReplyStyle.FRIEND
        if (isUncustomizedDefaultBuddy) {
            return settings.defaultStyle
        }
        return agent.replyStyle
    }

    fun isWithinQuietHours(settings: AppSettings, hourOfDay24: Int): Boolean {
        if (!settings.quietHoursEnabled) return false
        val hour = normalizeHour(hourOfDay24)
        val start = normalizeHour(settings.quietStartHour)
        val end = normalizeHour(settings.quietEndHour)
        return when {
            start == end -> false
            start < end -> hour in start until end
            else -> hour >= start || hour < end
        }
    }

    private fun scoreRuleMatch(
        agent: AiAgent,
        normalizedPackage: String,
        normalizedContact: String,
        normalizedText: String
    ): Int? {
        val targetPackages = agent.targetPackages().map { it.lowercase(Locale.ROOT) }
        val contactFilters = agent.contactFilters().map { it.lowercase(Locale.ROOT) }
        val triggerKeywords = agent.triggerKeywords().map { it.lowercase(Locale.ROOT) }

        val hasPackageRule = targetPackages.isNotEmpty()
        val hasContactRule = contactFilters.isNotEmpty()
        val hasKeywordRule = triggerKeywords.isNotEmpty()

        // Unscoped agents do not match as rule-based overrides; they serve via defaultAgentId.
        if (!hasPackageRule && !hasContactRule && !hasKeywordRule) {
            return null
        }

        val packageMatched = if (hasPackageRule) {
            normalizedPackage.isNotEmpty() && targetPackages.any { it == normalizedPackage }
        } else {
            true
        }
        if (!packageMatched) return null

        val contactMatched = if (hasContactRule) {
            normalizedContact.isNotEmpty() && contactFilters.any { filter ->
                normalizedContact == filter || normalizedContact.contains(filter)
            }
        } else {
            false
        }
        if (hasContactRule && !contactMatched) return null

        val keywordMatched = if (hasKeywordRule) {
            normalizedText.isNotEmpty() && triggerKeywords.any { keyword ->
                normalizedText.contains(keyword)
            }
        } else {
            false
        }
        if (hasKeywordRule && !keywordMatched) return null

        var score = 0
        if (contactMatched) score += 40
        if (keywordMatched) score += 30
        if (hasPackageRule) score += 20
        if (!agent.isBuiltIn) score += 10
        return score
    }

    private fun normalizeHour(hour: Int): Int = ((hour % 24) + 24) % 24
}
