package com.example.scoresapp.agent

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.test.runTest

class OfflinePlannerTest {

    private fun firstAction(reply: String): JSONObject {
        val start = reply.indexOf('{')
        val end = reply.lastIndexOf('}')
        return JSONObject(reply.substring(start, end + 1))
            .getJSONArray("actions")
            .getJSONObject(0)
    }

    private fun toolResults(result: JSONObject): String =
        "TOOL_RESULTS:\n" + JSONArray().put(
            JSONObject().put("tool", "test").put("result", result)
        )

    private fun matchJson(
        id: Int,
        home: String,
        away: String,
        favorite: Boolean = false
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("homeTeam", home)
        .put("awayTeam", away)
        .put("favorite", favorite)
        .put("score", "vs")

    private fun playedJson(id: Int, home: String, away: String): JSONObject =
        matchJson(id, home, away).put("played", true).put("score", "2 - 1")

    private fun upcomingJson(id: Int, home: String, away: String): JSONObject =
        matchJson(id, home, away).put("played", false)

    private fun matchesResult(vararg matches: JSONObject): JSONObject =
        JSONObject()
            .put("ok", true)
            .put("summary", "Found matches.")
            .put("matches", JSONArray().apply { matches.forEach { put(it) } })

    @Test
    fun `dark mode command turns the setting on and off`() = runTest {
        val on = OfflinePlanner().complete(listOf(ChatTurn("user", "turn dark mode on")))
        val onAction = firstAction(on)
        assertEquals("set_dark_mode", onAction.getString("tool"))
        assertTrue(onAction.getJSONObject("arguments").getBoolean("enabled"))

        val off = OfflinePlanner().complete(listOf(ChatTurn("user", "turn dark mode off")))
        val offAction = firstAction(off)
        assertEquals("set_dark_mode", offAction.getString("tool"))
        assertFalse(offAction.getJSONObject("arguments").getBoolean("enabled"))
    }

    @Test
    fun `show upcoming uses the upcoming scope`() = runTest {
        val reply = OfflinePlanner()
            .complete(listOf(ChatTurn("user", "show upcoming matches")))

        val action = firstAction(reply)
        assertEquals("list_matches", action.getString("tool"))
        assertEquals(
            "upcoming",
            action.getJSONObject("arguments").getString("scope")
        )
    }

    @Test
    fun `show favourite matches filters the list instead of favouriting`() = runTest {
        val reply = OfflinePlanner()
            .complete(listOf(ChatTurn("user", "show favourite matches")))

        val action = firstAction(reply)
        assertEquals("list_matches", action.getString("tool"))
        assertTrue(action.getJSONObject("arguments").getBoolean("favoritesOnly"))
    }

    @Test
    fun `favourite command selects the right match`() = runTest {
        val planner = OfflinePlanner()
        planner.complete(listOf(ChatTurn("user", "mark Al Ahly as favourite")))

        val reply = planner.complete(
            listOf(
                ChatTurn(
                    "user",
                    toolResults(
                        matchesResult(
                            matchJson(1, "Al Ahly", "Zamalek"),
                            matchJson(2, "Pyramids", "Ismaily")
                        )
                    )
                )
            )
        )

        val action = firstAction(reply)
        assertEquals("set_favorite", action.getString("tool"))
        assertEquals(1, action.getJSONObject("arguments").getInt("matchId"))
        assertTrue(action.getJSONObject("arguments").getBoolean("favorite"))
    }

    @Test
    fun `score command carries both numbers`() = runTest {
        val planner = OfflinePlanner(isAdmin = true)
        planner.complete(
            listOf(ChatTurn("user", "set the score of Pyramids vs Zamalek to 2-1"))
        )

        val reply = planner.complete(
            listOf(
                ChatTurn(
                    "user",
                    toolResults(
                        matchesResult(matchJson(6, "Pyramids", "Zamalek"))
                    )
                )
            )
        )

        val action = firstAction(reply)
        assertEquals("update_score", action.getString("tool"))
        assertEquals(2, action.getJSONObject("arguments").getInt("homeScore"))
        assertEquals(1, action.getJSONObject("arguments").getInt("awayScore"))
        assertEquals(6, action.getJSONObject("arguments").getInt("matchId"))
    }

    @Test
    fun `score command is refused for a non-admin`() = runTest {
        val reply = OfflinePlanner(isAdmin = false).complete(
            listOf(ChatTurn("user", "set the score of Pyramids vs Zamalek to 2-1"))
        )

        assertTrue(reply.contains("Only the admin can change scores"))
        assertFalse(reply.contains("\"actions\""))
    }

    @Test
    fun `delete command picks the named match`() = runTest {
        val planner = OfflinePlanner()
        planner.complete(listOf(ChatTurn("user", "delete the Al Ahly match")))

        val reply = planner.complete(
            listOf(
                ChatTurn(
                    "user",
                    toolResults(
                        matchesResult(
                            matchJson(1, "Al Ahly", "Zamalek"),
                            matchJson(3, "Pyramids", "Ismaily")
                        )
                    )
                )
            )
        )

        val action = firstAction(reply)
        assertEquals("delete_match", action.getString("tool"))
        assertEquals(1, action.getJSONObject("arguments").getInt("matchId"))
    }

    @Test
    fun `add command asks for teams then uses the recognised ids`() = runTest {
        val planner = OfflinePlanner(isAdmin = true)
        val first = planner.complete(
            listOf(
                ChatTurn(
                    "user",
                    "add a match between Pyramids and Zamalek tomorrow at 20:00"
                )
            )
        )

        val teamsAction = firstAction(first)
        assertEquals("list_teams", teamsAction.getString("tool"))

        val teams = JSONObject()
            .put("ok", true)
            .put(
                "teams",
                JSONArray()
                    .put(JSONObject().put("id", 3).put("name", "Pyramids"))
                    .put(JSONObject().put("id", 2).put("name", "Zamalek"))
                    .put(JSONObject().put("id", 1).put("name", "Al Ahly"))
            )
        val reply = planner.complete(
            listOf(ChatTurn("user", toolResults(teams)))
        )

        val action = firstAction(reply)
        assertEquals("add_match", action.getString("tool"))
        val arguments = action.getJSONObject("arguments")
        assertEquals(3, arguments.getInt("homeTeamId"))
        assertEquals(2, arguments.getInt("awayTeamId"))
        assertTrue(arguments.getLong("kickoffMillis") > 0L)
    }

    @Test
    fun `add command is refused for a non-admin`() = runTest {
        val reply = OfflinePlanner(isAdmin = false).complete(
            listOf(
                ChatTurn(
                    "user",
                    "add a match between Pyramids and Zamalek tomorrow at 20:00"
                )
            )
        )

        assertTrue(reply.contains("Only the admin can add new matches"))
        assertFalse(reply.contains("\"actions\""))
    }

    @Test
    fun `add command refuses when fewer than two known teams are named`() = runTest {
        val planner = OfflinePlanner(isAdmin = true)
        planner.complete(
            listOf(ChatTurn("user", "add a match between Pyramids and Nobody"))
        )

        val teams = JSONObject()
            .put("ok", true)
            .put(
                "teams",
                JSONArray().put(JSONObject().put("id", 3).put("name", "Pyramids"))
            )
        val reply = planner.complete(listOf(ChatTurn("user", toolResults(teams))))

        assertTrue(reply.contains("I need two team names"))
    }

    @Test
    fun `favourite command reaches an upcoming match even when a result is listed first`() = runTest {
        val planner = OfflinePlanner()
        planner.complete(listOf(ChatTurn("user", "mark Al Ahly as favourite")))

        val reply = planner.complete(
            listOf(
                ChatTurn(
                    "user",
                    toolResults(
                        matchesResult(
                            playedJson(1, "Al Ahly", "Zamalek"),
                            upcomingJson(7, "Al Ahly", "Pyramids")
                        )
                    )
                )
            )
        )

        assertEquals(7, firstAction(reply).getJSONObject("arguments").getInt("matchId"))
    }

    @Test
    fun `asking for the last match still picks the finished one`() = runTest {
        val planner = OfflinePlanner()
        planner.complete(listOf(ChatTurn("user", "open the last Al Ahly match")))

        val reply = planner.complete(
            listOf(
                ChatTurn(
                    "user",
                    toolResults(
                        matchesResult(
                            playedJson(1, "Al Ahly", "Zamalek"),
                            upcomingJson(7, "Al Ahly", "Pyramids")
                        )
                    )
                )
            )
        )

        assertEquals(1, firstAction(reply).getJSONObject("arguments").getInt("matchId"))
    }

    @Test
    fun `reschedule command targets the upcoming match`() = runTest {
        val planner = OfflinePlanner(isAdmin = true)
        val first = planner.complete(
            listOf(ChatTurn("user", "reschedule the Al Ahly match to 2030-01-05 at 18:00"))
        )
        assertEquals("list_matches", firstAction(first).getString("tool"))

        val reply = planner.complete(
            listOf(
                ChatTurn(
                    "user",
                    toolResults(
                        matchesResult(
                            playedJson(1, "Al Ahly", "Zamalek"),
                            upcomingJson(7, "Al Ahly", "Pyramids")
                        )
                    )
                )
            )
        )

        val action = firstAction(reply)
        assertEquals("reschedule_match", action.getString("tool"))
        assertEquals(7, action.getJSONObject("arguments").getInt("matchId"))
        assertTrue(action.getJSONObject("arguments").getLong("kickoffMillis") > 0L)
    }

    @Test
    fun `reschedule command is refused for a non-admin`() = runTest {
        val reply = OfflinePlanner(isAdmin = false).complete(
            listOf(ChatTurn("user", "reschedule the Al Ahly match to tomorrow"))
        )

        assertTrue(reply.contains("Only the admin can reschedule"))
        assertFalse(reply.contains("\"actions\""))
    }

    @Test
    fun `tool results with a summary produce a plain answer`() = runTest {
        val planner = OfflinePlanner()
        planner.complete(listOf(ChatTurn("user", "turn dark mode on")))

        val reply = planner.complete(
            listOf(
                ChatTurn(
                    "user",
                    toolResults(
                        JSONObject().put("ok", true).put("summary", "Dark mode is now on.")
                    )
                )
            )
        )

        assertEquals("Dark mode is now on.", reply)
    }

    @Test
    fun `an unknown request returns the offline help text`() = runTest {
        val reply = OfflinePlanner()
            .complete(listOf(ChatTurn("user", "tell me a joke")))

        assertTrue(reply.contains("Offline demo mode"))
        assertTrue(reply.contains("show upcoming matches"))
    }
}