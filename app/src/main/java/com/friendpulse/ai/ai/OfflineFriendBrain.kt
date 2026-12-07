package com.friendpulse.ai.ai

import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.ChatMessage
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.model.ReplySuggestions
import java.util.Locale

/**
 * 100% free, zero-API-key deterministic conversational engine and guaranteed fallback.
 */
object OfflineFriendBrain {

    private const val PROVIDER_NAME = "Offline Friend Brain"

    private enum class MessageIntent {
        URGENT,
        WHERE_ARE_YOU,
        CALL_REQUEST,
        AVAILABILITY,
        PLANS_MEETUP,
        WORK_REQUEST,
        THANK_YOU,
        APOLOGY,
        GOOD_MORNING,
        GOOD_NIGHT,
        CHECK_IN,
        CELEBRATION,
        GREETING,
        QUESTION,
        GENERAL
    }

    private data class StyleBundle(
        val friend: String,
        val chill: String,
        val polite: String,
        val witty: String,
        val busy: String
    )

    fun generateAutoReply(
        contactName: String,
        incomingText: String,
        history: List<ChatMessage>,
        agent: AiAgent,
        style: ReplyStyle,
        userDisplayName: String
    ): ReplySuggestions {
        val firstName = extractFirstName(contactName)
        val cleanedIncoming = incomingText.trim()
        val priorHistory = trimTrailingDuplicateIncoming(history, cleanedIncoming)
        val priorMessage = priorHistory.lastOrNull()
        val isMultiPing = priorMessage?.isIncoming == true
        val priorWasAiReply = priorMessage?.let { !it.isIncoming && it.isAiGenerated } == true
        val followUpPrefix = when {
            isMultiPing -> "Just saw your messages! "
            priorWasAiReply -> "Following up — "
            else -> ""
        }

        var intent = detectIntent(cleanedIncoming)
        if (intent == MessageIntent.GENERAL && cleanedIncoming.length <= 16 && priorMessage != null) {
            val priorIntent = detectIntent(priorMessage.text)
            if (priorIntent != MessageIntent.GREETING && priorIntent != MessageIntent.GENERAL) {
                intent = priorIntent
            }
        }

        val topicSnippet = extractTopicSnippet(cleanedIncoming, priorMessage?.text)
        val bundle = buildStyleBundle(
            intent = intent,
            firstName = firstName,
            topicSnippet = topicSnippet,
            followUpPrefix = followUpPrefix,
            userDisplayName = userDisplayName.trim().ifEmpty { "Friend" }
        )

        val customReply = buildCustomAutoReply(
            intent = intent,
            agent = agent,
            firstName = firstName,
            topicSnippet = topicSnippet,
            followUpPrefix = followUpPrefix,
            bundle = bundle
        )

        val primary = when (style) {
            ReplyStyle.FRIEND -> bundle.friend
            ReplyStyle.CHILL -> bundle.chill
            ReplyStyle.POLITE -> bundle.polite
            ReplyStyle.WITTY -> bundle.witty
            ReplyStyle.BUSY -> bundle.busy
            ReplyStyle.CUSTOM -> customReply
        }

        return ReplySuggestions(
            primaryReply = primary,
            friendOption = bundle.friend,
            chillOption = bundle.chill,
            politeOption = bundle.polite,
            providerUsed = PROVIDER_NAME,
            usedFallback = false,
            errorNote = null
        )
    }

    fun generateFriendChatReply(
        userMessage: String,
        agent: AiAgent,
        history: List<FriendChatEntry>,
        referencedThread: ConversationThread?,
        referencedHistory: List<ChatMessage>,
        userDisplayName: String
    ): String {
        val name = extractFirstName(userDisplayName.ifBlank { "Friend" })
        val cleanedMsg = userMessage.trim()
        val lower = cleanedMsg.lowercase(Locale.ROOT)
        val isFirstTurn = history.none { !it.isUser }

        if (referencedThread != null) {
            return buildMemoryAwareFriendReply(
                userMessage = cleanedMsg,
                lower = lower,
                agent = agent,
                thread = referencedThread,
                referencedHistory = referencedHistory,
                userFirstName = name
            )
        }

        val opener = buildPersonaOpener(agent, name, isFirstTurn)
        val prefix = if (opener.isNotEmpty()) "$opener " else ""

        return when {
            containsAny(lower, "stress", "anxious", "overwhelmed", "tired", "exhausted", "burnout", "rough day", "bad day", "sad", "upset", "frustrated") -> {
                "${prefix}That sounds genuinely heavy, and I'm really glad you told me instead of carrying it solo. " +
                    "Want to vent about what triggered it, or should we break down one small thing you can take off your plate right now?"
            }
            containsAny(lower, "excited", "great news", "got the job", "won", "passed", "happy", "amazing", "awesome", "celebrate") -> {
                "${prefix}Yes!! I'm genuinely smiling reading that — huge congrats, $name! " +
                    "You earned that moment. Tell me the best part so I can celebrate with you properly!"
            }
            containsAny(lower, "what can you do", "help me", "how does this work", "who are you") -> {
                "I'm ${agent.emoji} ${agent.name} (${agent.roleSummary.ifBlank { "your AI friend" }}). " +
                    "You can chat with me anytime like a real friend, attach any past WhatsApp/Telegram/SMS thread above so I remember what happened and help you reply, or let me draft replies in Friend, Chill, Polite, Witty, or Busy mode!"
            }
            containsAny(lower, "advice", "should i", "decide", "choice", "confused", "unsure", "what do you think") -> {
                val topic = extractTopicSnippet(cleanedMsg, null)
                val topicText = if (topic.isNotBlank()) "around \"$topic\"" else "with this"
                "${prefix}Let's think through it calmly $topicText. Usually the clearest gut check is: which option protects your energy a week from now? " +
                    "Tell me the two paths you're weighing and I'll give you my honest friend take."
            }
            containsAny(lower, "thank", "thanks", "appreciate") -> {
                "Always got your back, $name! Anytime you want to bounce ideas around or decode a tricky text, I'm right here."
            }
            isPureGreeting(lower) -> {
                if (isFirstTurn) {
                    "Hey $name! ${agent.emoji} Great to catch up with you. How's your day actually going so far — anything on your mind or a chat you want to talk through?"
                } else {
                    "Hey again $name! What's on your mind right now? We can just catch up or attach one of your past chats above."
                }
            }
            cleanedMsg.endsWith("?") -> {
                val snippet = extractTopicSnippet(cleanedMsg, null)
                val ref = if (snippet.isNotBlank()) "about \"$snippet\"" else "about that"
                "${prefix}Good question $ref! Honestly, keeping things simple and honest usually beats overthinking it. " +
                    "Tell me a bit more context behind it and we'll map out the best move together."
            }
            else -> {
                val snippet = extractTopicSnippet(cleanedMsg, null)
                val echo = if (snippet.isNotBlank()) "hearing you talk about \"$snippet\" — " else ""
                "${prefix}I hear you, $name — ${echo}that makes a lot of sense. " +
                    if (agent.replyStyle == ReplyStyle.WITTY) {
                        "Also, give yourself a little credit for handling it with humor. What feels like the next step from here?"
                    } else {
                        "How are you feeling about it right now, and do you want a listening ear or a game plan?"
                    }
            }
        }
    }

    private fun buildMemoryAwareFriendReply(
        userMessage: String,
        lower: String,
        agent: AiAgent,
        thread: ConversationThread,
        referencedHistory: List<ChatMessage>,
        userFirstName: String
    ): String {
        val contact = thread.contactName.trim().ifEmpty { "them" }
        val contactFirst = extractFirstName(contact)
        val app = thread.appName.trim().ifEmpty { "your chat app" }
        val nonBlankHistory = referencedHistory.filter { it.text.isNotBlank() }
        val latestIncoming = nonBlankHistory.lastOrNull { it.isIncoming }
        val latestAny = nonBlankHistory.lastOrNull()
        val preview = latestIncoming?.text?.trim()
            ?: latestAny?.text?.trim()
            ?: thread.lastMessagePreview.trim()

        if (nonBlankHistory.isEmpty() && preview.isBlank()) {
            return "I've got your $app chat with $contact pulled up, $userFirstName, though there aren't any saved messages in it yet. " +
                "Paste what $contactFirst sent or load sample chats, and we'll figure it out together!"
        }

        val countNote = if (nonBlankHistory.isNotEmpty()) "${nonBlankHistory.size} saved message(s)" else "your latest preview"
        val quotedLatest = if (preview.isNotBlank()) "\"${truncateForQuote(preview, 110)}\"" else "their latest update"

        return when {
            containsAny(lower, "summarize", "summary", "recap", "what happened", "catch me up", "context") -> {
                val recentTurns = nonBlankHistory.takeLast(3).joinToString(" | ") { msg ->
                    val who = if (msg.isIncoming) contactFirst else "You"
                    "$who: \"${truncateForQuote(msg.text.trim(), 60)}\""
                }
                buildString {
                    append("Here's the quick recap of your $app thread with $contact ($countNote): ")
                    if (recentTurns.isNotEmpty()) {
                        append("recent flow goes $recentTurns. ")
                    } else {
                        append("the latest message from $contactFirst is $quotedLatest. ")
                    }
                    append("Want me to suggest a reply in Friend, Chill, or Polite tone?")
                }
            }
            containsAny(lower, "reply", "respond", "say back", "what should i say", "draft", "answer") -> {
                val basis = latestIncoming?.text ?: preview
                val suggestions = generateAutoReply(
                    contactName = contact,
                    incomingText = basis.ifBlank { "Hey!" },
                    history = nonBlankHistory,
                    agent = agent,
                    style = agent.replyStyle,
                    userDisplayName = userFirstName
                )
                buildString {
                    append("Looking at $contactFirst's message on $app ($quotedLatest), here are 3 natural ways you could reply:\n")
                    append("• Friend: \"${suggestions.friendOption}\"\n")
                    append("• Chill: \"${suggestions.chillOption}\"\n")
                    append("• Polite: \"${suggestions.politeOption}\"\n")
                    append("Which vibe feels closest to what you want to send, $userFirstName?")
                }
            }
            containsAny(lower, "take", "think", "feel", "vent", "stress", "annoyed", "weird", "tone", "advice") -> {
                val toneRead = when (detectIntent(preview)) {
                    MessageIntent.URGENT -> "sounds urgent on their end, so even a short acknowledgment buys you breathing room"
                    MessageIntent.WORK_REQUEST -> "feels task-focused — keeping boundaries clear and polite will protect your time"
                    MessageIntent.CHECK_IN -> "feels genuinely warm and like they're trying to reconnect"
                    MessageIntent.APOLOGY -> "reads like they're trying to smooth things over"
                    else -> "reads pretty conversational, so you don't need to over-explain"
                }
                "Looking back at your $app chat with $contact, their last message $quotedLatest $toneRead. " +
                    "Take a breath, $userFirstName — how do you want to come across before we send anything?"
            }
            else -> {
                val personaPrefix = if (agent.replyStyle == ReplyStyle.WITTY) {
                    "Okay, looking at the $app receipts with $contact — "
                } else {
                    "I'm looking right at your $app chat with $contact ($countNote) — "
                }
                "${personaPrefix}the latest message is $quotedLatest. " +
                    "If you want, I can summarize the whole thread, give you my honest take, or draft 3 reply styles for $contactFirst. What would help most?"
            }
        }
    }

    private fun buildStyleBundle(
        intent: MessageIntent,
        firstName: String,
        topicSnippet: String,
        followUpPrefix: String,
        userDisplayName: String
    ): StyleBundle {
        val raw = when (intent) {
            MessageIntent.URGENT -> StyleBundle(
                friend = "${followUpPrefix}Hey $firstName, I see this is urgent — give me just a few minutes and I'm on it!",
                chill = "${followUpPrefix}got it $firstName, looking at this right now — gimme a few",
                polite = "${followUpPrefix}Thank you for the urgent heads-up, $firstName. I am looking into this right away and will update you shortly.",
                witty = "${followUpPrefix}Alert received, $firstName! Putting on the cape now — give me a couple minutes to check it out.",
                busy = "Hey $firstName, I'm tied up this exact minute but saw your urgent note — I'll get back to you as soon as I step free."
            )
            MessageIntent.WHERE_ARE_YOU -> StyleBundle(
                friend = "${followUpPrefix}Hey $firstName! Wrapping up right now and heading over shortly — I'll text you as soon as I'm close!",
                chill = "${followUpPrefix}almost ready, heading out soon — catch you in a bit!",
                polite = "${followUpPrefix}Hi $firstName, I am currently wrapping up and will share an update as soon as I'm on my way.",
                witty = "${followUpPrefix}Somewhere between \"leaving in 2 mins\" and actually grabbing my keys — I'll ping you once I'm moving!",
                busy = "Quick heads-up $firstName — still wrapping up here right now, will update you properly as soon as I head out."
            )
            MessageIntent.CALL_REQUEST -> StyleBundle(
                friend = "${followUpPrefix}Hey $firstName! Away from my phone for a quick bit — can I ring you back once I'm free?",
                chill = "${followUpPrefix}can't hop on a call this sec, mind if I call u back in a bit?",
                polite = "${followUpPrefix}Hi $firstName, I am unable to take a call at the moment. May I reach back out to you shortly?",
                witty = "${followUpPrefix}My voice is currently in airplane mode — let me finish up here and I'll ring you back shortly!",
                busy = "Sorry I missed a call, $firstName — currently occupied right now, will call or message you back soon."
            )
            MessageIntent.AVAILABILITY -> StyleBundle(
                friend = "${followUpPrefix}Hey $firstName! In the middle of something right now, though I should free up soon — what's up?",
                chill = "${followUpPrefix}a bit tied up rn, free up soon tho — what's going on?",
                polite = "${followUpPrefix}Hi $firstName, I am currently occupied for a short while, but I should be available later. Feel free to share the details!",
                witty = "${followUpPrefix}Calendar says busy, curiosity says listening — drop what you've got and I'll jump in once I'm free!",
                busy = "Hey $firstName, I'm busy at the moment and away from my phone — I'll let you know as soon as I'm free."
            )
            MessageIntent.PLANS_MEETUP -> StyleBundle(
                friend = "${followUpPrefix}Ooh that sounds awesome, $firstName! Let me check my schedule and confirm with you soon 😊",
                chill = "${followUpPrefix}ooh down in theory! lemme double check my timing and get back to u",
                polite = "${followUpPrefix}That sounds very nice, $firstName! Let me check my schedule and confirm my availability shortly.",
                witty = "${followUpPrefix}You definitely speak my language — let me check my schedule so I don't double-book myself!",
                busy = "Sounds fun, $firstName! Tied up right now so I can't check my calendar yet, I'll follow up soon."
            )
            MessageIntent.WORK_REQUEST -> StyleBundle(
                friend = "${followUpPrefix}Got it $firstName! I'll take a look at that as soon as I get back to my desk and keep you posted.",
                chill = "${followUpPrefix}gotcha, will check on that once I'm back at my screen",
                polite = "${followUpPrefix}Thank you, $firstName. I have noted your request and will review and follow up with you promptly.",
                witty = "${followUpPrefix}On my radar, $firstName! Will tackle it as soon as I'm back at keyboard command.",
                busy = "Hi $firstName, I am currently stepped away from my desk — I will review this and follow up as soon as I return."
            )
            MessageIntent.THANK_YOU -> StyleBundle(
                friend = "${followUpPrefix}Aww anytime, $firstName! Always happy to help you out 😊",
                chill = "${followUpPrefix}anytime $firstName, no worries at all!",
                polite = "${followUpPrefix}You are very welcome, $firstName! Glad I could help — let me know if you need anything else.",
                witty = "${followUpPrefix}All in a day's work — always got your back, $firstName!",
                busy = "You're very welcome, $firstName! Stepped away right now, but glad that helped."
            )
            MessageIntent.APOLOGY -> StyleBundle(
                friend = "${followUpPrefix}Hey, don't even worry about it $firstName — totally all good! 😊",
                chill = "${followUpPrefix}no stress at all $firstName, we're good!",
                polite = "${followUpPrefix}No problem at all, $firstName — thank you for letting me know. Everything is completely fine.",
                witty = "${followUpPrefix}Consider it officially forgiven and forgotten, $firstName — zero worries!",
                busy = "No worries at all, $firstName — I'm tied up right now, we'll catch up properly soon."
            )
            MessageIntent.GOOD_MORNING -> StyleBundle(
                friend = "${followUpPrefix}Good morning $firstName! ☀️ Hope today treats you super kindly — how's your morning starting?",
                chill = "${followUpPrefix}morning $firstName! hope u have a solid day ahead",
                polite = "${followUpPrefix}Good morning, $firstName! Wishing you a productive and pleasant day ahead.",
                witty = "${followUpPrefix}Morning $firstName! Coffee first, conquering the day second — hope yours starts strong!",
                busy = "Good morning $firstName! Jumping into a busy block right now, hope you have a great day and I'll catch up soon."
            )
            MessageIntent.GOOD_NIGHT -> StyleBundle(
                friend = "${followUpPrefix}Goodnight $firstName! 🌙 Get some real rest and sleep well — talk tomorrow!",
                chill = "${followUpPrefix}night $firstName, sleep well!",
                polite = "${followUpPrefix}Good night, $firstName. Wishing you a restful evening — we can catch up tomorrow.",
                witty = "${followUpPrefix}Signing off for dreamland, $firstName — don't let the alarm win tomorrow!",
                busy = "Heading offline for the night, $firstName — talk properly tomorrow!"
            )
            MessageIntent.CHECK_IN -> StyleBundle(
                friend = "${followUpPrefix}Aww hey $firstName!! Really good to hear from you — been thinking of you too! How have things been?",
                chill = "${followUpPrefix}hey $firstName! good hearing from u, doing pretty alright — how've u been?",
                polite = "${followUpPrefix}Hi $firstName, it is lovely to hear from you! I am doing well, thank you — how have you been lately?",
                witty = "${followUpPrefix}Look who remembered I exist! Doing well over here $firstName — spill what's new with you!",
                busy = "Hey $firstName! Really sweet of you to check in — I'm tied up right now, let's catch up properly soon!"
            )
            MessageIntent.CELEBRATION -> StyleBundle(
                friend = "${followUpPrefix}YAY $firstName!! So happy for you!! 🎉 Tell me everything when you get a chance!",
                chill = "${followUpPrefix}ayy congrats $firstName! super happy for u!",
                polite = "${followUpPrefix}Warmest congratulations, $firstName! That is wonderful news — wishing you continued success.",
                witty = "${followUpPrefix}Cue the confetti cannon, $firstName! Huge congrats — saving a high-five for you!",
                busy = "Huge congrats, $firstName!! Tied up right this second, can't wait to hear all about it soon!"
            )
            MessageIntent.GREETING -> StyleBundle(
                friend = "${followUpPrefix}Hey $firstName! 😊 So good to hear from you — how's your day going?",
                chill = "${followUpPrefix}hey $firstName, what's up?",
                polite = "${followUpPrefix}Hello $firstName! Hope you are doing well today. How can I help?",
                witty = "${followUpPrefix}Hey $firstName! You caught ${userDisplayName.ifBlank { "me" }}'s inbox in a good mood — what's the scoop?",
                busy = "Hey $firstName! Just stepped away for a bit — leave a quick note and I'll get right back to you."
            )
            MessageIntent.QUESTION -> {
                val ref = if (topicSnippet.isNotBlank()) " about \"$topicSnippet\"" else ""
                StyleBundle(
                    friend = "${followUpPrefix}Good question$ref, $firstName! Let me check on that properly and get right back to you.",
                    chill = "${followUpPrefix}good q$ref — lemme double check and hit u back soon",
                    polite = "${followUpPrefix}Thank you for asking$ref, $firstName. Let me confirm the details and follow up with you shortly.",
                    witty = "${followUpPrefix}Ooh asking the real questions$ref! Give me a minute to verify so I don't guess wrong.",
                    busy = "Saw your question$ref, $firstName — tied up at the moment, I'll check and reply properly soon."
                )
            }
            MessageIntent.GENERAL -> {
                val ref = if (topicSnippet.isNotBlank()) " (\"$topicSnippet\")" else ""
                StyleBundle(
                    friend = "${followUpPrefix}Got your message$ref, $firstName! Thanks for the update — I'll reply properly in a bit 😊",
                    chill = "${followUpPrefix}saw your text$ref — appreciate the heads-up, catch u shortly",
                    polite = "${followUpPrefix}Thank you for your message$ref, $firstName. I have received it and will respond properly shortly.",
                    witty = "${followUpPrefix}Message landed safely$ref, $firstName! Give me a bit to catch up and reply properly.",
                    busy = "Hey $firstName, thanks for reaching out$ref — I'm occupied right now and will follow up soon."
                )
            }
        }

        return ensureDistinctBundle(raw, firstName)
    }

    private fun buildCustomAutoReply(
        intent: MessageIntent,
        agent: AiAgent,
        firstName: String,
        topicSnippet: String,
        followUpPrefix: String,
        bundle: StyleBundle
    ): String {
        val customNote = agent.customStyleNote.trim()
        val agentName = agent.name.trim().ifEmpty { "Buddy" }
        val ref = if (topicSnippet.isNotBlank()) " on \"$topicSnippet\"" else ""
        val core = when (intent) {
            MessageIntent.URGENT -> "${followUpPrefix}Flagging this right away, $firstName — jumping on it now and will update you shortly."
            MessageIntent.WHERE_ARE_YOU -> "${followUpPrefix}On my radar, $firstName — wrapping up right here and I'll ping you the second I'm heading over."
            MessageIntent.CALL_REQUEST -> "${followUpPrefix}Saw your call note, $firstName — tied up for a few minutes, will ring you back once clear."
            MessageIntent.AVAILABILITY -> "${followUpPrefix}Checking in, $firstName — stepping away briefly right now, drop the details and I'll jump in soon!"
            MessageIntent.PLANS_MEETUP -> "${followUpPrefix}Love that idea, $firstName! Checking my timing and I'll confirm with you soon."
            MessageIntent.WORK_REQUEST -> "${followUpPrefix}Noted$ref, $firstName — reviewing this properly once back at my screen and updating you soon."
            MessageIntent.THANK_YOU -> "${followUpPrefix}Always happy to help, $firstName — glad it made things easier!"
            MessageIntent.APOLOGY -> "${followUpPrefix}Zero worries at all, $firstName — really appreciate the heads-up."
            MessageIntent.GOOD_MORNING -> "${followUpPrefix}Wishing you a bright start today, $firstName — hope it's a great one!"
            MessageIntent.GOOD_NIGHT -> "${followUpPrefix}Rest easy tonight, $firstName — catch up with fresh energy tomorrow!"
            MessageIntent.CHECK_IN -> "${followUpPrefix}So glad you reached out, $firstName — doing well here and would love to hear how you've been!"
            MessageIntent.CELEBRATION -> "${followUpPrefix}Huge cheers for you, $firstName — celebrating this win with you!"
            MessageIntent.GREETING -> "${followUpPrefix}Hey $firstName, lovely catching your message! Everything good on your side?"
            MessageIntent.QUESTION -> "${followUpPrefix}Great point$ref, $firstName — double-checking that now so I give you a solid answer."
            MessageIntent.GENERAL -> "${followUpPrefix}Got your note$ref, $firstName — sending a quick heads-up now and will follow up properly soon."
        }

        val candidate = if (customNote.isNotEmpty()) {
            "$core (${truncateForQuote(customNote, 48)})"
        } else {
            "$core ✨ ($agentName)"
        }

        val others = setOf(bundle.friend, bundle.chill, bundle.polite, bundle.witty, bundle.busy)
        return if (candidate in others) "$candidate [custom]" else candidate
    }

    private fun ensureDistinctBundle(bundle: StyleBundle, firstName: String): StyleBundle {
        val friend = bundle.friend.trim().ifEmpty { "Hey $firstName, got your message — will reply soon!" }
        var chill = bundle.chill.trim().ifEmpty { "gotcha $firstName, hit u back in a bit" }
        var polite = bundle.polite.trim().ifEmpty { "Thank you for reaching out, $firstName. I will respond shortly." }
        var witty = bundle.witty.trim().ifEmpty { "Message received loud and clear, $firstName — back shortly!" }
        var busy = bundle.busy.trim().ifEmpty { "Hey $firstName, currently busy right now — will reply soon." }

        if (chill == friend) chill = "$chill (will text back soon)"
        if (polite == friend || polite == chill) polite = "Hi $firstName, thank you for your message. I will follow up shortly."
        if (witty == friend || witty == chill || witty == polite) witty = "Beep boop—just kidding, real reply coming soon, $firstName!"
        if (busy == friend || busy == chill || busy == polite || busy == witty) {
            busy = "Quick heads-up $firstName: I'm stepped away right now and will follow up soon."
        }
        return StyleBundle(friend = friend, chill = chill, polite = polite, witty = witty, busy = busy)
    }

    private fun buildPersonaOpener(agent: AiAgent, name: String, isFirstTurn: Boolean): String {
        if (!isFirstTurn) return ""
        return when {
            agent.id == "agent_work" || agent.replyStyle == ReplyStyle.POLITE ->
                "Calm and steady here, $name —"
            agent.id == "agent_witty" || agent.replyStyle == ReplyStyle.WITTY ->
                "Reporting in with full friendly energy, $name!"
            agent.id == "agent_focus" || agent.replyStyle == ReplyStyle.BUSY ->
                "Protecting your headspace, $name."
            !agent.isBuiltIn ->
                "${agent.name.trim().ifEmpty { "Your friend" }} checking in for you, $name."
            else ->
                "I'm right here with you, $name."
        }
    }

    private fun detectIntent(text: String): MessageIntent {
        val lower = text.trim().lowercase(Locale.ROOT)
        if (lower.isEmpty()) return MessageIntent.GENERAL

        return when {
            containsAny(lower, "urgent", "asap", "emergency", "911", "immediately", "broken", "stuck", "help me") ->
                MessageIntent.URGENT
            containsAny(lower, "where are you", "where r u", "wya", "eta", "on your way", "omw", "almost here", "you close") ->
                MessageIntent.WHERE_ARE_YOU
            containsAny(lower, "call me", "can i call", "call you", "call u", "hop on a call", "facetime", "give me a call", "ring me") ->
                MessageIntent.CALL_REQUEST
            containsAny(lower, "are you free", "r u free", "you free", "u free", "got a sec", "got a minute", "are you busy", "available", "free today", "free tonight") ->
                MessageIntent.AVAILABILITY
            containsAny(lower, "coffee", "lunch", "dinner", "hangout", "hang out", "meet up", "meetup", "grab ", "movie", "drinks", "this weekend") ->
                MessageIntent.PLANS_MEETUP
            containsAny(lower, "report", "deck", "slides", "document", "spreadsheet", "invoice", "project", "client", "manager", "boss", "meeting", "deadline", "send the", "send me") ->
                MessageIntent.WORK_REQUEST
            containsAny(lower, "thank you", "thanks", "thx", "tysm", "appreciate", "lifesaver", "you rock") ->
                MessageIntent.THANK_YOU
            containsAny(lower, "sorry", "my bad", "apologize", "apologies", "forgive me") ->
                MessageIntent.APOLOGY
            containsAny(lower, "good morning", "morning!", "morning ") || lower == "gm" || lower == "morning" ->
                MessageIntent.GOOD_MORNING
            containsAny(lower, "good night", "goodnight", "sleep well", "sweet dreams") || lower == "gn" ->
                MessageIntent.GOOD_NIGHT
            containsAny(lower, "miss you", "missed you", "how are you", "how r u", "hru", "how've you been", "how have you been", "long time", "checking in", "you okay", "everything okay") ->
                MessageIntent.CHECK_IN
            containsAny(lower, "congrats", "congratulations", "happy birthday", "got the job", "promoted", "passed", "woohoo", "yay!") ->
                MessageIntent.CELEBRATION
            isPureGreeting(lower) ->
                MessageIntent.GREETING
            lower.endsWith("?") || startsWithQuestionWord(lower) ->
                MessageIntent.QUESTION
            else ->
                MessageIntent.GENERAL
        }
    }

    private fun isPureGreeting(lower: String): Boolean {
        val stripped = lower.trimEnd('!', '.', '?', ' ')
        return stripped in setOf("hi", "hey", "heyy", "heyyy", "hello", "yo", "sup", "hola", "hiya", "hey there", "hi there")
    }

    private fun startsWithQuestionWord(lower: String): Boolean {
        val prefixes = listOf("what ", "when ", "where ", "why ", "how ", "who ", "can ", "could ", "would ", "will ", "did ", "do ", "are ", "is ")
        return prefixes.any { lower.startsWith(it) }
    }

    private fun containsAny(haystack: String, vararg needles: String): Boolean =
        needles.any { haystack.contains(it) }

    private fun trimTrailingDuplicateIncoming(history: List<ChatMessage>, incomingText: String): List<ChatMessage> {
        if (history.isEmpty()) return history
        val last = history.last()
        return if (last.isIncoming && last.text.trim() == incomingText) {
            history.dropLast(1)
        } else {
            history
        }
    }

    private fun extractFirstName(fullName: String): String {
        val cleaned = fullName.trim()
        if (cleaned.isEmpty()) return "there"
        return cleaned.split(Regex("\\s+")).firstOrNull()?.ifEmpty { "there" } ?: "there"
    }

    private fun extractTopicSnippet(primaryText: String, fallbackText: String?): String {
        val candidate = primaryText.trim().ifEmpty { fallbackText?.trim().orEmpty() }
        if (candidate.isEmpty()) return ""
        val singleLine = candidate.replace(Regex("\\s+"), " ").trim()
        return if (singleLine.length <= 42) singleLine else singleLine.take(39).trimEnd() + "..."
    }

    private fun truncateForQuote(text: String, maxChars: Int): String {
        val safeMax = maxChars.coerceAtLeast(4)
        val singleLine = text.replace(Regex("\\s+"), " ").trim()
        return if (singleLine.length <= safeMax) singleLine else singleLine.take(safeMax - 3).trimEnd() + "..."
    }
}
