package com.example.scoresapp.agent

import org.json.JSONArray
import org.json.JSONObject

/**
 * Runs the agent loop: ask the model, execute any tools it requested, send the results
 * back, and repeat until the model produces a plain-text answer (or the step limit is hit).
 */
class AgentEngine(
    private val client: LlmClient,
    private val tools: ToolExecutor,
    private val maxSteps: Int = 6,
    private val confirm: suspend (ToolCall) -> Boolean = { true }
) {

    suspend fun run(
        history: List<ChatTurn>,
        userMessage: String,
        isAdmin: Boolean = false,
        onEvent: (AgentEvent) -> Unit = {}
    ): String {
        val messages = ArrayList<ChatTurn>(history.size + 6)
        messages.add(ChatTurn("system", systemPrompt(tools.specs, isAdmin)))
        messages.addAll(history)
        messages.add(ChatTurn("user", userMessage))

        repeat(maxSteps) {
            val reply = client.complete(messages)
            val calls = parseActions(reply)
            if (calls.isEmpty()) {
                val answer = reply.trim()
                onEvent(AgentEvent.FinalAnswer(answer))
                return answer
            }

            messages.add(ChatTurn("assistant", reply))
            val results = JSONArray()

            for (call in calls) {
                onEvent(AgentEvent.ToolStarted(call.name))
                val result = if (call.name == "delete_match" && !confirm(call)) {
                    JSONObject()
                        .put("ok", false)
                        .put("error", "The user did not allow this deletion.")
                } else {
                    tools.execute(call)
                }
                results.put(
                    JSONObject()
                        .put("tool", call.name)
                        .put("result", result)
                )
                onEvent(
                    AgentEvent.ToolFinished(
                        name = call.name,
                        summary = result.optString("summary")
                            .ifBlank { result.optString("error", call.name) },
                        ok = result.optBoolean("ok", false)
                    )
                )
            }

            messages.add(ChatTurn("user", "TOOL_RESULTS:\n$results"))
        }

        val stopped = "I stopped after $maxSteps steps without finishing the request. " +
            "Try asking in a more specific way."
        onEvent(AgentEvent.FinalAnswer(stopped))
        return stopped
    }

    private fun parseActions(reply: String): List<ToolCall> {
        val text = stripCodeFence(reply)
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyList()

        return try {
            val root = JSONObject(text.substring(start, end + 1))

            // Preferred shape: {"actions":[{"tool":"...","arguments":{...}}]}
            val array = root.optJSONArray("actions")
                ?: root.optJSONArray("tool_calls")
            if (array != null) {
                val calls = buildList {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val name = item.optString("tool")
                            .ifBlank { item.optString("name") }
                            .trim()
                        if (name.isEmpty()) continue
                        add(
                            ToolCall(
                                name = name,
                                arguments = item.optJSONObject("arguments")
                                    ?: item.optJSONObject("parameters")
                                    ?: JSONObject()
                            )
                        )
                    }
                }
                if (calls.isNotEmpty()) return calls
            }

            // Common fallback: {"tool":"...","arguments":{...}}
            val singleTool = root.optString("tool").ifBlank { root.optString("name") }.trim()
            if (singleTool.isNotEmpty() && (root.has("arguments") || root.has("parameters"))) {
                return listOf(
                    ToolCall(
                        name = singleTool,
                        arguments = root.optJSONObject("arguments")
                            ?: root.optJSONObject("parameters")
                            ?: JSONObject()
                    )
                )
            }

            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun stripCodeFence(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith("```")) return trimmed
        return trimmed
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
    }

    companion object {
        fun systemPrompt(specs: List<ToolSpec>, isAdmin: Boolean = false): String = buildString {
            appendLine("You are the assistant inside a football scores Android app.")
            appendLine("You can read and change the app's data by calling tools.")
            appendLine()
            appendLine("Current user mode: ${if (isAdmin) "admin" else "regular user (not admin)"}.")
            if (isAdmin) {
                appendLine("The current user is an admin and can add new matches.")
                appendLine("Admin can also update scores, reschedule matches, delete matches for everyone, favourite matches, and change settings.")
            } else {
                appendLine("The current user is NOT an admin. Do not try to add a match, change a score, or reschedule a match. If the user asks for one of those, explain that only an admin can do it and they can log in from the lock icon in the top bar.")
                appendLine("A regular user can view matches, favourite matches for their own view, remove matches from their own list, and change dark mode or the favourites filter. Their favourites and removals are personal and must not be described as changing the shared scores.")
            }
            appendLine()
            appendLine("Rules:")
            appendLine("- To call tools, reply with ONLY this JSON shape and nothing else:")
            appendLine("""  {"actions":[{"tool":"tool_name","arguments":{...}}]}""")
            appendLine("- You may call several tools in one reply.")
            appendLine("- After tools run, the app sends a user message starting with TOOL_RESULTS:.")
            appendLine("- When the request is finished, reply with a short plain-text answer and no JSON.")
            appendLine("- Never invent ids. Use list_teams before add_match. Use list_matches before changing a match unless the user gave an id.")
            appendLine("- Dates use local time in the format yyyy-MM-ddTHH:mm.")
            appendLine("- A match with null scores has not been played yet.")
            appendLine("- Admin may: list/get matches, list teams, add matches, update scores, reschedule, delete for everyone, favourite, open match details, and change dark mode/favourites filter.")
            appendLine("- Regular user may: list/get matches, favourite, remove a match from their own list, open match details, and change dark mode/favourites filter. Do not call add_match, update_score, or reschedule_match for a regular user.")
            appendLine("- If a tool returns an admin error, explain the limit clearly instead of retrying.")
            appendLine("- If the user asks what you can do or which mode is active, answer in plain text using the current user mode above. Do not call a tool for that.")
            appendLine()
            appendLine("Tools:")
            for (spec in specs) {
                appendLine("- ${spec.name}: ${spec.description}")
                appendLine("  arguments: ${spec.arguments}")
            }
        }
    }
}
