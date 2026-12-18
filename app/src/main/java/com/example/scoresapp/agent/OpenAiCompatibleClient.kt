package com.example.scoresapp.agent

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * A small client for the OpenAI-compatible /chat/completions endpoint. Gemini exposes an
 * OpenAI-compatible endpoint, so the same class also works with OpenAI, Groq, OpenRouter
 * and a local Ollama server; only the base URL and model change.
 */
class OpenAiCompatibleClient(
    private val baseUrl: String,
    private val model: String,
    private val apiKey: String,
    private val http: OkHttpClient = defaultHttpClient()
) : LlmClient {

    override suspend fun complete(messages: List<ChatTurn>): String = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("model", model)
            .put("temperature", 0.2)
            .put(
                "messages",
                JSONArray().apply { messages.forEach { put(it.toJson()) } }
            )

        val request = Request.Builder()
            .url(endpoint(baseUrl))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .apply {
                if (apiKey.isNotBlank()) {
                    header("Authorization", "Bearer $apiKey")
                }
            }
            .build()

        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = extractApiError(body)
                val hint = when (response.code) {
                    401, 403 -> " Check the API key."
                    404 -> " Check the base URL and model name."
                    429 -> " The model is rate limited. Try again in a moment."
                    else -> ""
                }
                throw LlmException("HTTP ${response.code}: ${detail.take(300)}$hint")
            }

            val root = try {
                JSONObject(body)
            } catch (error: Exception) {
                throw LlmException("Could not read the model reply: ${error.message}")
            }

            val message = root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")

            val content = extractContent(message)
            if (content.isBlank()) {
                val refusal = message?.optString("refusal").orEmpty()
                if (refusal.isNotBlank()) throw LlmException(refusal)
                throw LlmException("The model returned an empty reply.")
            }
            content
        }
    }

    private fun extractContent(message: JSONObject?): String {
        if (message == null) return ""
        val content = message.opt("content")
        return when (content) {
            is String -> content.trim()
            is JSONArray -> buildString {
                for (index in 0 until content.length()) {
                    val part = content.optJSONObject(index) ?: continue
                    val text = part.optString("text").ifBlank { part.optString("content") }
                    if (text.isNotBlank()) append(text)
                }
            }.trim()
            null, JSONObject.NULL -> ""
            else -> content.toString().trim().takeUnless { it == "null" }.orEmpty()
        }
    }

    private fun extractApiError(body: String): String {
        val parsed = try {
            JSONObject(body)
        } catch (_: Exception) {
            return body.ifBlank { "The request failed." }
        }
        val error = parsed.optJSONObject("error")
        val message = error?.optString("message")?.takeIf { it.isNotBlank() }
            ?: parsed.optString("message").takeIf { it.isNotBlank() }
            ?: body
        return message.ifBlank { "The request failed." }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        fun endpoint(baseUrl: String): String {
            val trimmed = baseUrl.trim().trimEnd('/')
            if (trimmed.isEmpty()) throw LlmException("The API base URL is empty.")
            return if (trimmed.endsWith("/chat/completions")) trimmed else "$trimmed/chat/completions"
        }
    }
}
