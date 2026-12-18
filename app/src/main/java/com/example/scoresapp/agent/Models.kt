package com.example.scoresapp.agent

import org.json.JSONObject

/** One message in the conversation sent to the language model. */
data class ChatTurn(val role: String, val content: String) {
    fun toJson(): JSONObject = JSONObject()
        .put("role", role)
        .put("content", content)
}

/** A tool the model is allowed to use, described inside the system prompt. */
data class ToolSpec(
    val name: String,
    val description: String,
    val arguments: String
)

/** A single action requested by the model. */
data class ToolCall(
    val name: String,
    val arguments: JSONObject
)

/** Events emitted while the agent works, so the UI can show each step. */
sealed interface AgentEvent {
    data class ToolStarted(val name: String) : AgentEvent
    data class ToolFinished(
        val name: String,
        val summary: String,
        val ok: Boolean
    ) : AgentEvent

    data class FinalAnswer(val text: String) : AgentEvent
}

/** Anything that can execute a [ToolCall]. The registry is the production implementation. */
interface ToolExecutor {
    val specs: List<ToolSpec>
    suspend fun execute(call: ToolCall): JSONObject
}

interface LlmClient {
    suspend fun complete(messages: List<ChatTurn>): String
}

class LlmException(message: String) : Exception(message)
