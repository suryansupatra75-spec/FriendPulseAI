package com.friendpulse.ai.ai

import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.AiProviderType
import com.friendpulse.ai.model.AppSettings
import com.friendpulse.ai.model.ChatMessage
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.model.ReplySuggestions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Multi-provider AI client supporting zero-cost Offline Friend Brain, Google Gemini Free Tier,
 * Groq Free Tier, and OpenAI-compatible endpoints (OpenRouter Free / local Ollama) via HttpURLConnection.
 */
class AiProviderClient {

    companion object {
        private const val CONNECT_TIMEOUT_MS = 12_000
        private const val READ_TIMEOUT_MS = 22_000
        private const val MAX_TOKENS = 600
        private const val TEMPERATURE = 0.7
    }

    suspend fun generateAutoReplySuggestions(
        settings: AppSettings,
        agent: AiAgent,
        style: ReplyStyle,
        thread: ConversationThread,
        history: List<ChatMessage>,
        incomingText: String
    ): ReplySuggestions {
        val offlineFallback = OfflineFriendBrain.generateAutoReply(
            contactName = thread.contactName,
            incomingText = incomingText,
            history = history,
            agent = agent,
            style = style,
            userDisplayName = settings.userDisplayName,
            languageMode = settings.replyLanguageMode
        )

        if (settings.providerType == AiProviderType.OFFLINE_FRIEND) {
            return offlineFallback
        }

        val validationError = validateProviderConfig(settings)
        if (validationError != null) {
            return offlineFallback.copy(
                usedFallback = true,
                errorNote = validationError
            )
        }

        val systemPrompt = PromptBuilder.buildAutoReplySystemPrompt(
            settings = settings,
            agent = agent,
            effectiveStyle = style,
            thread = thread,
            incomingText = incomingText,
            history = history
        )
        val userPrompt = PromptBuilder.buildAutoReplyUserPrompt(
            contactName = thread.contactName,
            appName = thread.appName,
            history = history,
            incomingText = incomingText
        )

        return withContext(Dispatchers.IO) {
            val response = requestCompletion(
                settings = settings,
                systemPrompt = systemPrompt,
                messages = listOf("user" to userPrompt),
                maxOutputTokens = MAX_TOKENS
            )
            response.fold(
                onSuccess = { rawText ->
                    parseSuggestionsJson(
                        rawText = rawText,
                        fallback = offlineFallback,
                        providerUsed = providerBadge(settings)
                    )
                },
                onFailure = { error ->
                    offlineFallback.copy(
                        usedFallback = true,
                        errorNote = error.message ?: "Remote AI request failed; used Offline Friend Brain."
                    )
                }
            )
        }
    }

    suspend fun generateFriendChatReply(
        settings: AppSettings,
        agent: AiAgent,
        userMessage: String,
        friendHistory: List<FriendChatEntry>,
        referencedThread: ConversationThread?,
        referencedHistory: List<ChatMessage>,
        spokenCallMode: Boolean = false,
        recentAutomationDigest: String = ""
    ): Pair<String, String> {
        val offlineReply = OfflineFriendBrain.generateFriendChatReply(
            userMessage = userMessage,
            agent = agent,
            history = friendHistory,
            referencedThread = referencedThread,
            referencedHistory = referencedHistory,
            userDisplayName = settings.userDisplayName,
            languageMode = settings.replyLanguageMode,
            recentAutomationDigest = recentAutomationDigest
        )

        if (settings.providerType == AiProviderType.OFFLINE_FRIEND) {
            return offlineReply to AiProviderType.OFFLINE_FRIEND.label
        }

        val validationError = validateProviderConfig(settings)
        if (validationError != null) {
            return offlineReply to "Offline Fallback ($validationError)"
        }

        val systemPrompt = PromptBuilder.buildFriendChatSystemPrompt(
            settings = settings,
            agent = agent,
            referencedThread = referencedThread,
            referencedHistory = referencedHistory,
            userMessage = userMessage,
            spokenCallMode = spokenCallMode,
            recentAutomationDigest = recentAutomationDigest
        )
        val messages = PromptBuilder.buildFriendChatMessagesList(
            friendHistory = friendHistory,
            userMessage = userMessage,
            maxHistoryItems = if (spokenCallMode) 8 else 16
        )

        val maxTokens = if (spokenCallMode) 140 else 400
        val connectTimeout = if (spokenCallMode) 10_000 else CONNECT_TIMEOUT_MS
        val readTimeout = if (spokenCallMode) 12_000 else 18_000

        return withContext(Dispatchers.IO) {
            val response = requestCompletion(
                settings = settings,
                systemPrompt = systemPrompt,
                messages = messages,
                maxOutputTokens = maxTokens,
                connectTimeoutMs = connectTimeout,
                readTimeoutMs = readTimeout
            )
            response.fold(
                onSuccess = { rawText ->
                    val cleaned = rawText.trim()
                    if (cleaned.isNotEmpty()) {
                        cleaned to providerBadge(settings)
                    } else {
                        offlineReply to "Offline Fallback (Empty AI response)"
                    }
                },
                onFailure = { error ->
                    val reason = (error.message ?: "Network error").take(48)
                    offlineReply to "Offline Fallback ($reason)"
                }
            )
        }
    }

    suspend fun testConnection(settings: AppSettings): Result<String> {
        if (settings.providerType == AiProviderType.OFFLINE_FRIEND) {
            return Result.success("Offline Friend Brain is active and ready (zero setup, $0 cost).")
        }

        val validationError = validateProviderConfig(settings)
        if (validationError != null) {
            return Result.failure(IllegalStateException(validationError))
        }

        return withContext(Dispatchers.IO) {
            val response = requestCompletion(
                settings = settings,
                systemPrompt = "You are a connectivity test responder. Keep your answer under 10 words.",
                messages = listOf("user" to "Reply with: FriendPulse AI connected!")
            )
            response.map { raw ->
                val snippet = raw.trim().replace(Regex("\\s+"), " ").take(80)
                "Connected to ${providerBadge(settings)}: $snippet"
            }
        }
    }

    suspend fun translateText(
        settings: AppSettings,
        text: String,
        targetLanguage: String = "English"
    ): String {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return ""

        val offline = SpecialFeaturesAnalyzer.offlineTranslateToEnglish(cleaned)
        if (settings.providerType == AiProviderType.OFFLINE_FRIEND || validateProviderConfig(settings) != null) {
            return offline
        }

        return withContext(Dispatchers.IO) {
            val response = requestCompletion(
                settings = settings,
                systemPrompt = "You are a concise translator. Translate the user's message naturally into $targetLanguage. Return ONLY the translation with no extra commentary.",
                messages = listOf("user" to cleaned),
                maxOutputTokens = 160,
                connectTimeoutMs = 10_000,
                readTimeoutMs = 12_000
            )
            response.getOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: offline
        }
    }

    suspend fun summarizeDailyCatchUp(
        settings: AppSettings,
        rawDigest: String
    ): String {
        val cleaned = rawDigest.trim()
        if (cleaned.isEmpty()) {
            return "All caught up! No new messages or open follow-ups today."
        }

        val offlineSummary = "📋 Today's Catch-Up:\n$cleaned"
        if (settings.providerType == AiProviderType.OFFLINE_FRIEND || validateProviderConfig(settings) != null) {
            return offlineSummary
        }

        return withContext(Dispatchers.IO) {
            val response = requestCompletion(
                settings = settings,
                systemPrompt = "Summarize these recent chats and open follow-up reminders into a crisp, friendly 'What You Missed' catch-up brief in 3 to 5 short bullet points.",
                messages = listOf("user" to cleaned),
                maxOutputTokens = 260,
                connectTimeoutMs = 10_000,
                readTimeoutMs = 14_000
            )
            response.getOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: offlineSummary
        }
    }

    /**
     * Parses model JSON output into ReplySuggestions, stripping markdown code fences if present
     * and gracefully falling back to [fallback] if parsing fails or fields are empty.
     */
    fun parseSuggestionsJson(
        rawText: String,
        fallback: ReplySuggestions,
        providerUsed: String
    ): ReplySuggestions {
        val jsonPayload = extractJsonObjectText(rawText)
        if (jsonPayload == null) {
            return fallback.copy(
                usedFallback = true,
                errorNote = "Model output did not contain valid JSON; used Offline Friend Brain."
            )
        }

        return try {
            val json = JSONObject(jsonPayload)
            val parsedPrimary = json.optCleanString("primary")
            val parsedFriend = json.optCleanString("friend")
            val parsedChill = json.optCleanString("chill")
            val parsedPolite = json.optCleanString("polite")

            if (parsedPrimary.isEmpty() && parsedFriend.isEmpty() && parsedChill.isEmpty() && parsedPolite.isEmpty()) {
                fallback.copy(
                    usedFallback = true,
                    errorNote = "Model JSON did not include reply fields; used Offline Friend Brain."
                )
            } else {
                val friend = parsedFriend.ifEmpty { fallback.friendOption }
                val chill = parsedChill.ifEmpty { fallback.chillOption }
                val polite = parsedPolite.ifEmpty { fallback.politeOption }
                val primary = parsedPrimary
                    .ifEmpty { parsedFriend }
                    .ifEmpty { fallback.primaryReply }

                ReplySuggestions(
                    primaryReply = primary,
                    friendOption = friend,
                    chillOption = chill,
                    politeOption = polite,
                    providerUsed = providerUsed.ifBlank { fallback.providerUsed },
                    usedFallback = false,
                    errorNote = null
                )
            }
        } catch (ex: JSONException) {
            fallback.copy(
                usedFallback = true,
                errorNote = "Malformed JSON from AI (${ex.message ?: "parse error"}); used Offline Friend Brain."
            )
        }
    }

    private fun extractJsonObjectText(rawText: String): String? {
        var cleaned = rawText.trim()
        if (cleaned.isEmpty()) return null

        // Strip ```json ... ``` or ``` ... ``` fences when models wrap JSON in markdown.
        val fenceRegex = Regex("```(?:json)?\\s*([\\s\\S]*?)\\s*```", RegexOption.IGNORE_CASE)
        val fencedMatch = fenceRegex.find(cleaned)
        if (fencedMatch != null) {
            cleaned = fencedMatch.groupValues[1].trim()
        }

        val startIdx = cleaned.indexOf('{')
        val endIdx = cleaned.lastIndexOf('}')
        if (startIdx == -1 || endIdx <= startIdx) {
            return null
        }
        return cleaned.substring(startIdx, endIdx + 1)
    }

    private fun validateProviderConfig(settings: AppSettings): String? {
        val baseUrl = settings.effectiveBaseUrl()
        if (baseUrl.isBlank()) {
            return "Missing base URL for ${settings.providerType.label}."
        }

        val apiKey = settings.apiKey.trim()
        if (settings.providerType.requiresKey && apiKey.isEmpty()) {
            return "API key missing for ${settings.providerType.label}."
        }

        val isOpenRouter = baseUrl.lowercase(Locale.ROOT).contains("openrouter.ai")
        if (settings.providerType == AiProviderType.OPENAI_COMPATIBLE && isOpenRouter && apiKey.isEmpty()) {
            return "Add a free OpenRouter API key or point Base URL to local Ollama."
        }
        return null
    }

    private fun requestCompletion(
        settings: AppSettings,
        systemPrompt: String,
        messages: List<Pair<String, String>>,
        maxOutputTokens: Int = 400,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = 18_000
    ): Result<String> {
        return when (settings.providerType) {
            AiProviderType.OFFLINE_FRIEND -> Result.failure(IllegalStateException("Offline mode does not use HTTP."))
            AiProviderType.GEMINI_FREE -> callGemini(
                settings = settings,
                systemPrompt = systemPrompt,
                messages = messages,
                maxOutputTokens = maxOutputTokens,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs
            )
            AiProviderType.GROQ_FREE,
            AiProviderType.OPENAI_COMPATIBLE -> callOpenAiCompatible(
                settings = settings,
                systemPrompt = systemPrompt,
                messages = messages,
                maxOutputTokens = maxOutputTokens,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs
            )
        }
    }

    private fun callGemini(
        settings: AppSettings,
        systemPrompt: String,
        messages: List<Pair<String, String>>,
        maxOutputTokens: Int = 400,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = 18_000
    ): Result<String> {
        val baseUrl = settings.effectiveBaseUrl().trimEnd('/')
        val model = settings.effectiveModelName().removePrefix("models/")
        val encodedKey = URLEncoder.encode(settings.apiKey.trim(), StandardCharsets.UTF_8.name())
        val endpoint = "$baseUrl/v1beta/models/$model:generateContent?key=$encodedKey"

        val contentsArray = JSONArray()
        for ((role, text) in messages) {
            val geminiRole = if (role == "assistant") "model" else "user"
            val parts = JSONArray().put(JSONObject().put("text", text))
            contentsArray.put(
                JSONObject()
                    .put("role", geminiRole)
                    .put("parts", parts)
            )
        }

        val payload = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )
            .put("contents", contentsArray)
            .put(
                "generationConfig",
                JSONObject()
                    .put("temperature", TEMPERATURE)
                    .put("maxOutputTokens", maxOutputTokens)
            )

        return executePostJson(
            urlString = endpoint,
            headers = mapOf("Content-Type" to "application/json"),
            body = payload.toString(),
            connectTimeoutMs = connectTimeoutMs,
            readTimeoutMs = readTimeoutMs
        ).mapCatching { responseBody ->
            val root = JSONObject(responseBody)
            val candidates = root.optJSONArray("candidates")
                ?: throw IllegalStateException("Gemini returned no candidates.")
            if (candidates.length() == 0) {
                throw IllegalStateException("Gemini returned an empty candidates list.")
            }
            val content = candidates.getJSONObject(0).optJSONObject("content")
                ?: throw IllegalStateException("Gemini response missing content.")
            val parts = content.optJSONArray("parts")
                ?: throw IllegalStateException("Gemini response missing parts.")
            val combined = buildString {
                for (i in 0 until parts.length()) {
                    val partText = parts.optJSONObject(i)?.optCleanString("text").orEmpty()
                    if (partText.isNotEmpty()) append(partText)
                }
            }.trim()
            if (combined.isEmpty()) {
                throw IllegalStateException("Gemini returned empty text.")
            }
            combined
        }
    }

    private fun callOpenAiCompatible(
        settings: AppSettings,
        systemPrompt: String,
        messages: List<Pair<String, String>>,
        maxOutputTokens: Int = 400,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = 18_000
    ): Result<String> {
        val rawBase = settings.effectiveBaseUrl().trimEnd('/')
        val endpoint = if (rawBase.endsWith("/chat/completions")) {
            rawBase
        } else {
            "$rawBase/chat/completions"
        }

        val messageArray = JSONArray()
        if (systemPrompt.isNotBlank()) {
            messageArray.put(
                JSONObject()
                    .put("role", "system")
                    .put("content", systemPrompt)
            )
        }
        for ((role, text) in messages) {
            messageArray.put(
                JSONObject()
                    .put("role", role)
                    .put("content", text)
            )
        }

        val payload = JSONObject()
            .put("model", settings.effectiveModelName())
            .put("messages", messageArray)
            .put("temperature", TEMPERATURE)
            .put("max_tokens", maxOutputTokens)

        val headers = linkedMapOf("Content-Type" to "application/json")
        val trimmedKey = settings.apiKey.trim()
        if (trimmedKey.isNotEmpty()) {
            headers["Authorization"] = "Bearer $trimmedKey"
        }

        return executePostJson(
            urlString = endpoint,
            headers = headers,
            body = payload.toString(),
            connectTimeoutMs = connectTimeoutMs,
            readTimeoutMs = readTimeoutMs
        ).mapCatching { responseBody ->
            val root = JSONObject(responseBody)
            val choices = root.optJSONArray("choices")
                ?: throw IllegalStateException("Provider returned no choices.")
            if (choices.length() == 0) {
                throw IllegalStateException("Provider returned an empty choices array.")
            }
            val messageObj = choices.getJSONObject(0).optJSONObject("message")
                ?: throw IllegalStateException("Provider choice missing message.")
            val rawContent = messageObj.opt("content")
            val text = when (rawContent) {
                is String -> rawContent.trim()
                is JSONArray -> buildString {
                    for (i in 0 until rawContent.length()) {
                        val block = rawContent.optJSONObject(i)
                        val chunk = block?.optCleanString("text").orEmpty()
                        if (chunk.isNotEmpty()) append(chunk)
                    }
                }.trim()
                else -> ""
            }
            if (text.isEmpty()) {
                throw IllegalStateException("Provider returned empty message content.")
            }
            text
        }
    }

    private fun executePostJson(
        urlString: String,
        headers: Map<String, String>,
        body: String,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS
    ): Result<String> {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                doInput = true
                doOutput = true
                for ((key, value) in headers) {
                    setRequestProperty(key, value)
                }
            }

            OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(body)
                writer.flush()
            }

            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val responseText = if (stream != null) {
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                    reader.readText()
                }
            } else {
                ""
            }

            if (statusCode in 200..299) {
                Result.success(responseText)
            } else {
                Result.failure(IllegalStateException(formatHttpError(statusCode, responseText)))
            }
        } catch (ex: Exception) {
            Result.failure(ex)
        } finally {
            connection?.disconnect()
        }
    }

    private fun formatHttpError(statusCode: Int, responseText: String): String {
        val parsedDetail = try {
            val json = JSONObject(responseText)
            val errObj = json.optJSONObject("error")
            errObj?.optCleanString("message").orEmpty()
                .ifEmpty { json.optCleanString("message") }
        } catch (_: Exception) {
            ""
        }

        return when (statusCode) {
            401, 403 -> "Unauthorized / invalid API key (HTTP $statusCode)" +
                if (parsedDetail.isNotEmpty()) ": $parsedDetail" else ""
            429 -> "Rate limit hit (HTTP 429)" +
                if (parsedDetail.isNotEmpty()) ": $parsedDetail" else ""
            404 -> "Model or endpoint not found (HTTP 404)" +
                if (parsedDetail.isNotEmpty()) ": $parsedDetail" else ""
            else -> "HTTP $statusCode error" +
                if (parsedDetail.isNotEmpty()) ": $parsedDetail" else ""
        }
    }

    private fun providerBadge(settings: AppSettings): String =
        "${settings.providerType.label} (${settings.effectiveModelName()})"

    private fun JSONObject.optCleanString(key: String): String {
        if (!has(key) || isNull(key)) return ""
        val value = opt(key) ?: return ""
        if (value == JSONObject.NULL) return ""
        return value.toString().trim()
    }
}
