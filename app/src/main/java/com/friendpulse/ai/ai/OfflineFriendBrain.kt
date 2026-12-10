package com.friendpulse.ai.ai

import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.ChatMessage
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.model.ReplyLanguageMode
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.model.ReplySuggestions
import java.util.Locale

/**
 * 100% free, zero-API-key deterministic conversational engine and guaranteed fallback
 * with context-aware English, Hinglish (Roman Hindi), and Hindi (Devanagari) replies.
 */
object OfflineFriendBrain {

    private const val PROVIDER_NAME = "Offline Friend Brain"

    private enum class MessageIntent {
        URGENT,
        WHERE_ARE_YOU,
        WHAT_DOING,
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
        val busy: String,
        val customBase: String
    )

    fun generateAutoReply(
        contactName: String,
        incomingText: String,
        history: List<ChatMessage>,
        agent: AiAgent,
        style: ReplyStyle,
        userDisplayName: String,
        languageMode: ReplyLanguageMode = ReplyLanguageMode.AUTO_DETECT
    ): ReplySuggestions {
        val firstName = extractFirstName(contactName)
        val cleanedIncoming = incomingText.trim()
        val priorHistory = trimTrailingDuplicateIncoming(history, cleanedIncoming)
        val priorMessage = priorHistory.lastOrNull()
        val isMultiPing = priorMessage?.isIncoming == true
        val priorWasAiReply = priorMessage?.let { !it.isIncoming && it.isAiGenerated } == true

        var intent = detectIntent(cleanedIncoming)
        if (intent == MessageIntent.GENERAL && cleanedIncoming.length <= 16 && priorMessage != null) {
            val priorIntent = detectIntent(priorMessage.text)
            if (priorIntent != MessageIntent.GREETING && priorIntent != MessageIntent.GENERAL) {
                intent = priorIntent
            }
        }

        val targetLang = resolveTargetLanguage(
            languageMode = languageMode,
            text = cleanedIncoming,
            history = history
        )

        val bundle = when (targetLang) {
            DetectedLanguage.HINGLISH -> buildHinglishBundle(
                intent = intent,
                firstName = firstName,
                isMultiPing = isMultiPing
            )
            DetectedLanguage.HINDI_DEVANAGARI -> buildHindiDevanagariBundle(
                intent = intent,
                firstName = firstName,
                isMultiPing = isMultiPing
            )
            DetectedLanguage.ENGLISH,
            DetectedLanguage.OTHER -> buildEnglishBundle(
                intent = intent,
                firstName = firstName,
                isMultiPing = isMultiPing,
                priorWasAiReply = priorWasAiReply,
                userDisplayName = userDisplayName.trim().ifEmpty { "Friend" }
            )
        }

        val customReply = buildCustomAutoReply(bundle.customBase, agent, bundle)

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
        userDisplayName: String,
        languageMode: ReplyLanguageMode = ReplyLanguageMode.AUTO_DETECT,
        recentAutomationDigest: String = ""
    ): String {
        val name = extractFirstName(userDisplayName.ifBlank { "Friend" })
        val cleanedMsg = userMessage.trim()
        val lower = cleanedMsg.lowercase(Locale.ROOT)
        val isFirstTurn = history.none { !it.isUser }
        val targetLang = resolveTargetLanguage(languageMode, cleanedMsg, referencedHistory)

        if (referencedThread != null) {
            return buildMemoryAwareFriendReply(
                lower = lower,
                agent = agent,
                thread = referencedThread,
                referencedHistory = referencedHistory,
                userFirstName = name,
                friendLanguage = targetLang,
                languageMode = languageMode
            )
        }

        val cleanedDigest = recentAutomationDigest.trim()
        if (cleanedDigest.isNotEmpty() && isAutomationDigestQuestion(lower)) {
            buildDigestMemoryReply(
                lower = lower,
                digest = cleanedDigest,
                userFirstName = name,
                targetLang = targetLang
            )?.let { return it }
        }

        return when (targetLang) {
            DetectedLanguage.HINGLISH -> buildHinglishFriendChatReply(
                cleanedMsg = cleanedMsg,
                lower = lower,
                agent = agent,
                userFirstName = name,
                isFirstTurn = isFirstTurn
            )
            DetectedLanguage.HINDI_DEVANAGARI -> buildHindiFriendChatReply(
                cleanedMsg = cleanedMsg,
                lower = lower,
                agent = agent,
                userFirstName = name,
                isFirstTurn = isFirstTurn
            )
            DetectedLanguage.ENGLISH,
            DetectedLanguage.OTHER -> buildEnglishFriendChatReply(
                cleanedMsg = cleanedMsg,
                lower = lower,
                agent = agent,
                userFirstName = name,
                isFirstTurn = isFirstTurn
            )
        }
    }

    private fun resolveTargetLanguage(
        languageMode: ReplyLanguageMode,
        text: String,
        history: List<ChatMessage>
    ): DetectedLanguage {
        return when (languageMode) {
            ReplyLanguageMode.ENGLISH -> DetectedLanguage.ENGLISH
            ReplyLanguageMode.HINDI -> DetectedLanguage.HINDI_DEVANAGARI
            ReplyLanguageMode.HINGLISH -> DetectedLanguage.HINGLISH
            ReplyLanguageMode.AUTO_DETECT -> MessageAnalyzer.detectLanguage(text, history)
        }
    }

    private fun buildEnglishFriendChatReply(
        cleanedMsg: String,
        lower: String,
        agent: AiAgent,
        userFirstName: String,
        isFirstTurn: Boolean
    ): String {
        val opener = buildPersonaOpener(agent, userFirstName, isFirstTurn)
        val prefix = if (opener.isNotEmpty()) "$opener " else ""

        return when {
            containsAny(lower, "stress", "anxious", "overwhelmed", "tired", "exhausted", "burnout", "rough day", "bad day", "sad", "upset", "frustrated") -> {
                "${prefix}That sounds genuinely heavy, and I'm really glad you told me instead of carrying it solo. " +
                    "Want to vent about what triggered it, or should we break down one small thing you can take off your plate right now?"
            }
            containsAny(lower, "excited", "great news", "got the job", "won", "passed", "happy", "amazing", "awesome", "celebrate") -> {
                "${prefix}Yes!! I'm genuinely smiling reading that — huge congrats, $userFirstName! " +
                    "You earned that moment. Tell me the best part so I can celebrate with you properly!"
            }
            containsAny(lower, "what can you do", "help me", "how does this work", "who are you") -> {
                "I'm ${agent.emoji} ${agent.name} (${agent.roleSummary.ifBlank { "your AI friend" }}). " +
                    "You can chat with me anytime like a real friend, attach any past WhatsApp/Telegram/Instagram/SMS thread above so I remember what happened and help you reply in English, Hindi, or Hinglish!"
            }
            containsAny(lower, "advice", "should i", "decide", "choice", "confused", "unsure", "what do you think") -> {
                "${prefix}Let's think through it calmly together. Usually the clearest gut check is: which option protects your peace and energy a week from now? " +
                    "Tell me the two paths you're weighing and I'll give you my honest friend take."
            }
            containsAny(lower, "thank", "thanks", "appreciate") -> {
                "Always got your back, $userFirstName! Anytime you want to bounce ideas around or decode a tricky text, I'm right here."
            }
            isPureGreeting(lower) -> {
                if (isFirstTurn) {
                    "Hey $userFirstName! ${agent.emoji} Great to catch up with you. How's your day actually going so far — anything on your mind or a chat you want to talk through?"
                } else {
                    "Hey again $userFirstName! What's on your mind right now? We can just catch up or attach one of your past chats above."
                }
            }
            cleanedMsg.endsWith("?") -> {
                "${prefix}Good question! Honestly, keeping things direct and honest usually beats overthinking it. " +
                    "Tell me a bit more of the backstory and we'll map out the best move together."
            }
            else -> {
                "${prefix}I hear you, $userFirstName — that makes a lot of sense. " +
                    if (agent.replyStyle == ReplyStyle.WITTY) {
                        "Give yourself a little credit for handling it with humor too. What feels like the next step from here?"
                    } else {
                        "How are you feeling about it right now, and do you want a listening ear or a game plan?"
                    }
            }
        }
    }

    private fun buildHinglishFriendChatReply(
        cleanedMsg: String,
        lower: String,
        agent: AiAgent,
        userFirstName: String,
        isFirstTurn: Boolean
    ): String {
        val intro = if (isFirstTurn) "Haan $userFirstName! ${agent.emoji} " else ""
        return when {
            containsAny(lower, "stress", "tension", "thak", "pareshan", "udaas", "mood off", "tired", "sad", "bekar") -> {
                "${intro}Arre yaar, sun ke lag raha hai aaj din thoda heavy raha. Dil halka karna hai toh poori baat bata, ya chaho toh saath me solution nikalte hai."
            }
            containsAny(lower, "khush", "mast", "badhiya", "party", "jeeta", "selection", "congrats", "happy") -> {
                "${intro}Wah bhai wah!! Bahut badiya khabar hai yaar — dil se badhai $userFirstName! Poori story suna ab!"
            }
            containsAny(lower, "kya kar sakte", "help", "kaun ho") -> {
                "Main ${agent.emoji} ${agent.name} hu, tera AI dost! Tu mujhse normal dost ki tarah baat kar sakta hai, ya upar koi purani chat attach karke pooch sakta hai ki kya reply bhejna best rahega."
            }
            containsAny(lower, "kya karu", "advice", "soch", "bata", "batao", "samajh nahi", "confused") -> {
                "${intro}Chill kar $userFirstName, aaram se sochte hai. Dono options me se jo tere peace of mind ke liye better hai wahi sahi rahega — detail bata, milke decide karte hai."
            }
            containsAny(lower, "shukriya", "thanks", "thank") -> {
                "Arre koi baat nahi $userFirstName, hamesha saath hu! Jab bhi kisi message pe atak jaye, bas pooch lena."
            }
            isPureGreeting(lower) -> {
                "Hey $userFirstName! ${agent.emoji} Sab badhiya? Bata aaj kya scene hai, bas baatein karni hai ya kisi chat ka reply sochna hai?"
            }
            cleanedMsg.endsWith("?") -> {
                "${intro}Achha sawaal hai yaar! Seedha aur honest approach rakhna best rehta hai — thoda aur context bata toh aur sahi idea du."
            }
            else -> {
                "${intro}Samajh sakta hu $userFirstName — tu bilkul sahi soch raha hai. Bata aage kya plan hai, ya bas chill baatein karni hai?"
            }
        }
    }

    private fun buildHindiFriendChatReply(
        cleanedMsg: String,
        lower: String,
        agent: AiAgent,
        userFirstName: String,
        isFirstTurn: Boolean
    ): String {
        val intro = if (isFirstTurn) "नमस्ते $userFirstName! ${agent.emoji} " else ""
        return when {
            containsAny(lower, "तनाव", "थक", "थकान", "परेशान", "उदास", "दुखी", "बुरा") -> {
                "${intro}लगता है आज दिन थोड़ा भारी रहा। मन हल्का करना हो तो पूरी बात बताओ, मैं ध्यान से सुन रहा हूँ।"
            }
            containsAny(lower, "खुश", "बधाई", "मस्त", "बढ़िया", "जीत") -> {
                "${intro}वाह, यह सुनकर बहुत अच्छा लगा! दिल से बधाई $userFirstName — पूरी बात बताओ!"
            }
            containsAny(lower, "सलाह", "समझ", "क्या करूँ", "बताओ") -> {
                "${intro}शांत मन से सोचते हैं $userFirstName। जो फैसला तुम्हारे सुकून के लिए बेहतर हो वही सही है — पूरी बात बताओ, मिलकर तय करते हैं।"
            }
            containsAny(lower, "शुक्रिया", "धन्यवाद") -> {
                "हमेशा साथ हूँ $userFirstName! जब भी बात करनी हो या किसी मैसेज का जवाब सोचना हो, बेझिझक पूछना।"
            }
            isPureGreeting(lower) -> {
                "नमस्ते $userFirstName! ${agent.emoji} कैसे हो? बताओ आज क्या बात करनी है या किसी चैट का जवाब सोचना है?"
            }
            cleanedMsg.endsWith("?") -> {
                "${intro}अच्छा सवाल है! थोड़ा और संदर्भ बताओ ताकि मैं तुम्हें बिल्कुल सही सुझाव दे सकूँ।"
            }
            else -> {
                "${intro}मैं समझ सकता हूँ $userFirstName। अभी तुम इस बारे में कैसा महसूस कर रहे हो — क्या आगे की योजना बनानी है?"
            }
        }
    }

    private fun buildMemoryAwareFriendReply(
        lower: String,
        agent: AiAgent,
        thread: ConversationThread,
        referencedHistory: List<ChatMessage>,
        userFirstName: String,
        friendLanguage: DetectedLanguage,
        languageMode: ReplyLanguageMode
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
            return when (friendLanguage) {
                DetectedLanguage.HINGLISH ->
                    "$app pe $contact wali chat khuli hai $userFirstName, par abhi usme purane messages save nahi hai. Unka text bhej ya sample chats load kar, phir saath me dekhte hai!"
                DetectedLanguage.HINDI_DEVANAGARI ->
                    "$app पर $contact की चैट जुड़ी है $userFirstName, लेकिन अभी उसमें कोई सहेजा गया संदेश नहीं है।"
                else ->
                    "I've got your $app chat with $contact pulled up, $userFirstName, though there aren't any saved messages in it yet. " +
                        "Paste what $contactFirst sent or load sample chats, and we'll figure it out together!"
            }
        }

        val quotedLatest = if (preview.isNotBlank()) "\"${truncateForQuote(preview, 110)}\"" else "their latest update"
        val replyBasis = latestIncoming?.text ?: preview
        val isReplyRequest = containsAny(
            lower,
            "reply", "respond", "say back", "what should i say", "draft", "answer",
            "kya bolu", "kya likhu", "reply du", "jawab", "जवाब", "क्या लिखूं", "क्या बोलूं"
        )
        val isSummaryRequest = containsAny(
            lower,
            "summarize", "summary", "recap", "what happened", "catch me up", "context",
            "kya hua", "short me", "बताना क्या हुआ", "सारांश"
        )
        val isTakeRequest = containsAny(
            lower,
            "take", "think", "feel", "vent", "stress", "annoyed", "weird", "tone", "advice",
            "kya lagta", "matlab", "कैसा लगा", "सलाह"
        )

        if (isReplyRequest) {
            val suggestions = generateAutoReply(
                contactName = contact,
                incomingText = replyBasis.ifBlank { "Hey!" },
                history = nonBlankHistory,
                agent = agent,
                style = agent.replyStyle,
                userDisplayName = userFirstName,
                languageMode = languageMode
            )
            return when (friendLanguage) {
                DetectedLanguage.HINGLISH -> buildString {
                    append("$app pe $contactFirst ka message ($quotedLatest) dekh ke ye 3 natural replies bhej sakte ho:\n")
                    append("• Friend: \"${suggestions.friendOption}\"\n")
                    append("• Chill: \"${suggestions.chillOption}\"\n")
                    append("• Polite: \"${suggestions.politeOption}\"\n")
                    append("Kaunsa vibe sabse sahi lag raha hai $userFirstName?")
                }
                DetectedLanguage.HINDI_DEVANAGARI -> buildString {
                    append("$app पर $contactFirst के संदेश ($quotedLatest) के लिए ये 3 जवाब भेजे जा सकते हैं:\n")
                    append("• Friend: \"${suggestions.friendOption}\"\n")
                    append("• Chill: \"${suggestions.chillOption}\"\n")
                    append("• Polite: \"${suggestions.politeOption}\"\n")
                    append("इनमें से कौन-सा अंदाज सबसे सही लग रहा है $userFirstName?")
                }
                else -> buildString {
                    append("Looking at $contactFirst's message on $app ($quotedLatest), here are 3 natural ways you could reply:\n")
                    append("• Friend: \"${suggestions.friendOption}\"\n")
                    append("• Chill: \"${suggestions.chillOption}\"\n")
                    append("• Polite: \"${suggestions.politeOption}\"\n")
                    append("Which vibe feels closest to what you want to send, $userFirstName?")
                }
            }
        }

        if (isSummaryRequest) {
            val recentTurns = nonBlankHistory.takeLast(3).joinToString(" | ") { msg ->
                val who = if (msg.isIncoming) contactFirst else "You"
                "$who: \"${truncateForQuote(msg.text.trim(), 60)}\""
            }
            val countNote = if (nonBlankHistory.isNotEmpty()) "${nonBlankHistory.size} saved message(s)" else "your latest preview"
            return when (friendLanguage) {
                DetectedLanguage.HINGLISH ->
                    "$app pe $contact ke saath chat ka quick recap ($countNote): " +
                        (if (recentTurns.isNotEmpty()) "$recentTurns. " else "aakhiri message $quotedLatest tha. ") +
                        "Chaho toh Friend, Chill ya Polite reply suggest kar du?"
                DetectedLanguage.HINDI_DEVANAGARI ->
                    "$app पर $contact के साथ चैट का सारांश ($countNote): " +
                        (if (recentTurns.isNotEmpty()) "$recentTurns। " else "आखिरी संदेश $quotedLatest था। ") +
                        "क्या मैं इसके लिए जवाब सुझाऊँ?"
                else -> buildString {
                    append("Here's the quick recap of your $app thread with $contact ($countNote): ")
                    if (recentTurns.isNotEmpty()) {
                        append("recent flow goes $recentTurns. ")
                    } else {
                        append("the latest message from $contactFirst is $quotedLatest. ")
                    }
                    append("Want me to suggest a reply in Friend, Chill, or Polite tone?")
                }
            }
        }

        if (isTakeRequest) {
            return when (friendLanguage) {
                DetectedLanguage.HINGLISH ->
                    "$app pe $contact ka last text $quotedLatest padh ke lagta hai wo seedha baat kar rahe hai. " +
                        "Zyada overthink mat kar $userFirstName — tu kis tone me reply dena chahega?"
                DetectedLanguage.HINDI_DEVANAGARI ->
                    "$app पर $contact का आखिरी संदेश $quotedLatest पढ़कर लगता है कि वे सहज बात कर रहे हैं। आप किस अंदाज में जवाब देना चाहेंगे?"
                else -> {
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
            }
        }

        val countNote = if (nonBlankHistory.isNotEmpty()) "${nonBlankHistory.size} saved message(s)" else "your latest preview"
        return when (friendLanguage) {
            DetectedLanguage.HINGLISH ->
                "Main $app pe $contact wali chat ($countNote) dekh raha hu — unka latest text $quotedLatest hai. " +
                    "Bata summary chahiye, honest advice, ya 3 reply options?"
            DetectedLanguage.HINDI_DEVANAGARI ->
                "मैं $app पर $contact की चैट ($countNote) देख रहा हूँ — उनका आखिरी संदेश $quotedLatest है। बताइए, सारांश दूँ या जवाब सुझाऊँ?"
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

    private fun buildEnglishBundle(
        intent: MessageIntent,
        firstName: String,
        isMultiPing: Boolean,
        priorWasAiReply: Boolean,
        userDisplayName: String
    ): StyleBundle {
        val followUpPrefix = when {
            isMultiPing -> "Just saw your messages! "
            priorWasAiReply -> "Following up — "
            else -> ""
        }

        val raw = when (intent) {
            MessageIntent.URGENT -> StyleBundle(
                friend = "${followUpPrefix}Hey $firstName, I see this is urgent — give me just a few minutes and I'm on it!",
                chill = "${followUpPrefix}got it $firstName, looking at this right now — gimme a few",
                polite = "${followUpPrefix}Thank you for the urgent heads-up, $firstName. I am looking into this right away and will update you shortly.",
                witty = "${followUpPrefix}Alert received, $firstName! Putting on the cape now — give me a couple minutes to check it out.",
                busy = "Hey $firstName, I'm tied up this exact minute but saw your urgent note — I'll get back to you as soon as I step free.",
                customBase = "${followUpPrefix}Flagging this right away, $firstName — jumping on it now and will update you shortly."
            )
            MessageIntent.WHERE_ARE_YOU -> StyleBundle(
                friend = "${followUpPrefix}Hey $firstName! Wrapping up right now and heading over shortly — I'll text you as soon as I'm close!",
                chill = "${followUpPrefix}almost ready, heading out soon — catch you in a bit!",
                polite = "${followUpPrefix}Hi $firstName, I am currently wrapping up and will share an update as soon as I'm on my way.",
                witty = "${followUpPrefix}Somewhere between \"leaving in 2 mins\" and actually grabbing my keys — I'll ping you once I'm moving!",
                busy = "Quick heads-up $firstName — still wrapping up here right now, will update you properly as soon as I head out.",
                customBase = "${followUpPrefix}On my radar, $firstName — wrapping up right here and I'll ping you the second I'm heading over."
            )
            MessageIntent.WHAT_DOING -> StyleBundle(
                friend = "${followUpPrefix}Just taking things easy right now, $firstName! What are you up to on your end?",
                chill = "${followUpPrefix}not much $firstName, just chilling — wbu?",
                polite = "${followUpPrefix}Just wrapping up a few things right now, $firstName. How is your day going?",
                witty = "${followUpPrefix}Currently pretending to be productive while checking my texts — what's keeping you busy, $firstName?",
                busy = "Hey $firstName, in the middle of something right now — I'll catch up properly in a bit!",
                customBase = "${followUpPrefix}Just taking care of a few things right now, $firstName — free to chat properly shortly!"
            )
            MessageIntent.CALL_REQUEST -> StyleBundle(
                friend = "${followUpPrefix}Hey $firstName! Away from my phone for a quick bit — can I ring you back once I'm free?",
                chill = "${followUpPrefix}can't hop on a call this sec, mind if I call u back in a bit?",
                polite = "${followUpPrefix}Hi $firstName, I am unable to take a call at the moment. May I reach back out to you shortly?",
                witty = "${followUpPrefix}My voice is currently in airplane mode — let me finish up here and I'll ring you back shortly!",
                busy = "Sorry I missed a call, $firstName — currently occupied right now, will call or message you back soon.",
                customBase = "${followUpPrefix}Saw your call note, $firstName — tied up for a few minutes, will ring you back once clear."
            )
            MessageIntent.AVAILABILITY -> StyleBundle(
                friend = "${followUpPrefix}Hey $firstName! In the middle of something right now, though I should free up soon — what's up?",
                chill = "${followUpPrefix}a bit tied up rn, free up soon tho — what's going on?",
                polite = "${followUpPrefix}Hi $firstName, I am currently occupied for a short while, but I should be available later. Feel free to share the details!",
                witty = "${followUpPrefix}Calendar says busy, curiosity says listening — drop what you've got and I'll jump in once I'm free!",
                busy = "Hey $firstName, I'm busy at the moment and away from my phone — I'll let you know as soon as I'm free.",
                customBase = "${followUpPrefix}Checking in, $firstName — stepping away briefly right now, drop the details and I'll jump in soon!"
            )
            MessageIntent.PLANS_MEETUP -> StyleBundle(
                friend = "${followUpPrefix}Ooh that sounds awesome, $firstName! Let me check my schedule and confirm with you soon 😊",
                chill = "${followUpPrefix}ooh down in theory! lemme double check my timing and get back to u",
                polite = "${followUpPrefix}That sounds very nice, $firstName! Let me check my schedule and confirm my availability shortly.",
                witty = "${followUpPrefix}You definitely speak my language — let me check my schedule so I don't double-book myself!",
                busy = "Sounds fun, $firstName! Tied up right now so I can't check my calendar yet, I'll follow up soon.",
                customBase = "${followUpPrefix}Love that idea, $firstName! Checking my timing and I'll confirm with you soon."
            )
            MessageIntent.WORK_REQUEST -> StyleBundle(
                friend = "${followUpPrefix}Got it $firstName! I'll take a look at that as soon as I get back to my desk and keep you posted.",
                chill = "${followUpPrefix}gotcha, will check on that once I'm back at my screen",
                polite = "${followUpPrefix}Thank you, $firstName. I have noted your request and will review and follow up with you promptly.",
                witty = "${followUpPrefix}On my radar, $firstName! Will tackle it as soon as I'm back at keyboard command.",
                busy = "Hi $firstName, I am currently stepped away from my desk — I will review this and follow up as soon as I return.",
                customBase = "${followUpPrefix}Noted, $firstName — reviewing this properly once back at my screen and updating you soon."
            )
            MessageIntent.THANK_YOU -> StyleBundle(
                friend = "${followUpPrefix}Aww anytime, $firstName! Always happy to help you out 😊",
                chill = "${followUpPrefix}anytime $firstName, no worries at all!",
                polite = "${followUpPrefix}You are very welcome, $firstName! Glad I could help — let me know if you need anything else.",
                witty = "${followUpPrefix}All in a day's work — always got your back, $firstName!",
                busy = "You're very welcome, $firstName! Stepped away right now, but glad that helped.",
                customBase = "${followUpPrefix}Always happy to help, $firstName — glad it made things easier!"
            )
            MessageIntent.APOLOGY -> StyleBundle(
                friend = "${followUpPrefix}Hey, don't even worry about it $firstName — totally all good! 😊",
                chill = "${followUpPrefix}no stress at all $firstName, we're good!",
                polite = "${followUpPrefix}No problem at all, $firstName — thank you for letting me know. Everything is completely fine.",
                witty = "${followUpPrefix}Consider it officially forgiven and forgotten, $firstName — zero worries!",
                busy = "No worries at all, $firstName — I'm tied up right now, we'll catch up properly soon.",
                customBase = "${followUpPrefix}Zero worries at all, $firstName — really appreciate the heads-up."
            )
            MessageIntent.GOOD_MORNING -> StyleBundle(
                friend = "${followUpPrefix}Good morning $firstName! ☀️ Hope today treats you super kindly — how's your morning starting?",
                chill = "${followUpPrefix}morning $firstName! hope u have a solid day ahead",
                polite = "${followUpPrefix}Good morning, $firstName! Wishing you a productive and pleasant day ahead.",
                witty = "${followUpPrefix}Morning $firstName! Coffee first, conquering the day second — hope yours starts strong!",
                busy = "Good morning $firstName! Jumping into a busy block right now, hope you have a great day and I'll catch up soon.",
                customBase = "${followUpPrefix}Wishing you a bright start today, $firstName — hope it's a great one!"
            )
            MessageIntent.GOOD_NIGHT -> StyleBundle(
                friend = "${followUpPrefix}Goodnight $firstName! 🌙 Get some real rest and sleep well — talk tomorrow!",
                chill = "${followUpPrefix}night $firstName, sleep well!",
                polite = "${followUpPrefix}Good night, $firstName. Wishing you a restful evening — we can catch up tomorrow.",
                witty = "${followUpPrefix}Signing off for dreamland, $firstName — don't let the alarm win tomorrow!",
                busy = "Heading offline for the night, $firstName — talk properly tomorrow!",
                customBase = "${followUpPrefix}Rest easy tonight, $firstName — catch up with fresh energy tomorrow!"
            )
            MessageIntent.CHECK_IN -> StyleBundle(
                friend = "${followUpPrefix}Aww hey $firstName!! Really good to hear from you — doing well here! How have things been with you?",
                chill = "${followUpPrefix}hey $firstName! good hearing from u, doing pretty alright — how've u been?",
                polite = "${followUpPrefix}Hi $firstName, it is lovely to hear from you! I am doing well, thank you — how have you been lately?",
                witty = "${followUpPrefix}Look who checked in! Doing well over here $firstName — spill what's new with you!",
                busy = "Hey $firstName! Really sweet of you to check in — I'm tied up right now, let's catch up properly soon!",
                customBase = "${followUpPrefix}So glad you reached out, $firstName — doing well here and would love to hear how you've been!"
            )
            MessageIntent.CELEBRATION -> StyleBundle(
                friend = "${followUpPrefix}YAY $firstName!! So happy for you!! 🎉 Tell me everything when you get a chance!",
                chill = "${followUpPrefix}ayy congrats $firstName! super happy for u!",
                polite = "${followUpPrefix}Warmest congratulations, $firstName! That is wonderful news — wishing you continued success.",
                witty = "${followUpPrefix}Cue the confetti cannon, $firstName! Huge congrats — saving a high-five for you!",
                busy = "Huge congrats, $firstName!! Tied up right this second, can't wait to hear all about it soon!",
                customBase = "${followUpPrefix}Huge cheers for you, $firstName — celebrating this win with you!"
            )
            MessageIntent.GREETING -> StyleBundle(
                friend = "${followUpPrefix}Hey $firstName! 😊 So good to hear from you — how's your day going?",
                chill = "${followUpPrefix}hey $firstName, what's up?",
                polite = "${followUpPrefix}Hello $firstName! Hope you are doing well today. How can I help?",
                witty = "${followUpPrefix}Hey $firstName! You caught ${userDisplayName.ifBlank { "me" }}'s inbox in a good mood — what's the scoop?",
                busy = "Hey $firstName! Just stepped away for a bit — leave a quick note and I'll get right back to you.",
                customBase = "${followUpPrefix}Hey $firstName, lovely catching your message! Everything good on your side?"
            )
            MessageIntent.QUESTION -> StyleBundle(
                friend = "${followUpPrefix}Good question, $firstName! Let me double-check the details and get right back to you.",
                chill = "${followUpPrefix}good q — lemme double check and hit u back soon",
                polite = "${followUpPrefix}Thank you for asking, $firstName. Let me confirm the details and follow up with you shortly.",
                witty = "${followUpPrefix}Ooh asking the real questions! Give me a minute to verify so I don't guess wrong.",
                busy = "Saw your question, $firstName — tied up at the moment, I'll check and reply properly soon.",
                customBase = "${followUpPrefix}Great point, $firstName — double-checking that now so I give you a solid answer."
            )
            MessageIntent.GENERAL -> StyleBundle(
                friend = "${followUpPrefix}Got it, $firstName! Thanks for letting me know — I'll reply properly in just a bit 😊",
                chill = "${followUpPrefix}gotcha $firstName, appreciate the heads-up — catch u shortly",
                polite = "${followUpPrefix}Thank you for the update, $firstName. I will review and respond properly shortly.",
                witty = "${followUpPrefix}Noted loud and clear, $firstName! Give me a bit to catch up and reply properly.",
                busy = "Hey $firstName, thanks for reaching out — I'm occupied right now and will follow up soon.",
                customBase = "${followUpPrefix}Noted, $firstName — sending a quick heads-up now and will follow up properly soon."
            )
        }
        return ensureDistinctBundle(raw, firstName)
    }

    private fun buildHinglishBundle(
        intent: MessageIntent,
        firstName: String,
        isMultiPing: Boolean
    ): StyleBundle {
        val prefix = if (isMultiPing) "Haan dekha tera message! " else ""
        val raw = when (intent) {
            MessageIntent.URGENT -> StyleBundle(
                friend = "${prefix}Arre $firstName, dekh liya — urgent lag raha hai, bas 2 minute de abhi dekhta hu!",
                chill = "${prefix}haan bhai dekh raha hu abhi, bas thoda ruk",
                polite = "${prefix}Dhanyawad batane ke liye $firstName, main abhi turant check karke update karta hu.",
                witty = "${prefix}Emergency alarm baj gaya $firstName! Abhi mission pe lag raha hu, 2 min de!",
                busy = "Abhi thoda busy hu bhai, par tera urgent text dekh liya — jaldi free hote hi reply karta hu.",
                customBase = "${prefix}Bilkul samajh gaya $firstName — abhi priority pe dekh raha hu, jaldi update dunga."
            )
            MessageIntent.WHERE_ARE_YOU -> StyleBundle(
                friend = "${prefix}Bas $firstName, nikalne hi wala hu — thodi der me pahunch ke call karta hu!",
                chill = "${prefix}bas nikal raha hu bhai, thodi der me milte hai",
                polite = "${prefix}Ji $firstName, main bas nikalne ki taiyari me hu, pahunch kar aapko batata hu.",
                witty = "${prefix}Bas chappal pehen ke nikalne aur pahunchne ke beech me hu $firstName — aata hu jaldi!",
                busy = "Abhi thoda fasa hu yaar, nikalte hi tujhe message karta hu.",
                customBase = "${prefix}Bas thodi hi der me nikal raha hu $firstName, pahunchne se pehle ping kar dunga."
            )
            MessageIntent.WHAT_DOING -> StyleBundle(
                friend = "${prefix}Bas yaar chill kar raha hu, tu bata kya scene hai?",
                chill = "${prefix}kuch khaas nhi bhai, bas chill — tu bata?",
                polite = "${prefix}Bas thoda kaam dekh raha tha $firstName, aap bataiye sab badhiya?",
                witty = "${prefix}Duniya bachane ka plan bana raha tha, par tera text aa gaya 😎 tu bata kya chal raha!",
                busy = "Abhi thoda busy hu bhai, thodi der me text karta hu.",
                customBase = "${prefix}Bas thoda kaam nipta raha hu yaar, free hote hi aaram se baat karte hai!"
            )
            MessageIntent.CALL_REQUEST -> StyleBundle(
                friend = "${prefix}Arre $firstName, abhi phone se thoda door hu — free hote hi call back karu?",
                chill = "${prefix}abhi call nhi utha paunga bhai, thodi der me karu?",
                polite = "${prefix}Maaf kijiyega $firstName, abhi call pe baat nahi kar paunga — main thodi der me call karta hu.",
                witty = "${prefix}Awaaz abhi mute pe hai yaar — bas thoda kaam khatam karke turant ring karta hu!",
                busy = "Abhi thoda busy hu bhai, free hote hi call karta hu.",
                customBase = "${prefix}Tera call message dekh liya $firstName, thodi der me free hote hi call back karta hu."
            )
            MessageIntent.AVAILABILITY -> StyleBundle(
                friend = "${prefix}Abhi thoda kaam me laga hu $firstName, par jaldi free ho jaunga — bata kya baat hai?",
                chill = "${prefix}thoda busy hu abhi, jaldi free hota hu — kya hua?",
                polite = "${prefix}Ji $firstName, abhi thoda vyast hu par kuch der me free ho jaunga — aap bata sakte hai.",
                witty = "${prefix}Kaam toh chal raha hai par chugli ke liye time nikal hi lenge — bata kya scene hai!",
                busy = "Abhi thoda busy hu bhai, free hote hi khud text karta hu.",
                customBase = "${prefix}Abhi thoda kaam nipta raha hu $firstName, tu detail daal de main jaldi reply karta hu."
            )
            MessageIntent.PLANS_MEETUP -> StyleBundle(
                friend = "${prefix}Arre wah, plan toh mast lag raha hai $firstName! Time dekh ke pakka batata hu 😊",
                chill = "${prefix}plan toh sahi lag raha bhai, timing dekh ke batata hu",
                polite = "${prefix}Bahut achha idea hai $firstName, main apna schedule dekh kar aapko jaldi confirm karta hu.",
                witty = "${prefix}Chai-coffee ke liye kaun mana karta hai $firstName — calendar check karke pakka karta hu!",
                busy = "Idea mast hai yaar, abhi thoda busy hu — free hote hi plan final karte hai.",
                customBase = "${prefix}Plan badhiya hai $firstName! Timing check karke thodi der me confirm karta hu."
            )
            MessageIntent.WORK_REQUEST -> StyleBundle(
                friend = "${prefix}Haan samajh gaya $firstName! System pe baith ke abhi check karta hu aur bhejta hu.",
                chill = "${prefix}theek hai bhai, dekh ke bhejta hu thodi der me",
                polite = "${prefix}Ji $firstName, maine note kar liya hai — main dekh kar aapko jaldi update bhejta hu.",
                witty = "${prefix}Kaam radar pe aa gaya hai $firstName — screen ke saamne aate hi nipta dunga!",
                busy = "Abhi desk se bahar hu $firstName, wapas aate hi check karke bhejta hu.",
                customBase = "${prefix}Bilkul $firstName, thodi der me review karke aapko update bhej dunga."
            )
            MessageIntent.THANK_YOU -> StyleBundle(
                friend = "${prefix}Arre isme kya shukriya yaar $firstName, apna hi kaam hai 😊",
                chill = "${prefix}arre chill bhai, koi baat nhi!",
                polite = "${prefix}Aapka bahut swagat hai $firstName, madad karke achha laga!",
                witty = "${prefix}Party baaki rahi bas — baki koi tension nahi $firstName!",
                busy = "Koi baat nahi yaar, abhi thoda busy hu par kaam aaya ye sun ke achha laga.",
                customBase = "${prefix}Hamesha khushi se madad karunga $firstName, koi baat nahi!"
            )
            MessageIntent.APOLOGY -> StyleBundle(
                friend = "${prefix}Arre bilkul tension mat le $firstName, sab chill hai yaar 😊",
                chill = "${prefix}koi load nhi bhai, sab theek hai",
                polite = "${prefix}Koi baat nahi $firstName, batane ke liye dhanyawad — sab bilkul theek hai.",
                witty = "${prefix}Maaf kiya bina fine lagaye $firstName — ab chill kar!",
                busy = "Koi baat nahi $firstName, abhi busy hu baad me aaram se baat karte hai.",
                customBase = "${prefix}Bilkul fikar mat kar $firstName, sab sahi hai!"
            )
            MessageIntent.GOOD_MORNING -> StyleBundle(
                friend = "${prefix}Good morning $firstName! ☀️ Aaj ka din mast jaye — kya plan hai aaj?",
                chill = "${prefix}morning bhai! din badhiya jaye tera",
                polite = "${prefix}Suprabhat $firstName! Aasha hai aapka aaj ka din bahut shubh rahe.",
                witty = "${prefix}Good morning $firstName! Pehle chai, phir baaki duniya — din solid jaye!",
                busy = "Good morning $firstName! Abhi subah ke kaam me laga hu, baad me baat karte hai.",
                customBase = "${prefix}Subah ki pyaari shuruat ho $firstName — aaj ka din shandaar rahe!"
            )
            MessageIntent.GOOD_NIGHT -> StyleBundle(
                friend = "${prefix}Good night $firstName! 🌙 Aaram se so ja, kal baat karte hai!",
                chill = "${prefix}night bhai, soja aaram se",
                polite = "${prefix}Shubh ratri $firstName, aaram kijiye — kal baat karte hai.",
                witty = "${prefix}Neend ke mode me ja raha hu $firstName — kal subah alarm se jeet jana!",
                busy = "Abhi sone ja raha hu $firstName, kal aaram se baat karte hai!",
                customBase = "${prefix}Chalo ab aaram karo $firstName, kal fresh mind se baat hogi!"
            )
            MessageIntent.CHECK_IN -> StyleBundle(
                friend = "${prefix}Arre $firstName! Main bilkul badhiya hu yaar, tu suna — itne din baad yaad kiya, sab theek?",
                chill = "${prefix}bas mast hu bhai, tu bata sab sahi?",
                polite = "${prefix}Main bilkul theek hu $firstName, poochne ke liye dhanyawad — aap kaise hai?",
                witty = "${prefix}Zinda aur bilkul mast hu $firstName! Tu bata aaj kya naya scene chal raha?",
                busy = "Main thik hu bhai, bas abhi thoda busy hu — thodi der me aaram se haal-chaal lete hai!",
                customBase = "${prefix}Sab badhiya chal raha hai $firstName, tumhara message dekh ke achha laga — tum batao?"
            )
            MessageIntent.CELEBRATION -> StyleBundle(
                friend = "${prefix}Are wah $firstName!! Bahut bahut badhai yaar 🎉 Party kab de raha hai?",
                chill = "${prefix}congrats bhai!! bahut sahi yaar",
                polite = "${prefix}Bahut bahut badhai $firstName! Ye sun kar bahut khushi hui.",
                witty = "${prefix}Meethai ka dabba taiyar rakh $firstName — dil se badhai!",
                busy = "Bahut badhai yaar! Abhi kaam me hu, free hoke poori khabar leta hu!",
                customBase = "${prefix}Dil se bahut mubarakbad $firstName — bahut achha laga sun ke!"
            )
            MessageIntent.GREETING -> StyleBundle(
                friend = "${prefix}Hey $firstName! 😊 Sab badhiya? Bata aaj kya chal raha hai?",
                chill = "${prefix}haan bhai bol, kya scene?",
                polite = "${prefix}Namaste $firstName! Aasha hai aap theek honge, bataiye kaise madad karu?",
                witty = "${prefix}Oye $firstName! Sahi time pe text kiya — bata kya taaza khabar hai?",
                busy = "Haan $firstName, abhi thoda busy hu — message chhod de, thodi der me dekhta hu.",
                customBase = "${prefix}Hello $firstName! Badhiya laga tera text dekh ke, bata sab kaisa hai?"
            )
            MessageIntent.QUESTION -> StyleBundle(
                friend = "${prefix}Achha sawaal hai $firstName — ek minute check karke sahi jawab batata hu!",
                chill = "${prefix}dekh ke batata hu bhai, thoda ruk",
                polite = "${prefix}Achha sawaal hai $firstName, main confirm karke aapko jaldi batata hu.",
                witty = "${prefix}Bada gehra sawaal pooch liya $firstName! Ek sec check karke pakka batata hu.",
                busy = "Abhi thoda busy hu bhai, thodi der me check karke pakka batata hu.",
                customBase = "${prefix}Haan $firstName, abhi confirm karke tujhe sahi update deta hu."
            )
            MessageIntent.GENERAL -> StyleBundle(
                friend = "${prefix}Haan bhai dekh liya! Thodi der me aaram se reply karta hu 😊",
                chill = "${prefix}theek hai bhai, thodi der me baat karte hai",
                polite = "${prefix}Dhanyawad $firstName, maine aapka message padh liya hai — main thodi der me jawab dunga.",
                witty = "${prefix}Message pahunch gaya $firstName! Bas thoda kaam nipta ke wapas aata hu.",
                busy = "Abhi thoda busy hu bhai, thodi der me text karta hu.",
                customBase = "${prefix}Samajh gaya $firstName, thodi der me detail me baat karte hai!"
            )
        }
        return ensureDistinctBundle(raw, firstName)
    }

    private fun buildHindiDevanagariBundle(
        intent: MessageIntent,
        firstName: String,
        isMultiPing: Boolean
    ): StyleBundle {
        val prefix = if (isMultiPing) "हाँ, आपका संदेश देखा! " else ""
        val raw = when (intent) {
            MessageIntent.URGENT -> StyleBundle(
                friend = "${prefix}अरे $firstName, देख लिया — जरूरी लग रहा है, बस दो मिनट दो अभी देखता हूँ!",
                chill = "${prefix}हाँ भाई देख रहा हूँ अभी, बस थोड़ा रुको",
                polite = "${prefix}सूचित करने के लिए धन्यवाद $firstName, मैं तुरंत इसे देखकर अपडेट देता हूँ।",
                witty = "${prefix}इमरजेंसी अलर्ट मिल गया $firstName! बस दो मिनट में चेक करके बताता हूँ!",
                busy = "अभी थोड़ा व्यस्त हूँ भाई, पर आपका जरूरी संदेश देख लिया है — जल्दी जवाब दूँगा।",
                customBase = "${prefix}बिल्कुल समझ गया $firstName — अभी प्राथमिकता से देख रहा हूँ, जल्दी बताऊँगा।"
            )
            MessageIntent.WHERE_ARE_YOU -> StyleBundle(
                friend = "${prefix}बस $firstName, निकलने ही वाला हूँ — पहुँचकर फोन करता हूँ!",
                chill = "${prefix}बस निकल रहा हूँ भाई, थोड़ी देर में मिलते हैं",
                polite = "${prefix}जी $firstName, मैं निकलने की तैयारी में हूँ, पहुँचते ही सूचित करूँगा।",
                witty = "${prefix}बस चाबी ढूँढने और पहुँचने के बीच में हूँ $firstName — जल्दी आता हूँ!",
                busy = "अभी थोड़ा अटका हूँ, निकलते ही तुरंत संदेश भेजता हूँ।",
                customBase = "${prefix}बस थोड़ी ही देर में निकल रहा हूँ $firstName, रास्ते से अपडेट दूँगा।"
            )
            MessageIntent.WHAT_DOING -> StyleBundle(
                friend = "${prefix}बस यार अभी थोड़ा आराम कर रहा हूँ, तुम बताओ क्या चल रहा है?",
                chill = "${prefix}कुछ खास नहीं भाई, बस ऐसे ही — तुम बताओ?",
                polite = "${prefix}बस थोड़ा काम देख रहा था $firstName, आप बताइए सब कैसा चल रहा है?",
                witty = "${prefix}दुनिया बचाने का प्लान बना रहा था, तभी तुम्हारा संदेश आ गया 😎 तुम बताओ!",
                busy = "अभी थोड़ा व्यस्त हूँ भाई, थोड़ी देर में आराम से मैसेज करता हूँ।",
                customBase = "${prefix}बस थोड़ा काम निपटा रहा हूँ यार, फ्री होते ही आराम से बात करते हैं!"
            )
            MessageIntent.CALL_REQUEST -> StyleBundle(
                friend = "${prefix}अरे $firstName, अभी फोन से थोड़ा दूर हूँ — फ्री होते ही कॉल करूँ?",
                chill = "${prefix}अभी कॉल नहीं ले पाऊँगा भाई, थोड़ी देर में करता हूँ",
                polite = "${prefix}क्षमा कीजिए $firstName, अभी कॉल पर बात नहीं कर पाऊँगा — मैं थोड़ी देर में कॉल करता हूँ।",
                witty = "${prefix}अभी आवाज़ साइलेंट मोड पर है यार — बस कुछ मिनट में कॉल करता हूँ!",
                busy = "अभी थोड़ा व्यस्त हूँ भाई, फ्री होते ही कॉल करूँगा।",
                customBase = "${prefix}कॉल का संदेश देख लिया $firstName, थोड़ी देर में फ्री होते ही कॉल करता हूँ।"
            )
            MessageIntent.AVAILABILITY -> StyleBundle(
                friend = "${prefix}अभी थोड़े काम में हूँ $firstName, पर जल्दी फ्री हो जाऊँगा — बताओ क्या बात है?",
                chill = "${prefix}थोड़ा व्यस्त हूँ अभी, जल्दी फ्री होता हूँ — क्या हुआ?",
                polite = "${prefix}जी $firstName, अभी थोड़ा व्यस्त हूँ लेकिन कुछ देर में उपलब्ध रहूँगा।",
                witty = "${prefix}काम चल रहा है पर तुम्हारी बात के लिए समय निकाल लूँगा — बताओ क्या हुआ!",
                busy = "अभी थोड़ा व्यस्त हूँ भाई, फ्री होते ही खुद संदेश करूँगा।",
                customBase = "${prefix}अभी थोड़ा काम निपटा रहा हूँ $firstName, पूरी बात लिख दो मैं जल्दी जवाब दूँगा।"
            )
            MessageIntent.PLANS_MEETUP -> StyleBundle(
                friend = "${prefix}अरे वाह, प्लान तो बहुत बढ़िया है $firstName! समय देखकर पक्का बताता हूँ 😊",
                chill = "${prefix}प्लान तो सही है भाई, टाइम देखकर बताता हूँ",
                polite = "${prefix}बहुत अच्छा सुझाव है $firstName, मैं अपना समय देखकर जल्दी पुष्टि करता हूँ।",
                witty = "${prefix}चाय-कॉफी के लिए कौन मना करता है $firstName — अभी कैलेंडर देख के बताता हूँ!",
                busy = "आइडिया बढ़िया है, अभी व्यस्त हूँ — फ्री होते ही तय करते हैं।",
                customBase = "${prefix}प्लान अच्छा है $firstName! समय देखकर थोड़ी देर में पक्का बताता हूँ।"
            )
            MessageIntent.WORK_REQUEST -> StyleBundle(
                friend = "${prefix}हाँ समझ गया $firstName! कंप्यूटर पर बैठते ही देखकर भेजता हूँ।",
                chill = "${prefix}ठीक है भाई, देखकर भेजता हूँ थोड़ी देर में",
                polite = "${prefix}जी $firstName, मैंने नोट कर लिया है — मैं जाँच करके जल्दी अपडेट भेजता हूँ।",
                witty = "${prefix}काम रडार पर आ गया है $firstName — स्क्रीन पर आते ही निपटा दूँगा!",
                busy = "अभी डेस्क से बाहर हूँ $firstName, वापस आते ही देखकर भेजता हूँ।",
                customBase = "${prefix}बिल्कुल $firstName, थोड़ी देर में जाँच करके अपडेट भेज दूँगा।"
            )
            MessageIntent.THANK_YOU -> StyleBundle(
                friend = "${prefix}अरे इसमें क्या शुक्रिया यार $firstName, हमेशा साथ हूँ 😊",
                chill = "${prefix}कोई बात नहीं भाई, चलता है!",
                polite = "${prefix}आपका स्वागत है $firstName, मदद करके खुशी हुई!",
                witty = "${prefix}बस एक कप चाय उधार रही $firstName — बाकी कोई बात नहीं!",
                busy = "कोई बात नहीं यार, अभी व्यस्त हूँ पर काम आया यह जानकर अच्छा लगा।",
                customBase = "${prefix}हमेशा खुशी से मदद करूँगा $firstName, कोई बात नहीं!"
            )
            MessageIntent.APOLOGY -> StyleBundle(
                friend = "${prefix}अरे बिल्कुल चिंता मत करो $firstName, सब ठीक है यार 😊",
                chill = "${prefix}कोई टेंशन नहीं भाई, सब ठीक है",
                polite = "${prefix}कोई बात नहीं $firstName, बताने के लिए धन्यवाद — सब बिल्कुल ठीक है।",
                witty = "${prefix}बिना जुर्माने के माफ किया $firstName — अब आराम करो!",
                busy = "कोई बात नहीं $firstName, अभी व्यस्त हूँ बाद में आराम से बात करते हैं।",
                customBase = "${prefix}बिल्कुल फिक्र मत करो $firstName, सब सही है!"
            )
            MessageIntent.GOOD_MORNING -> StyleBundle(
                friend = "${prefix}सुप्रभात $firstName! ☀️ आज का दिन बहुत बढ़िया जाए — क्या प्लान है?",
                chill = "${prefix}गुड मॉर्निंग भाई! दिन अच्छा जाए",
                polite = "${prefix}सुप्रभात $firstName! आशा है आपका दिन शुभ और सफल रहे।",
                witty = "${prefix}सुप्रभात $firstName! पहले चाय, फिर बाकी दुनिया — दिन शानदार रहे!",
                busy = "सुप्रभात $firstName! अभी सुबह के काम में व्यस्त हूँ, बाद में बात करते हैं।",
                customBase = "${prefix}सुबह की प्यारी शुरुआत हो $firstName — आज का दिन मंगलमय रहे!"
            )
            MessageIntent.GOOD_NIGHT -> StyleBundle(
                friend = "${prefix}शुभ रात्रि $firstName! 🌙 आराम से सो जाओ, कल बात करते हैं!",
                chill = "${prefix}गुड नाइट भाई, आराम से सो जाओ",
                polite = "${prefix}शुभ रात्रि $firstName, आराम कीजिए — कल बात करते हैं।",
                witty = "${prefix}अब नींद के मोड में जा रहा हूँ $firstName — कल सुबह समय पर उठ जाना!",
                busy = "अभी सोने जा रहा हूँ $firstName, कल आराम से बात करते हैं!",
                customBase = "${prefix}अच्छी नींद लो $firstName, कल नई ऊर्जा के साथ बात होगी!"
            )
            MessageIntent.CHECK_IN -> StyleBundle(
                friend = "${prefix}अरे $firstName! मैं बिल्कुल बढ़िया हूँ यार, तुम सुनाओ — सब ठीक चल रहा है?",
                chill = "${prefix}सब मस्त है भाई, तुम बताओ कैसे हो?",
                polite = "${prefix}मैं बिल्कुल ठीक हूँ $firstName, पूछने के लिए धन्यवाद — आप कैसे हैं?",
                witty = "${prefix}बिल्कुल मस्त और तंदुरुस्त हूँ $firstName! तुम सुनाओ क्या नया चल रहा है?",
                busy = "मैं ठीक हूँ भाई, अभी थोड़ा व्यस्त हूँ — थोड़ी देर में आराम से हाल-चाल लेते हैं!",
                customBase = "${prefix}सब बढ़िया है $firstName, आपका संदेश देखकर अच्छा लगा — आप बताइए?"
            )
            MessageIntent.CELEBRATION -> StyleBundle(
                friend = "${prefix}अरे वाह $firstName!! बहुत-बहुत बधाई यार 🎉 पार्टी कब दे रहे हो?",
                chill = "${prefix}बधाई हो भाई!! बहुत बढ़िया",
                polite = "${prefix}हार्दिक बधाई $firstName! यह सुनकर बहुत प्रसन्नता हुई।",
                witty = "${prefix}मिठाई का डिब्बा तैयार रखना $firstName — दिल से बधाई!",
                busy = "बहुत बधाई यार! अभी काम में हूँ, फ्री होकर पूरी खबर लेता हूँ!",
                customBase = "${prefix}दिल से बहुत शुभकामनाएँ $firstName — जानकर बहुत अच्छा लगा!"
            )
            MessageIntent.GREETING -> StyleBundle(
                friend = "${prefix}नमस्ते $firstName! 😊 सब बढ़िया? बताओ आज क्या चल रहा है?",
                chill = "${prefix}हाँ भाई बोलो, क्या हाल?",
                polite = "${prefix}नमस्ते $firstName! आशा है आप ठीक होंगे, बताइए कैसे मदद करूँ?",
                witty = "${prefix}अरे $firstName! बिल्कुल सही समय पर याद किया — क्या ताज़ा खबर है?",
                busy = "हाँ $firstName, अभी थोड़ा व्यस्त हूँ — संदेश लिख दो, थोड़ी देर में देखता हूँ।",
                customBase = "${prefix}नमस्ते $firstName! आपका संदेश देखकर अच्छा लगा, सब कैसा है?"
            )
            MessageIntent.QUESTION -> StyleBundle(
                friend = "${prefix}अच्छा सवाल है $firstName — एक मिनट जाँच करके सही जवाब बताता हूँ!",
                chill = "${prefix}देख के बताता हूँ भाई, थोड़ा रुको",
                polite = "${prefix}अच्छा प्रश्न है $firstName, मैं पुष्टि करके आपको जल्दी बताता हूँ।",
                witty = "${prefix}बड़ा गहरा सवाल पूछ लिया $firstName! एक सेकंड देख कर पक्का बताता हूँ।",
                busy = "अभी थोड़ा व्यस्त हूँ भाई, थोड़ी देर में देखकर सही जवाब दूँगा।",
                customBase = "${prefix}हाँ $firstName, अभी पक्का करके आपको सही जानकारी देता हूँ।"
            )
            MessageIntent.GENERAL -> StyleBundle(
                friend = "${prefix}हाँ भाई देख लिया! थोड़ी देर में आराम से जवाब देता हूँ 😊",
                chill = "${prefix}ठीक है भाई, थोड़ी देर में बात करते हैं",
                polite = "${prefix}धन्यवाद $firstName, मैंने आपका संदेश पढ़ लिया है — मैं थोड़ी देर में जवाब दूँगा।",
                witty = "${prefix}संदेश सुरक्षित पहुँच गया $firstName! बस थोड़ा काम निपटा के लौटता हूँ।",
                busy = "अभी थोड़ा व्यस्त हूँ भाई, थोड़ी देर में संदेश करता हूँ।",
                customBase = "${prefix}समझ गया $firstName, थोड़ी देर में विस्तार से बात करते हैं!"
            )
        }
        return ensureDistinctBundle(raw, firstName)
    }

    private fun buildCustomAutoReply(
        customBase: String,
        agent: AiAgent,
        bundle: StyleBundle
    ): String {
        val customNote = agent.customStyleNote.trim()
        val agentName = agent.name.trim().ifEmpty { "Buddy" }
        val candidate = if (customNote.isNotEmpty()) {
            "$customBase (${truncateForQuote(customNote, 48)})"
        } else {
            "$customBase ✨ ($agentName)"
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
        val customBase = bundle.customBase.trim().ifEmpty { "Noted, $firstName — following up shortly." }

        if (chill == friend) chill = "$chill (will text back soon)"
        if (polite == friend || polite == chill) polite = "Hi $firstName, thank you for your message. I will follow up shortly."
        if (witty == friend || witty == chill || witty == polite) witty = "Real reply coming right up shortly, $firstName!"
        if (busy == friend || busy == chill || busy == polite || busy == witty) {
            busy = "Quick heads-up $firstName: I'm stepped away right now and will follow up soon."
        }
        return StyleBundle(
            friend = friend,
            chill = chill,
            polite = polite,
            witty = witty,
            busy = busy,
            customBase = customBase
        )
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
            containsAny(
                lower,
                "urgent", "asap", "emergency", "911", "immediately", "broken", "stuck", "help me",
                "jaldi", "zaroori", "bahut urgent", "जल्दी", "जरूरी"
            ) -> MessageIntent.URGENT

            containsAny(
                lower,
                "kya kar raha", "kya kar rahe", "kya kr raha", "kya kr rahe", "kya chal raha", "kya scene",
                "what are you doing", "what u doing", "whatcha doing", "wyd",
                "क्या कर रहा", "क्या कर रहे", "क्या चल रहा"
            ) -> MessageIntent.WHAT_DOING

            containsAny(
                lower,
                "where are you", "where r u", "wya", "eta", "on your way", "omw", "almost here", "you close",
                "kaha ho", "kahan ho", "kaha hai", "kahan hai", "kidhar", "kab a",
                "कहाँ हो", "कहां हो", "किधर हो"
            ) -> MessageIntent.WHERE_ARE_YOU

            containsAny(
                lower,
                "call me", "can i call", "call you", "call u", "hop on a call", "facetime", "give me a call", "ring me",
                "call kar", "phone kar", "baat kar", "कॉल", "फोन"
            ) -> MessageIntent.CALL_REQUEST

            containsAny(
                lower,
                "are you free", "r u free", "you free", "u free", "got a sec", "got a minute", "are you busy", "available", "free today", "free tonight",
                "free hai", "free ho", "busy hai", "busy ho", "time hai", "फ्री हो", "बिजी"
            ) -> MessageIntent.AVAILABILITY

            containsAny(
                lower,
                "coffee", "lunch", "dinner", "hangout", "hang out", "meet up", "meetup", "grab ", "movie", "drinks", "this weekend",
                "kal milte", "milte hai", "milte hain", "milna", "chalein", "chale", "chai", "मिलते", "चलो", "चाय", "कॉफी"
            ) -> MessageIntent.PLANS_MEETUP

            containsAny(
                lower,
                "report", "deck", "slides", "document", "spreadsheet", "invoice", "project", "client", "manager", "boss", "meeting", "deadline", "send the", "send me",
                "bhej", "bhejo", "kaam", "file", "काम", "भेजो"
            ) -> MessageIntent.WORK_REQUEST

            containsAny(
                lower,
                "thank you", "thanks", "thx", "tysm", "appreciate", "lifesaver", "you rock",
                "shukriya", "dhanyawad", "शुक्रिया", "धन्यवाद"
            ) -> MessageIntent.THANK_YOU

            containsAny(
                lower,
                "sorry", "my bad", "apologize", "apologies", "forgive me",
                "maaf", "galti", "माफ"
            ) -> MessageIntent.APOLOGY

            containsAny(
                lower,
                "good morning", "morning!", "morning ", "suprabhat", "सुप्रभात"
            ) || lower == "gm" || lower == "morning" -> MessageIntent.GOOD_MORNING

            containsAny(
                lower,
                "good night", "goodnight", "sleep well", "sweet dreams", "shubh ratri", "so ja", "soja", "शुभ रात्रि"
            ) || lower == "gn" -> MessageIntent.GOOD_NIGHT

            containsAny(
                lower,
                "miss you", "missed you", "how are you", "how r u", "hru", "how've you been", "how have you been", "long time", "checking in", "you okay", "everything okay",
                "kaise ho", "kaisa hai", "kaisi ho", "kya haal", "sab thik", "sab theek", "sab badhiya", "कैसे हो", "कैसी हो", "क्या हाल"
            ) -> MessageIntent.CHECK_IN

            containsAny(
                lower,
                "congrats", "congratulations", "happy birthday", "got the job", "promoted", "passed", "woohoo", "yay!",
                "badhai", "mubarak", "बधाई", "मुबारक"
            ) -> MessageIntent.CELEBRATION

            isPureGreeting(lower) -> MessageIntent.GREETING

            lower.endsWith("?") || startsWithQuestionWord(lower) || containsAny(
                lower,
                "kya ", "kaise ", "kab ", "kyu ", "kyun ", "kaun ", "क्या", "कैसे", "कब", "क्यों", "कौन"
            ) -> MessageIntent.QUESTION

            else -> MessageIntent.GENERAL
        }
    }

    private fun isPureGreeting(lower: String): Boolean {
        val stripped = lower.trimEnd('!', '.', '?', ' ')
        return stripped in setOf(
            "hi", "hey", "heyy", "heyyy", "hello", "yo", "sup", "hola", "hiya",
            "hey there", "hi there", "oye", "namaste", "pranam", "नमस्ते", "प्रणाम", "हेलो"
        )
    }

    private fun startsWithQuestionWord(lower: String): Boolean {
        val prefixes = listOf(
            "what ", "when ", "where ", "why ", "how ", "who ", "can ", "could ",
            "would ", "will ", "did ", "do ", "are ", "is "
        )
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

    private fun isAutomationDigestQuestion(lower: String): Boolean {
        return containsAny(
            lower,
            "what did", "who messaged", "who texted", "did you reply", "what did you reply",
            "recent messages", "recent texts", "messages", "texts", "kya message",
            "kya reply kiya", "kisne message", "kisne text", "किसने मैसेज", "क्या जवाब"
        )
    }

    private fun buildDigestMemoryReply(
        lower: String,
        digest: String,
        userFirstName: String,
        targetLang: DetectedLanguage
    ): String? {
        val lines = digest.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        val stopTokens = setOf(
            "what", "did", "who", "you", "reply", "replied", "text", "texted",
            "message", "messages", "messaged", "recent", "texts", "the", "and",
            "for", "from", "with", "about", "kya", "kiya", "kisne"
        )
        val queryTokens = Regex("[a-zA-Z0-9]+")
            .findAll(lower)
            .map { it.value }
            .filter { it.length >= 3 && it !in stopTokens }
            .toList()

        val matched = if (queryTokens.isNotEmpty()) {
            lines.filter { line ->
                val lineLower = line.lowercase(Locale.ROOT)
                queryTokens.any { token -> lineLower.contains(token) }
            }
        } else {
            emptyList()
        }

        val selected = (if (matched.isNotEmpty()) matched else lines).take(4)
        val summaryBody = selected.joinToString("\n")

        return when (targetLang) {
            DetectedLanguage.HINGLISH ->
                "Ye rahi recent messages aur replies ki update $userFirstName:\n$summaryBody"
            DetectedLanguage.HINDI_DEVANAGARI ->
                "यह रहे हाल के संदेश और जवाब $userFirstName:\n$summaryBody"
            else ->
                "Here is what came in and what was replied recently, $userFirstName:\n$summaryBody"
        }
    }

    private fun truncateForQuote(text: String, maxChars: Int): String {
        val safeMax = maxChars.coerceAtLeast(4)
        val singleLine = text.replace(Regex("\\s+"), " ").trim()
        return if (singleLine.length <= safeMax) singleLine else singleLine.take(safeMax - 3).trimEnd() + "..."
    }
}
