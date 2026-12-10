package com.friendpulse.ai.ai

import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.AppSettings
import com.friendpulse.ai.model.ChatMessage
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.EmojiLevel
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.model.QuickStatusMode
import com.friendpulse.ai.model.ReplyLanguageMode
import com.friendpulse.ai.model.ReplyLength
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.model.ReplySuggestions
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiEngineTest {

    private fun buddyAgent(enabled: Boolean = true) = AiAgent(
        id = "agent_buddy",
        name = "Buddy",
        emoji = "😊",
        roleSummary = "Warm everyday friend",
        systemPrompt = "Be warm and natural.",
        replyStyle = ReplyStyle.FRIEND,
        autoSend = true,
        enabled = enabled,
        isBuiltIn = true
    )

    private fun workAgent(enabled: Boolean = true) = AiAgent(
        id = "agent_work",
        name = "Work Shield",
        emoji = "💼",
        roleSummary = "Respectful work replies",
        systemPrompt = "Be concise and polite.",
        replyStyle = ReplyStyle.POLITE,
        autoSend = false,
        enabled = enabled,
        isBuiltIn = true
    )

    @Test
    fun selectAgent_prioritizesEnabledThreadAssignedAgent() {
        val customMaya = AiAgent(
            id = "custom_maya",
            name = "Maya Bestie",
            emoji = "✨",
            roleSummary = "Custom friend agent",
            systemPrompt = "Extra warm",
            replyStyle = ReplyStyle.WITTY,
            contactFilterCsv = "Maya",
            triggerKeywordsCsv = "coffee",
            isBuiltIn = false
        )
        val thread = ConversationThread(
            id = "t1",
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            contactName = "Maya Patel",
            assignedAgentId = "agent_work"
        )

        val selected = AgentRouter.selectAgent(
            agents = listOf(buddyAgent(), workAgent(), customMaya),
            thread = thread,
            packageName = "com.whatsapp",
            contactName = "Maya Patel",
            incomingText = "Want to grab coffee?",
            defaultAgentId = "agent_buddy"
        )

        assertEquals("agent_work", selected.id)
    }

    @Test
    fun selectAgent_matchesContactFilterOverDefault() {
        val momAgent = AiAgent(
            id = "custom_mom",
            name = "Family Care",
            emoji = "💛",
            roleSummary = "Gentle replies for family",
            systemPrompt = "Always warm and reassuring.",
            replyStyle = ReplyStyle.FRIEND,
            contactFilterCsv = "Mom, Dad",
            isBuiltIn = false
        )

        val selectedForMom = AgentRouter.selectAgent(
            agents = listOf(buddyAgent(), workAgent(), momAgent),
            thread = null,
            packageName = "com.whatsapp",
            contactName = "Mom",
            incomingText = "Did you eat dinner yet?",
            defaultAgentId = "agent_buddy"
        )
        val selectedForOther = AgentRouter.selectAgent(
            agents = listOf(buddyAgent(), workAgent(), momAgent),
            thread = null,
            packageName = "com.whatsapp",
            contactName = "Sam",
            incomingText = "Did you eat dinner yet?",
            defaultAgentId = "agent_buddy"
        )

        assertEquals("custom_mom", selectedForMom.id)
        assertEquals("agent_buddy", selectedForOther.id)
    }

    @Test
    fun selectAgent_matchesKeywordTriggerAndRespectsTargetPackages() {
        val invoiceAgent = AiAgent(
            id = "custom_invoice",
            name = "Billing Guard",
            emoji = "📄",
            roleSummary = "Handles client invoices on WhatsApp",
            systemPrompt = "Acknowledge billing inquiries politely.",
            replyStyle = ReplyStyle.POLITE,
            targetPackagesCsv = "com.whatsapp",
            triggerKeywordsCsv = "invoice, payment",
            isBuiltIn = false
        )

        val matchedOnWhatsapp = AgentRouter.selectAgent(
            agents = listOf(buddyAgent(), invoiceAgent),
            thread = null,
            packageName = "com.whatsapp",
            contactName = "Client Co",
            incomingText = "Could you check the invoice from Monday?",
            defaultAgentId = "agent_buddy"
        )
        val ignoredOnTelegram = AgentRouter.selectAgent(
            agents = listOf(buddyAgent(), invoiceAgent),
            thread = null,
            packageName = "org.telegram.messenger",
            contactName = "Client Co",
            incomingText = "Could you check the invoice from Monday?",
            defaultAgentId = "agent_buddy"
        )

        assertEquals("custom_invoice", matchedOnWhatsapp.id)
        assertEquals("agent_buddy", ignoredOnTelegram.id)
    }

    @Test
    fun selectAgent_skipsDisabledAgentsAndFallsBackCleanly() {
        val disabledAssigned = workAgent(enabled = false)
        val disabledFilter = AiAgent(
            id = "custom_disabled",
            name = "Disabled",
            emoji = "🚫",
            roleSummary = "Off",
            systemPrompt = "Off",
            contactFilterCsv = "Alex",
            triggerKeywordsCsv = "hello",
            enabled = false,
            isBuiltIn = false
        )
        val thread = ConversationThread(
            id = "t_disabled",
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            contactName = "Alex",
            assignedAgentId = "agent_work"
        )

        val selected = AgentRouter.selectAgent(
            agents = listOf(buddyAgent(enabled = true), disabledAssigned, disabledFilter),
            thread = thread,
            packageName = "com.whatsapp",
            contactName = "Alex",
            incomingText = "hello there",
            defaultAgentId = "agent_buddy"
        )
        assertEquals("agent_buddy", selected.id)

        val allDisabledFallback = AgentRouter.selectAgent(
            agents = listOf(buddyAgent(enabled = false), disabledAssigned),
            thread = thread,
            packageName = "com.whatsapp",
            contactName = "Alex",
            incomingText = "hello there",
            defaultAgentId = "agent_buddy"
        )
        assertEquals("agent_buddy", allDisabledFallback.id)
    }

    @Test
    fun resolveReplyStyle_respectsThreadOverrideThenAgentOrSettingsDefault() {
        val settings = AppSettings(defaultStyle = ReplyStyle.CHILL, defaultAgentId = "agent_buddy")
        val buddy = buddyAgent()
        val wittyAgent = AiAgent(
            id = "custom_witty",
            name = "Banter",
            emoji = "⚡",
            roleSummary = "Playful",
            systemPrompt = "Joke lightly",
            replyStyle = ReplyStyle.WITTY,
            isBuiltIn = false
        )

        val threadOverride = ConversationThread(
            id = "t1",
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            contactName = "Jordan",
            preferredStyle = ReplyStyle.POLITE
        )

        assertEquals(ReplyStyle.POLITE, AgentRouter.resolveReplyStyle(buddy, threadOverride, settings))
        assertEquals(ReplyStyle.CHILL, AgentRouter.resolveReplyStyle(buddy, null, settings))
        assertEquals(ReplyStyle.WITTY, AgentRouter.resolveReplyStyle(wittyAgent, null, settings))
    }

    @Test
    fun isWithinQuietHours_handlesOvernightWraparoundDaytimeAndDisabled() {
        val overnight = AppSettings(quietHoursEnabled = true, quietStartHour = 23, quietEndHour = 7)
        assertTrue(AgentRouter.isWithinQuietHours(overnight, 23))
        assertTrue(AgentRouter.isWithinQuietHours(overnight, 0))
        assertTrue(AgentRouter.isWithinQuietHours(overnight, 3))
        assertTrue(AgentRouter.isWithinQuietHours(overnight, 6))
        assertFalse(AgentRouter.isWithinQuietHours(overnight, 7))
        assertFalse(AgentRouter.isWithinQuietHours(overnight, 14))
        assertFalse(AgentRouter.isWithinQuietHours(overnight, 22))

        val daytime = AppSettings(quietHoursEnabled = true, quietStartHour = 13, quietEndHour = 15)
        assertFalse(AgentRouter.isWithinQuietHours(daytime, 12))
        assertTrue(AgentRouter.isWithinQuietHours(daytime, 13))
        assertTrue(AgentRouter.isWithinQuietHours(daytime, 14))
        assertFalse(AgentRouter.isWithinQuietHours(daytime, 15))

        val disabled = overnight.copy(quietHoursEnabled = false)
        assertFalse(AgentRouter.isWithinQuietHours(disabled, 2))
        assertFalse(AgentRouter.isWithinQuietHours(disabled, 23))
    }

    @Test
    fun messageAnalyzer_detectsDevanagariHinglishEnglishAndIntent() {
        assertEquals(
            DetectedLanguage.HINDI_DEVANAGARI,
            MessageAnalyzer.detectLanguage("कैसे हो भाई? सब ठीक है?")
        )
        assertEquals(
            DetectedLanguage.HINGLISH,
            MessageAnalyzer.detectLanguage("Kya kar raha hai bhai?")
        )
        assertEquals(
            DetectedLanguage.HINGLISH,
            MessageAnalyzer.detectLanguage("Kal milte hai shaam ko")
        )
        assertEquals(
            DetectedLanguage.ENGLISH,
            MessageAnalyzer.detectLanguage("Main branch looks clean and ready")
        )
        assertEquals(
            DetectedLanguage.ENGLISH,
            MessageAnalyzer.detectLanguage("Hi, tell me the plan for today!")
        )

        val hinglishHistory = listOf(
            ChatMessage(threadId = "t1", senderName = "Rohan", isIncoming = true, text = "Kal milte hai bhai")
        )
        assertEquals(
            DetectedLanguage.HINGLISH,
            MessageAnalyzer.detectLanguage("ok?", hinglishHistory)
        )

        assertEquals("meetup/plan", MessageAnalyzer.analyzeMessageIntent("Kal milte hai chai pe?"))
        assertEquals("availability/whereabouts", MessageAnalyzer.analyzeMessageIntent("Kaha ho abhi?"))
        assertEquals("gratitude", MessageAnalyzer.analyzeMessageIntent("Shukriya dost!"))
        assertEquals("urgent", MessageAnalyzer.analyzeMessageIntent("Jaldi dekho urgent hai"))
    }

    @Test
    fun generateAutoReply_allReplyStylesProduceDistinctNonBlankResponses() {
        val agent = buddyAgent().copy(customStyleNote = "Keep it super genuine")
        val history = listOf(
            ChatMessage(
                threadId = "t1",
                senderName = "Jordan",
                isIncoming = true,
                text = "Hey! Are we still on for coffee later?"
            )
        )

        val samples = listOf(
            "Hey where are you?",
            "Can you send the project report?",
            "Hey!"
        )

        for (incoming in samples) {
            val primaries = ReplyStyle.entries.map { style ->
                val result = OfflineFriendBrain.generateAutoReply(
                    contactName = "Jordan Lee",
                    incomingText = incoming,
                    history = history,
                    agent = agent,
                    style = style,
                    userDisplayName = "Surya"
                )
                assertTrue("primaryReply blank for $style", result.primaryReply.isNotBlank())
                assertTrue("friendOption blank", result.friendOption.isNotBlank())
                assertTrue("chillOption blank", result.chillOption.isNotBlank())
                assertTrue("politeOption blank", result.politeOption.isNotBlank())
                assertEquals(
                    "Selectable 3 options must be distinct for '$incoming'",
                    3,
                    setOf(result.friendOption, result.chillOption, result.politeOption).size
                )
                result.primaryReply
            }

            assertEquals(
                "All 6 ReplyStyle values must produce distinct replies for '$incoming'",
                ReplyStyle.entries.size,
                primaries.toSet().size
            )
        }
    }

    @Test
    fun generateAutoReply_matchesHinglishAndHindiAcrossAllStyles() {
        val agent = buddyAgent()
        val hinglishPrimaries = ReplyStyle.entries.map { style ->
            val res = OfflineFriendBrain.generateAutoReply(
                contactName = "Rohan",
                incomingText = "kya kar raha hai bhai",
                history = emptyList(),
                agent = agent,
                style = style,
                userDisplayName = "Surya",
                languageMode = ReplyLanguageMode.AUTO_DETECT
            )
            assertTrue("Expected Hinglish reply, got: ${res.primaryReply}", res.primaryReply.contains("bhai", ignoreCase = true) || res.primaryReply.contains("yaar", ignoreCase = true) || res.primaryReply.contains("bata", ignoreCase = true) || res.primaryReply.contains("hu", ignoreCase = true))
            assertEquals(DetectedLanguage.HINGLISH, MessageAnalyzer.detectLanguage(res.primaryReply))
            assertFalse("Should not echo sender text verbatim", res.primaryReply.contains("kya kar raha hai bhai", ignoreCase = true))
            assertEquals(3, setOf(res.friendOption, res.chillOption, res.politeOption).size)
            res.primaryReply
        }
        assertEquals(ReplyStyle.entries.size, hinglishPrimaries.toSet().size)

        val hindiPrimaries = ReplyStyle.entries.map { style ->
            val res = OfflineFriendBrain.generateAutoReply(
                contactName = "अमित",
                incomingText = "कैसे हो भाई, कहाँ हो?",
                history = emptyList(),
                agent = agent,
                style = style,
                userDisplayName = "सूर्या",
                languageMode = ReplyLanguageMode.AUTO_DETECT
            )
            val hasDevanagari = res.primaryReply.any { it in '\u0900'..'\u097F' }
            assertTrue("Expected Hindi Devanagari reply for $style, got: ${res.primaryReply}", hasDevanagari)
            res.primaryReply
        }
        assertEquals(ReplyStyle.entries.size, hindiPrimaries.toSet().size)

        val forcedEnglish = OfflineFriendBrain.generateAutoReply(
            contactName = "Rohan",
            incomingText = "kya kar raha hai bhai",
            history = emptyList(),
            agent = agent,
            style = ReplyStyle.FRIEND,
            userDisplayName = "Surya",
            languageMode = ReplyLanguageMode.ENGLISH
        )
        assertTrue(forcedEnglish.primaryReply.contains("Rohan"))
    }

    @Test
    fun generateFriendChatReply_referencesAttachedPastConversationMemoryAndLanguages() {
        val thread = ConversationThread(
            id = "wa_elena",
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            contactName = "Elena Vance"
        )
        val referencedHistory = listOf(
            ChatMessage(
                threadId = thread.id,
                senderName = "Elena Vance",
                isIncoming = true,
                text = "Hey! Sorry I went quiet this week, work got chaotic."
            ),
            ChatMessage(
                threadId = thread.id,
                senderName = "Elena Vance",
                isIncoming = true,
                text = "Want to grab ramen on Friday night to catch up?"
            )
        )

        val replyAdvice = OfflineFriendBrain.generateFriendChatReply(
            userMessage = "How should I reply to her?",
            agent = buddyAgent(),
            history = emptyList(),
            referencedThread = thread,
            referencedHistory = referencedHistory,
            userDisplayName = "Surya"
        )

        assertTrue(replyAdvice.contains("Elena", ignoreCase = true))
        assertTrue(replyAdvice.contains("WhatsApp", ignoreCase = true))
        assertTrue(replyAdvice.contains("ramen", ignoreCase = true))

        val summaryReply = OfflineFriendBrain.generateFriendChatReply(
            userMessage = "Can you summarize this chat?",
            agent = buddyAgent(),
            history = listOf(
                FriendChatEntry(
                    sessionKey = "s1",
                    agentId = "agent_buddy",
                    agentName = "Buddy",
                    isUser = true,
                    text = "Hey Buddy",
                    referencedThreadId = thread.id
                )
            ),
            referencedThread = thread,
            referencedHistory = referencedHistory,
            userDisplayName = "Surya"
        )

        assertTrue(summaryReply.contains("Elena", ignoreCase = true))
        assertTrue(summaryReply.contains("2 saved message", ignoreCase = true))

        val hinglishChat = OfflineFriendBrain.generateFriendChatReply(
            userMessage = "bhai aaj bahut tension ho raha hai",
            agent = buddyAgent(),
            history = emptyList(),
            referencedThread = null,
            referencedHistory = emptyList(),
            userDisplayName = "Surya"
        )
        assertEquals(DetectedLanguage.HINGLISH, MessageAnalyzer.detectLanguage(hinglishChat))

        val hindiChat = OfflineFriendBrain.generateFriendChatReply(
            userMessage = "आज बहुत थकान लग रही है",
            agent = buddyAgent(),
            history = emptyList(),
            referencedThread = null,
            referencedHistory = emptyList(),
            userDisplayName = "Surya"
        )
        assertEquals(DetectedLanguage.HINDI_DEVANAGARI, MessageAnalyzer.detectLanguage(hindiChat))
    }

    @Test
    fun parseSuggestionsJson_handlesCleanFencedAndMalformedOutputs() {
        val client = AiProviderClient()
        val fallback = ReplySuggestions(
            primaryReply = "Fallback primary",
            friendOption = "Fallback friend",
            chillOption = "Fallback chill",
            politeOption = "Fallback polite",
            providerUsed = "Offline Friend Brain"
        )

        val cleanJson = """
            {
              "primary": "On my way in 5 mins!",
              "friend": "Heading out right now, see you soon!",
              "chill": "omw in 5",
              "polite": "Thank you for waiting — I am on my way and will arrive shortly."
            }
        """.trimIndent()
        val cleanParsed = client.parseSuggestionsJson(cleanJson, fallback, "Gemini Free")
        assertFalse(cleanParsed.usedFallback)
        assertNull(cleanParsed.errorNote)
        assertEquals("On my way in 5 mins!", cleanParsed.primaryReply)
        assertEquals("Heading out right now, see you soon!", cleanParsed.friendOption)
        assertEquals("omw in 5", cleanParsed.chillOption)
        assertEquals("Thank you for waiting — I am on my way and will arrive shortly.", cleanParsed.politeOption)
        assertEquals("Gemini Free", cleanParsed.providerUsed)

        val fencedJson = """
            Here are your replies:
            ```json
            {
              "primary": "Sure thing, sending it shortly!",
              "friend": "Gotcha, sending it over in a sec!",
              "chill": "yep sending soon",
              "polite": "Certainly, I will send that over shortly."
            }
            ```
        """.trimIndent()
        val fencedParsed = client.parseSuggestionsJson(fencedJson, fallback, "Groq Free")
        assertFalse(fencedParsed.usedFallback)
        assertEquals("Sure thing, sending it shortly!", fencedParsed.primaryReply)
        assertEquals("yep sending soon", fencedParsed.chillOption)

        val malformed = client.parseSuggestionsJson("Sorry, I cannot respond in JSON today.", fallback, "Groq Free")
        assertTrue(malformed.usedFallback)
        assertNotNull(malformed.errorNote)
        assertEquals(fallback.primaryReply, malformed.primaryReply)
        assertEquals(fallback.friendOption, malformed.friendOption)
        assertEquals(fallback.chillOption, malformed.chillOption)
        assertEquals(fallback.politeOption, malformed.politeOption)

        val emptyJson = client.parseSuggestionsJson("{}", fallback, "Groq Free")
        assertTrue(emptyJson.usedFallback)
        assertNotNull(emptyJson.errorNote)
        assertEquals(fallback.primaryReply, emptyJson.primaryReply)

        val nullFieldJson = """{"primary": "Hey there!", "friend": "Hey there!", "chill": null, "polite": null}"""
        val nullParsed = client.parseSuggestionsJson(nullFieldJson, fallback, "Gemini Free")
        assertFalse(nullParsed.usedFallback)
        assertEquals("Hey there!", nullParsed.primaryReply)
        assertEquals(fallback.chillOption, nullParsed.chillOption)
        assertEquals(fallback.politeOption, nullParsed.politeOption)
    }

    @Test
    fun promptBuilder_includesMemoryLanguageDirectivesAndDeduplicatesTrailingUserTurn() {
        val settings = AppSettings(
            userDisplayName = "Surya",
            userPersonaNotes = "Warm, concise",
            replyLanguageMode = ReplyLanguageMode.AUTO_DETECT
        )
        val thread = ConversationThread(
            id = "t_ref",
            packageName = "org.telegram.messenger",
            appName = "Telegram",
            contactName = "Noah"
        )
        val history = listOf(
            ChatMessage(threadId = "t_ref", senderName = "Noah", isIncoming = true, text = "Need help moving Sunday?")
        )

        val autoUserPrompt = PromptBuilder.buildAutoReplyUserPrompt("Noah", "Telegram", history, "Still free at 2pm?")
        assertTrue(autoUserPrompt.contains("\"primary\""))
        assertTrue(autoUserPrompt.contains("\"friend\""))
        assertTrue(autoUserPrompt.contains("\"chill\""))
        assertTrue(autoUserPrompt.contains("\"polite\""))
        assertTrue(autoUserPrompt.contains("Still free at 2pm?"))

        val hinglishSystemPrompt = PromptBuilder.buildAutoReplySystemPrompt(
            settings = settings,
            agent = buddyAgent(),
            effectiveStyle = ReplyStyle.FRIEND,
            thread = thread,
            incomingText = "Kya kar raha hai bhai?",
            history = emptyList()
        )
        assertTrue(hinglishSystemPrompt.contains("HINGLISH", ignoreCase = true))
        assertTrue(hinglishSystemPrompt.contains("NEVER echo", ignoreCase = true))

        val friendSystem = PromptBuilder.buildFriendChatSystemPrompt(settings, buddyAgent(), thread, history)
        assertTrue(friendSystem.contains("Noah"))
        assertTrue(friendSystem.contains("Telegram"))
        assertTrue(friendSystem.contains("Need help moving Sunday?"))

        val friendEntries = listOf(
            FriendChatEntry(sessionKey = "s", agentId = "agent_buddy", agentName = "Buddy", isUser = true, text = "Hey Buddy"),
            FriendChatEntry(sessionKey = "s", agentId = "agent_buddy", agentName = "Buddy", isUser = false, text = "Hey Surya!"),
            FriendChatEntry(sessionKey = "s", agentId = "agent_buddy", agentName = "Buddy", isUser = true, text = "Thoughts on Noah?")
        )
        val messages = PromptBuilder.buildFriendChatMessagesList(friendEntries, "Thoughts on Noah?")
        assertEquals(3, messages.size)
        assertEquals("user" to "Hey Buddy", messages[0])
        assertEquals("assistant" to "Hey Surya!", messages[1])
        assertEquals("user" to "Thoughts on Noah?", messages[2])
    }

    @Test
    fun directReplyParser_parsesEnglishHinglishAndFloatingIntents() {
        val p1 = DirectReplyParser.parseDirectReply("reply to Maya that I am on my way")
        assertNotNull(p1)
        assertEquals("Maya", p1?.contactQuery)
        assertNull(p1?.appHint)
        assertEquals("I am on my way", p1?.messageText)

        val p2 = DirectReplyParser.parseDirectReply("tell Rahul on instagram haan bhai 5 min")
        assertNotNull(p2)
        assertEquals("Rahul", p2?.contactQuery)
        assertEquals("instagram", p2?.appHint)
        assertEquals("haan bhai 5 min", p2?.messageText)

        val p3 = DirectReplyParser.parseDirectReply("send to Sara: good morning!")
        assertNotNull(p3)
        assertEquals("Sara", p3?.contactQuery)
        assertNull(p3?.appHint)
        assertEquals("good morning!", p3?.messageText)

        val p4 = DirectReplyParser.parseDirectReply("message Alex on whatsapp that let's meet at 6")
        assertNotNull(p4)
        assertEquals("Alex", p4?.contactQuery)
        assertEquals("whatsapp", p4?.appHint)
        assertEquals("let's meet at 6", p4?.messageText)

        val p5 = DirectReplyParser.parseDirectReply("Maya ko bolo ki abhi busy hu")
        assertNotNull(p5)
        assertEquals("Maya", p5?.contactQuery)
        assertNull(p5?.appHint)
        assertEquals("abhi busy hu", p5?.messageText)

        val p6 = DirectReplyParser.parseDirectReply("Rahul ko likh do ok")
        assertNotNull(p6)
        assertEquals("Rahul", p6?.contactQuery)
        assertNull(p6?.appHint)
        assertEquals("ok", p6?.messageText)

        assertNull(DirectReplyParser.parseDirectReply("Reply to "))
        assertNull(DirectReplyParser.parseDirectReply("tell me that I am doing well"))

        assertEquals(
            FloatingCommandIntent.DIRECT_REPLY,
            DirectReplyParser.detectIntent("reply to Maya: send me the news")
        )
        assertEquals(
            FloatingCommandIntent.NEWS_REQUEST,
            DirectReplyParser.detectIntent("latest tech news please")
        )
        assertEquals(
            FloatingCommandIntent.REPORT_REQUEST,
            DirectReplyParser.detectIntent("show AI reply report")
        )
        assertEquals(
            FloatingCommandIntent.NORMAL_CHAT,
            DirectReplyParser.detectIntent("Hey Buddy, how are you today?")
        )

        assertEquals("tech", DirectReplyParser.extractNewsTopic("tech news"))
        assertEquals("sports", DirectReplyParser.extractNewsTopic("sports news"))
        assertNull(DirectReplyParser.extractNewsTopic("news"))
        assertNull(DirectReplyParser.extractNewsTopic("📰 Latest News"))
    }

    @Test
    fun freeNewsFetcher_parsesRssXmlAndHandlesEmptyOrMalformedInput() {
        val sampleRss = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <title>Top Stories - Google News</title>
                <item>
                  <title>Android 16 brings smarter notifications - The Verge</title>
                  <pubDate>Tue, 08 Dec 2026 10:15:00 GMT</pubDate>
                  <source>The Verge</source>
                </item>
                <item>
                  <title>Open-source AI models run faster on mobile</title>
                  <pubDate>Tue, 08 Dec 2026 09:00:00 GMT</pubDate>
                  <source>TechCrunch</source>
                </item>
                <item>
                  <title>Third headline ignored when maxItems is 2</title>
                  <pubDate>Tue, 08 Dec 2026 08:00:00 GMT</pubDate>
                  <source>BBC</source>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val parsed = FreeNewsFetcher.parseRssXml(sampleRss, maxItems = 2)
        assertEquals(2, parsed.size)
        assertEquals("Android 16 brings smarter notifications", parsed[0].title)
        assertEquals("The Verge", parsed[0].source)
        assertEquals("Tue, 08 Dec 2026 10:15:00 GMT", parsed[0].publishedAt)
        assertEquals("Open-source AI models run faster on mobile", parsed[1].title)
        assertEquals("TechCrunch", parsed[1].source)

        assertTrue(FreeNewsFetcher.parseRssXml("").isEmpty())
        assertTrue(FreeNewsFetcher.parseRssXml("<not-valid-xml").isEmpty())
    }

    @Test
    fun voiceCommandHelper_handlesStopCommandsSanitizationAndTtsLocale() {
        assertTrue(VoiceCommandHelper.isStopVoiceCommand("stop"))
        assertTrue(VoiceCommandHelper.isStopVoiceCommand("Stop!"))
        assertTrue(VoiceCommandHelper.isStopVoiceCommand("stop listening"))
        assertTrue(VoiceCommandHelper.isStopVoiceCommand("stop talking"))
        assertTrue(VoiceCommandHelper.isStopVoiceCommand("chup ho jao"))
        assertTrue(VoiceCommandHelper.isStopVoiceCommand("bas karo"))
        assertTrue(VoiceCommandHelper.isStopVoiceCommand("band karo"))
        assertTrue(VoiceCommandHelper.isStopVoiceCommand("ruk jao"))
        assertTrue(VoiceCommandHelper.isStopVoiceCommand("bye buddy"))
        assertTrue(VoiceCommandHelper.isStopVoiceCommand("exit voice"))

        assertFalse(VoiceCommandHelper.isStopVoiceCommand("I am at the bus stop"))
        assertFalse(VoiceCommandHelper.isStopVoiceCommand("bus stop par hu"))
        assertFalse(VoiceCommandHelper.isStopVoiceCommand("next stop is metro"))
        assertFalse(VoiceCommandHelper.isStopVoiceCommand(""))

        val rawSpeech = """
            📰 **Morning Brief**
            • *Weather*: Sunny today! 😊
            • Check __details__ at https://example.com/news
            #updates `ready`
        """.trimIndent()
        val sanitized = VoiceCommandHelper.sanitizeForSpeech(rawSpeech)
        assertFalse(sanitized.contains("**"))
        assertFalse(sanitized.contains("*"))
        assertFalse(sanitized.contains("__"))
        assertFalse(sanitized.contains("`"))
        assertFalse(sanitized.contains("#"))
        assertFalse(sanitized.contains("https://"))
        assertFalse(sanitized.contains("📰"))
        assertFalse(sanitized.contains("😊"))
        assertTrue(sanitized.contains("Morning Brief."))
        assertTrue(sanitized.contains("link"))
        assertTrue(sanitized.contains("updates ready"))

        assertEquals("hi-IN", VoiceCommandHelper.preferredTtsLanguageTag("नमस्ते दोस्त, कैसे हो?", "en-IN"))
        assertEquals("en-IN", VoiceCommandHelper.preferredTtsLanguageTag("Haan bhai sab badhiya", "en-IN"))
        assertEquals("en-US", VoiceCommandHelper.preferredTtsLanguageTag("Good morning!", "en-US"))
        assertEquals("en-IN", VoiceCommandHelper.preferredTtsLanguageTag("Hello!", ""))
    }

    @Test
    fun elevenLabsTtsClient_buildsValidTtsPayload() {
        val client = ElevenLabsTtsClient()
        val payloadJson = client.buildTtsPayload("  Hey there, I'm on the line!  ")
        val root = JSONObject(payloadJson)
        assertEquals("Hey there, I'm on the line!", root.getString("text"))
        assertEquals("eleven_multilingual_v2", root.getString("model_id"))

        val voiceSettings = root.getJSONObject("voice_settings")
        assertEquals(0.45, voiceSettings.getDouble("stability"), 0.0001)
        assertEquals(0.78, voiceSettings.getDouble("similarity_boost"), 0.0001)
        assertEquals(0.35, voiceSettings.getDouble("style"), 0.0001)

        val customPayload = JSONObject(client.buildTtsPayload("Hello", ""))
        assertEquals("eleven_multilingual_v2", customPayload.getString("model_id"))
        assertEquals("eleven_flash_v2_5", ElevenLabsTtsClient.FAST_FLASH_MODEL)
    }

    @Test
    fun promptBuilder_respectsMaxHistoryItemsForFastCallMode() {
        val entries = (1..12).map { idx ->
            FriendChatEntry(
                sessionKey = "s",
                agentId = "agent_buddy",
                agentName = "Buddy",
                isUser = idx % 2 == 1,
                text = "Turn $idx"
            )
        }
        val capped = PromptBuilder.buildFriendChatMessagesList(entries, "Latest question", maxHistoryItems = 8)
        assertEquals(9, capped.size)
        assertEquals("user" to "Turn 5", capped.first())
        assertEquals("user" to "Latest question", capped.last())
    }

    @Test
    fun promptBuilder_includesSpokenCallModeInstructionsWhenEnabled() {
        val settings = AppSettings(userDisplayName = "Surya")
        val regularPrompt = PromptBuilder.buildFriendChatSystemPrompt(
            settings = settings,
            agent = buddyAgent(),
            referencedThread = null,
            referencedHistory = emptyList(),
            userMessage = "Hey Buddy",
            spokenCallMode = false
        )
        assertFalse(regularPrompt.contains("LIVE VOICE PHONE CALL"))

        val callPrompt = PromptBuilder.buildFriendChatSystemPrompt(
            settings = settings,
            agent = buddyAgent(),
            referencedThread = null,
            referencedHistory = emptyList(),
            userMessage = "Hey Buddy",
            spokenCallMode = true
        )
        assertTrue(callPrompt.contains("LIVE VOICE PHONE CALL"))
        assertTrue(callPrompt.contains("Never use markdown, bullet points, asterisks, or emojis."))
    }

    @Test
    fun screenActionParser_parsesCommandsWithoutHijackingDirectReplies() {
        assertEquals(
            ScreenCommand.SearchInApp(appQuery = "YouTube", searchQuery = "lofi music"),
            ScreenActionParser.parse("open YouTube and search lofi music")
        )
        assertEquals(
            ScreenCommand.SearchInApp(appQuery = "YouTube", searchQuery = "lofi music"),
            ScreenActionParser.parse("search lofi music on YouTube")
        )
        assertEquals(
            ScreenCommand.SearchInApp(appQuery = null, searchQuery = "pizza"),
            ScreenActionParser.parse("search pizza")
        )
        assertEquals(
            ScreenCommand.OpenApp("WhatsApp"),
            ScreenActionParser.parse("open WhatsApp")
        )
        assertEquals(
            ScreenCommand.OpenApp("Instagram"),
            ScreenActionParser.parse("Instagram kholo")
        )
        assertEquals(
            ScreenCommand.TypeText("hello friend", submit = false),
            ScreenActionParser.parse("type hello friend")
        )
        assertEquals(
            ScreenCommand.TypeText("I am busy", submit = false),
            ScreenActionParser.parse("likho I am busy")
        )
        assertEquals(
            ScreenCommand.TapTarget("Send"),
            ScreenActionParser.parse("tap Send")
        )
        assertEquals(
            ScreenCommand.TapTarget("Subscribe"),
            ScreenActionParser.parse("click Subscribe")
        )
        assertEquals(
            ScreenCommand.Scroll("down"),
            ScreenActionParser.parse("scroll down")
        )
        assertEquals(
            ScreenCommand.Scroll("down"),
            ScreenActionParser.parse("niche scroll karo")
        )
        assertEquals(
            ScreenCommand.Scroll("up"),
            ScreenActionParser.parse("scroll up")
        )
        assertEquals(
            ScreenCommand.GlobalNav("back"),
            ScreenActionParser.parse("go back")
        )
        assertEquals(
            ScreenCommand.GlobalNav("home"),
            ScreenActionParser.parse("go home")
        )
        assertEquals(
            ScreenCommand.GlobalNav("recents"),
            ScreenActionParser.parse("open recents")
        )
        assertEquals(
            ScreenCommand.ReadScreen,
            ScreenActionParser.parse("what is on my screen")
        )
        assertEquals(
            ScreenCommand.ReadScreen,
            ScreenActionParser.parse("read my screen")
        )

        // Must NOT hijack DirectReplyParser messaging commands
        assertNull(ScreenActionParser.parse("reply to Maya that I am on my way"))
        assertNull(ScreenActionParser.parse("tell Rahul on instagram haan bhai 5 min"))
        assertNull(ScreenActionParser.parse("Maya ko bolo ki abhi busy hu"))
    }

    @Test
    fun offlineFriendBrainAndPromptBuilder_useRecentAutomationDigest() {
        val digest = """
            - [WhatsApp] Maya: Incoming: "Where are you?" | AI Replied (Buddy): "On my way!"
            - [Instagram] Rahul: Incoming: "Kal milte hai?" | Pending Draft: "Haan bhai!"
        """.trimIndent()

        val systemPrompt = PromptBuilder.buildFriendChatSystemPrompt(
            settings = AppSettings(userDisplayName = "Surya"),
            agent = buddyAgent(),
            referencedThread = null,
            referencedHistory = emptyList(),
            userMessage = "What did Maya text?",
            recentAutomationDigest = digest
        )
        assertTrue(systemPrompt.contains("RECENT AUTOMATION MESSAGES & REPLIES"))
        assertTrue(systemPrompt.contains("Maya"))

        val reply = OfflineFriendBrain.generateFriendChatReply(
            userMessage = "What did Maya text and what did you reply?",
            agent = buddyAgent(),
            history = emptyList(),
            referencedThread = null,
            referencedHistory = emptyList(),
            userDisplayName = "Surya",
            recentAutomationDigest = digest
        )
        assertTrue(reply.contains("Maya"))
        assertTrue(reply.contains("Where are you?"))
        assertTrue(reply.contains("On my way!"))
    }

    @Test
    fun specialFeaturesAnalyzer_detectsOtpFollowUpAndTranslates() {
        assertTrue(SpecialFeaturesAnalyzer.isSensitiveOtpOrBankMessage("Your OTP is 482910 for login."))
        assertTrue(SpecialFeaturesAnalyzer.isSensitiveOtpOrBankMessage("Rs. 1,500 debited from account ending 4321"))
        assertTrue(SpecialFeaturesAnalyzer.isSensitiveOtpOrBankMessage("Your 2FA verification code is 991245"))
        assertTrue(SpecialFeaturesAnalyzer.isSensitiveOtpOrBankMessage("Bank login code: 654321"))
        assertFalse(SpecialFeaturesAnalyzer.isSensitiveOtpOrBankMessage("Hey where are you?"))
        assertFalse(SpecialFeaturesAnalyzer.isSensitiveOtpOrBankMessage("See you at 6"))

        val hint1 = SpecialFeaturesAnalyzer.extractFollowUpHint("Can you call me tomorrow at 5?")
        assertNotNull(hint1)
        assertTrue(hint1!!.contains("call me tomorrow", ignoreCase = true))

        val hint2 = SpecialFeaturesAnalyzer.extractFollowUpHint("kal milte hai shaam ko")
        assertNotNull(hint2)
        assertNull(SpecialFeaturesAnalyzer.extractFollowUpHint("Haha nice meme!"))

        val gloss = SpecialFeaturesAnalyzer.offlineTranslateToEnglish("kya kar raha hai bhai")
        assertTrue(gloss.contains("what are you doing", ignoreCase = true))
    }

    @Test
    fun promptBuilder_includesContactNotesQuickStatusAndPersonalityDirectives() {
        val settings = AppSettings(
            userDisplayName = "Surya",
            quickStatusMode = QuickStatusMode.DRIVING,
            replyLength = ReplyLength.SHORT,
            emojiLevel = EmojiLevel.NONE
        )
        val thread = ConversationThread(
            id = "t_vip",
            packageName = "com.whatsapp",
            appName = "WhatsApp",
            contactName = "Maya",
            contactNotes = "College bestie, loves concise replies"
        )

        val systemPrompt = PromptBuilder.buildAutoReplySystemPrompt(
            settings = settings,
            agent = buddyAgent(),
            effectiveStyle = ReplyStyle.FRIEND,
            thread = thread,
            incomingText = "Where are you?",
            history = emptyList()
        )
        assertTrue(systemPrompt.contains("CONTACT MEMORY NOTES: College bestie, loves concise replies"))
        assertTrue(systemPrompt.contains(QuickStatusMode.DRIVING.autoReplyNote))
        assertTrue(systemPrompt.contains(ReplyLength.SHORT.directive))
        assertTrue(systemPrompt.contains(EmojiLevel.NONE.directive))
    }

    @Test
    fun errorHuntRegressions_parsersOtpExpiryAndHindiGreeting() {
        // 1. ScreenActionParser trailing punctuation
        assertEquals(
            ScreenCommand.SearchInApp(appQuery = "YouTube", searchQuery = "lofi music"),
            ScreenActionParser.parse("search lofi music on YouTube?")
        )
        assertEquals(
            ScreenCommand.OpenApp("YouTube"),
            ScreenActionParser.parse("YouTube kholo!")
        )

        // 2. SpecialFeaturesAnalyzer word-boundary OTP guard (no false positives on substrings)
        assertFalse(SpecialFeaturesAnalyzer.isSensitiveOtpOrBankMessage("Going shopping at 2026"))
        assertFalse(SpecialFeaturesAnalyzer.isSensitiveOtpOrBankMessage("Typing 1234 lines today"))
        assertFalse(SpecialFeaturesAnalyzer.isSensitiveOtpOrBankMessage("My zipcode is 560001"))
        assertFalse(SpecialFeaturesAnalyzer.isSensitiveOtpOrBankMessage("Sent a postcard in 2025"))

        // 3. PromptBuilder expired QuickStatusMode should not inject autoReplyNote
        val expiredSettings = AppSettings(
            userDisplayName = "Surya",
            quickStatusMode = QuickStatusMode.DRIVING,
            quickStatusExpiresAtMs = 1_000L
        )
        val expiredPrompt = PromptBuilder.buildAutoReplySystemPrompt(
            settings = expiredSettings,
            agent = buddyAgent(),
            effectiveStyle = ReplyStyle.FRIEND,
            thread = ConversationThread("t1", "com.whatsapp", "WhatsApp", "Maya"),
            incomingText = "Hey!",
            history = emptyList()
        )
        assertFalse(expiredPrompt.contains(QuickStatusMode.DRIVING.autoReplyNote))

        // 4. OfflineFriendBrain Hindi greeting & referencedHistory language fallback
        val hindiGreeting = OfflineFriendBrain.generateFriendChatReply(
            userMessage = "नमस्ते",
            agent = buddyAgent(),
            history = emptyList(),
            referencedThread = null,
            referencedHistory = emptyList(),
            userDisplayName = "Surya"
        )
        assertEquals(DetectedLanguage.HINDI_DEVANAGARI, MessageAnalyzer.detectLanguage(hindiGreeting))

        val hinglishThread = ConversationThread("t_hi", "com.whatsapp", "WhatsApp", "Rohan")
        val hinglishReply = OfflineFriendBrain.generateFriendChatReply(
            userMessage = "ok?",
            agent = buddyAgent(),
            history = emptyList(),
            referencedThread = hinglishThread,
            referencedHistory = listOf(
                ChatMessage(threadId = "t_hi", senderName = "Rohan", isIncoming = true, text = "Kal milte hai bhai")
            ),
            userDisplayName = "Surya"
        )
        assertEquals(DetectedLanguage.HINGLISH, MessageAnalyzer.detectLanguage(hinglishReply))

        // 5. DirectReplyParser rejects indefinite/negation pronouns
        assertNull(DirectReplyParser.parseDirectReply("kisi ko mat bolo ki main ghar pe hu"))
        assertNull(DirectReplyParser.parseDirectReply("sab ko bolo ki kal milte hai"))
    }
}
