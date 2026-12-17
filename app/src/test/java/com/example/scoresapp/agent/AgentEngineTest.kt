package com.example.scoresapp.agent

import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentEngineTest {

    private class ScriptedClient(replies: List<String>) : LlmClient {
        private val remaining = ArrayDeque(replies)
        val calls = mutableListOf<List<ChatTurn>>()

        override suspend fun complete(messages: List<ChatTurn>): String {
            calls += messages.toList()
            return remaining.removeFirst()
        }
    }

    private class RecordingTools : ToolExecutor {
        val executed = mutableListOf<ToolCall>()
        val result = JSONObject()
            .put("ok", true)
            .put("summary", "tool finished")

        override val specs: List<ToolSpec> = listOf(
            ToolSpec("list_matches", "List matches.", """{"scope":"all"}"""),
            ToolSpec("delete_match", "Delete a match.", """{"matchId":1}""")
        )

        override suspend fun execute(call: ToolCall): JSONObject {
            executed += call
            return result
        }
    }

    private fun action(tool: String, arguments: String = "{}"): String =
        """{"actions":[{"tool":"$tool","arguments":$arguments}]}"""

    @Test
    fun `the engine executes a tool and feeds the result back to the model`() = runTest {
        val client = ScriptedClient(
            listOf(
                action("list_matches"),
                "You have one match."
            )
        )
        val tools = RecordingTools()
        val events = mutableListOf<AgentEvent>()

        val answer = AgentEngine(client, tools).run(emptyList(), "show my matches") {
            events += it
        }

        assertEquals("You have one match.", answer)
        assertEquals(1, tools.executed.size)
        assertEquals("list_matches", tools.executed.single().name)
        assertEquals(2, client.calls.size)

        val secondRequest = client.calls[1]
        assertTrue(secondRequest.any { it.content.startsWith("TOOL_RESULTS:") })
        val toolResult = secondRequest.last { it.content.startsWith("TOOL_RESULTS:") }
            .content
            .removePrefix("TOOL_RESULTS:")
            .trim()
        assertEquals("tool finished", JSONArray(toolResult).getJSONObject(0)
            .getJSONObject("result").getString("summary"))

        assertTrue(events.any { it is AgentEvent.ToolStarted })
        assertTrue(events.any { it is AgentEvent.ToolFinished })
        assertTrue(events.any { it is AgentEvent.FinalAnswer })
    }

    @Test
    fun `the system prompt lists every tool and the json protocol`() {
        val tools = RecordingTools()

        val prompt = AgentEngine.systemPrompt(tools.specs)

        assertTrue(prompt.contains("list_matches"))
        assertTrue(prompt.contains("delete_match"))
        assertTrue(prompt.contains("\"actions\""))
        assertTrue(prompt.contains("Never invent ids"))
        assertTrue(prompt.contains("regular user"))
        assertTrue(prompt.contains("NOT an admin"))
        assertTrue(prompt.contains("Do not try to add a match, change a score, or reschedule"))
        assertTrue(prompt.contains("remove matches from their own list"))
    }

    @Test
    fun `the system prompt tells an admin that adding matches is allowed`() {
        val tools = RecordingTools()

        val prompt = AgentEngine.systemPrompt(tools.specs, isAdmin = true)

        assertTrue(prompt.contains("Current user mode: admin"))
        assertTrue(prompt.contains("can add new matches"))
        assertTrue(prompt.contains("update scores"))
        assertFalse(prompt.contains("NOT an admin"))
    }

    @Test
    fun `the engine stops after the step limit`() = runTest {
        val client = ScriptedClient(
            List(4) { action("list_matches") }
        )
        val tools = RecordingTools()

        val answer = AgentEngine(client, tools, maxSteps = 2)
            .run(emptyList(), "loop forever")

        assertTrue(answer.contains("stopped after 2 steps"))
        assertEquals(2, tools.executed.size)
    }

    @Test
    fun `a denied deletion is reported to the model and never executed`() = runTest {
        val client = ScriptedClient(
            listOf(
                action("delete_match", """{"matchId":1}"""),
                "I did not delete it."
            )
        )
        val tools = RecordingTools()
        var confirmations = 0

        val answer = AgentEngine(
            client = client,
            tools = tools,
            confirm = {
                confirmations++
                false
            }
        ).run(emptyList(), "delete match 1")

        assertEquals("I did not delete it.", answer)
        assertEquals(1, confirmations)
        assertTrue(tools.executed.isEmpty())

        val toolResults = client.calls[1]
            .last { it.content.startsWith("TOOL_RESULTS:") }
            .content
        assertTrue(toolResults.contains("\"ok\":false"))
        assertTrue(toolResults.contains("did not allow"))
    }

    @Test
    fun `a json reply wrapped in a markdown fence is still understood`() = runTest {
        val client = ScriptedClient(
            listOf(
                "```json\n${action("list_matches")}\n```",
                "Done."
            )
        )
        val tools = RecordingTools()

        AgentEngine(client, tools).run(emptyList(), "list matches")

        assertEquals(1, tools.executed.size)
    }

    @Test
    fun `a single tool object without an actions array is understood`() = runTest {
        val client = ScriptedClient(
            listOf(
                """{"tool":"list_matches","arguments":{"scope":"all"}}""",
                "Done."
            )
        )
        val tools = RecordingTools()

        AgentEngine(client, tools).run(emptyList(), "list matches")

        assertEquals(1, tools.executed.size)
        assertEquals("list_matches", tools.executed.single().name)
    }

    @Test
    fun `the tool_calls alias with name and parameters is understood`() = runTest {
        val client = ScriptedClient(
            listOf(
                """{"tool_calls":[{"name":"list_matches","parameters":{"scope":"all"}}]}""",
                "Done."
            )
        )
        val tools = RecordingTools()

        AgentEngine(client, tools).run(emptyList(), "list matches")

        assertEquals(1, tools.executed.size)
        assertEquals("list_matches", tools.executed.single().name)
    }

    @Test
    fun `a plain text answer does not execute any tool`() = runTest {
        val client = ScriptedClient(listOf("Hello, how can I help?"))
        val tools = RecordingTools()

        val answer = AgentEngine(client, tools).run(emptyList(), "hi")

        assertEquals("Hello, how can I help?", answer)
        assertTrue(tools.executed.isEmpty())
        assertFalse(client.calls[0].last().content.startsWith("TOOL_RESULTS:"))
    }
}
