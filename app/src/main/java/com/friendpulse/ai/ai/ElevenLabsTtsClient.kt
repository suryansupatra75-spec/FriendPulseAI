package com.friendpulse.ai.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin client for ElevenLabs Text-to-Speech synthesis and voice-key verification
 * over HttpURLConnection (zero Android framework dependencies).
 */
class ElevenLabsTtsClient {

    companion object {
        private const val BASE_URL = "https://api.elevenlabs.io/v1"
        private const val DEFAULT_VOICE_ID = "21m00Tcm4TlvDq8ikWAM"
        private const val DEFAULT_MODEL_ID = "eleven_multilingual_v2"
        const val FAST_FLASH_MODEL = "eleven_flash_v2_5"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 15_000
    }

    fun buildTtsPayload(
        text: String,
        modelId: String = DEFAULT_MODEL_ID
    ): String {
        val effectiveModel = modelId.trim().ifEmpty { DEFAULT_MODEL_ID }
        val voiceSettings = JSONObject()
            .put("stability", 0.45)
            .put("similarity_boost", 0.78)
            .put("style", 0.35)

        return JSONObject()
            .put("text", text.trim())
            .put("model_id", effectiveModel)
            .put("voice_settings", voiceSettings)
            .toString()
    }

    suspend fun synthesizeSpeechMp3(
        apiKey: String,
        voiceId: String,
        text: String,
        modelId: String = DEFAULT_MODEL_ID,
        useFastModel: Boolean = false
    ): Result<ByteArray> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return Result.failure(IllegalArgumentException("ElevenLabs API key is missing."))
        }
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return Result.failure(IllegalArgumentException("Cannot synthesize empty text."))
        }
        val cleanVoiceId = voiceId.trim().ifEmpty { DEFAULT_VOICE_ID }
        val encodedVoiceId = URLEncoder.encode(cleanVoiceId, StandardCharsets.UTF_8.name())
        val endpoint = "$BASE_URL/text-to-speech/$encodedVoiceId"
        val trimmedModel = modelId.trim()
        val effectiveModel = if (useFastModel && (trimmedModel.isEmpty() || trimmedModel == DEFAULT_MODEL_ID)) {
            FAST_FLASH_MODEL
        } else {
            trimmedModel.ifEmpty { DEFAULT_MODEL_ID }
        }
        val payload = buildTtsPayload(cleanText, effectiveModel)

        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL(endpoint)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    doInput = true
                    doOutput = true
                    setRequestProperty("xi-api-key", cleanKey)
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "audio/mpeg")
                }

                OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use { writer ->
                    writer.write(payload)
                    writer.flush()
                }

                val statusCode = connection.responseCode
                if (statusCode in 200..299) {
                    val audioBytes = connection.inputStream.use { it.readBytes() }
                    if (audioBytes.isEmpty()) {
                        Result.failure(IllegalStateException("ElevenLabs returned empty audio bytes."))
                    } else {
                        Result.success(audioBytes)
                    }
                } else {
                    val errorBody = readStreamText(connection.errorStream)
                    Result.failure(IllegalStateException(formatHttpError(statusCode, errorBody)))
                }
            } catch (ex: Exception) {
                Result.failure(ex)
            } finally {
                connection?.disconnect()
            }
        }
    }

    suspend fun testVoiceKey(
        apiKey: String,
        voiceId: String
    ): Result<String> {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your ElevenLabs API key first."))
        }
        val cleanVoiceId = voiceId.trim().ifEmpty { DEFAULT_VOICE_ID }
        val encodedVoiceId = URLEncoder.encode(cleanVoiceId, StandardCharsets.UTF_8.name())
        val endpoint = "$BASE_URL/voices/$encodedVoiceId"

        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val url = URL(endpoint)
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    doInput = true
                    setRequestProperty("xi-api-key", cleanKey)
                    setRequestProperty("Accept", "application/json")
                }

                val statusCode = connection.responseCode
                if (statusCode in 200..299) {
                    val body = readStreamText(connection.inputStream)
                    val voiceName = extractVoiceName(body).ifEmpty { cleanVoiceId }
                    Result.success("Connected! ElevenLabs voice ready: $voiceName")
                } else {
                    val errorBody = readStreamText(connection.errorStream)
                    Result.failure(IllegalStateException(formatHttpError(statusCode, errorBody)))
                }
            } catch (ex: Exception) {
                Result.failure(ex)
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun extractVoiceName(body: String): String {
        return try {
            val json = JSONObject(body)
            json.optCleanString("name")
        } catch (_: Exception) {
            ""
        }
    }

    private fun formatHttpError(statusCode: Int, responseText: String): String {
        val detail = try {
            val json = JSONObject(responseText)
            val detailObj = json.optJSONObject("detail")
            val detailMsg = detailObj?.optCleanString("message").orEmpty()
                .ifEmpty { json.optCleanString("detail") }
                .ifEmpty { json.optCleanString("message") }
            detailMsg
        } catch (_: Exception) {
            ""
        }

        return when (statusCode) {
            401, 403 -> "Invalid or unauthorized ElevenLabs API key (HTTP $statusCode)" +
                if (detail.isNotEmpty()) ": $detail" else ""
            404 -> "ElevenLabs voice ID not found (HTTP 404)" +
                if (detail.isNotEmpty()) ": $detail" else ""
            429 -> "ElevenLabs quota or rate limit reached (HTTP 429)" +
                if (detail.isNotEmpty()) ": $detail" else ""
            else -> "ElevenLabs error (HTTP $statusCode)" +
                if (detail.isNotEmpty()) ": $detail" else ""
        }
    }

    private fun readStreamText(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
    }

    private fun JSONObject.optCleanString(key: String): String {
        if (!has(key) || isNull(key)) return ""
        val value = opt(key) ?: return ""
        if (value == JSONObject.NULL) return ""
        return value.toString().trim()
    }
}
