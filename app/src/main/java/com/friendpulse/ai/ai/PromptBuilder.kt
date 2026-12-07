package com.friendpulse.ai.ai

import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.AppSettings
import com.friendpulse.ai.model.ChatMessage
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.model.ReplyStyle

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
        thread: ConversationThread
    ): String {
        val displayName = settings.userDisplayName.trim().ifEmpty { "Friend" }
        val userNotes = settings.userPersonaNotes.trim()
        val agentSystem = agent.systemPrompt.trim()
        val customNote = agent.customStyleNote.trim()
        val chatKind = if (thread.isGroup) "group chat" else "direct 1-on-1 chat"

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
            appendLine()
            appendLine("Guidelines:")
            appendLine("- Sound completely human, warm, and natural like a real text message — never robotic or wordy.")
            appendLine("- Match the language of the incoming message when clear.")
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

        return buildString {
            appendLine("App: $safeApp")
            appendLine("Contact: $safeContact")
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
            appendLine("Return ONLY a valid JSON object (no extra prose) with these exact 4 string keys:")
            appendLine("{")
            appendLine("  \"primary\": \"Best reply matching the active agent persona and reply style\",")
            appendLine("  \"friend\": \"Warm, supportive close-friend style option\",")
            appendLine("  \"chill\": \"Short, relaxed, laid-back option\",")
            appendLine("  \"polite\": \"Respectful, clear, courteous option\"")
            append("}")
        }.trim()
    }

    fun buildFriendChatSystemPrompt(
        settings: AppSettings,
        agent: AiAgent,
        referencedThread: ConversationThread?,
        referencedHistory: List<ChatMessage>
    ): String {
        val displayName = settings.userDisplayName.trim().ifEmpty { "Friend" }
        val userNotes = settings.userPersonaNotes.trim()
        val agentSystem = agent.systemPrompt.trim()
        val customNote = agent.customStyleNote.trim()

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
            appendLine("Be empathetic, honest, encouraging, and conversational. Help $displayName talk things through, reflect, laugh, or craft great replies without sounding stiff or preachy.")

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
        }.trim()
    }

    fun buildFriendChatMessagesList(
        friendHistory: List<FriendChatEntry>,
        userMessage: String
    ): List<Pair<String, String>> {
        val cleanedUserMessage = userMessage.trim()
        val entries = friendHistory
            .filter { it.text.isNotBlank() }
            .takeLast(MAX_FRIEND_CHAT_HISTORY)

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
}
