package com.example.scoresapp.agent

import java.util.Calendar
import org.json.JSONArray
import org.json.JSONObject

/**
 * Keyless demo client. It understands a handful of commands and returns the same action
 * JSON the language model would return, so the whole agent loop (tools, results, UI) can
 * be demonstrated without an API key and tested deterministically.
 */
class OfflinePlanner(private val isAdmin: Boolean = false) : LlmClient {

    private enum class Intent { NONE, SHOW, FAVORITE, SCORE, DELETE, OPEN, ADD, DARK, FILTER, RESCHEDULE }

    private var intent = Intent.NONE
    private var step = 0
    private var query = ""
    private var scoreHome = 0
    private var scoreAway = 0
    private var kickoffMillis = 0L
    private var scope = "all"
    private var favoritesOnly = false

    override suspend fun complete(messages: List<ChatTurn>): String {
        val last = messages.lastOrNull() ?: return plain(helpText())
        val content = last.content
        return if (content.startsWith(TOOL_RESULTS_PREFIX)) {
            onToolResults(content.removePrefix(TOOL_RESULTS_PREFIX).trim())
        } else {
            onUserMessage(content)
        }
    }

    private fun onUserMessage(raw: String): String {
        reset()
        val text = raw.lowercase()

        if (text.contains("dark mode") || text.contains("dark theme")) {
            val enabled = !(text.contains("off") || text.contains("disable") || text.contains("light"))
            intent = Intent.DARK
            return action("set_dark_mode", JSONObject().put("enabled", enabled))
        }

        if (text.contains("favourites only") || text.contains("favorites only") ||
            text.contains("only favourites") || text.contains("only favorites")
        ) {
            val enabled = !(text.contains("off") || text.contains("disable"))
            intent = Intent.FILTER
            return action("set_favorites_only", JSONObject().put("enabled", enabled))
        }

        val scoreMatch = Regex("""(\d+)\s*[-:]\s*(\d+)""").find(text)
        if (text.contains("score") && scoreMatch != null) {
            if (!isAdmin) {
                return plain(
                    "Only the admin can change scores. " +
                            "Log in with the lock icon in the top bar, then try again."
                )
            }
            intent = Intent.SCORE
            query = text
            scoreHome = scoreMatch.groupValues[1].toIntOrNull() ?: 0
            scoreAway = scoreMatch.groupValues[2].toIntOrNull() ?: 0
            return listAllMatches()
        }

        if (text.contains("reschedule") || text.contains("postpone") || text.contains("move the") ||
            text.contains("change the time") || text.contains("change the kickoff")
        ) {
            if (!isAdmin) {
                return plain(
                    "Only the admin can reschedule matches. " +
                            "Log in with the lock icon in the top bar, then try again."
                )
            }
            intent = Intent.RESCHEDULE
            query = text
            kickoffMillis = parseLocalKickoff(text)
            return listAllMatches()
        }

        if (text.contains("add") || text.contains("create") || text.contains("new fixture")) {
            if (text.contains("match") || text.contains("fixture") || text.contains(" vs ") ||
                text.contains("against")
            ) {
                if (!isAdmin) {
                    return plain(
                        "Only the admin can add new matches. " +
                                "Log in with the lock icon in the top bar, then try again."
                    )
                }
                intent = Intent.ADD
                query = text
                kickoffMillis = parseLocalKickoff(text)
                return action("list_teams", JSONObject())
            }
        }

        if (text.contains("delete") || text.contains("remove")) {
            intent = Intent.DELETE
            query = text
            return listAllMatches()
        }

        if (text.contains("open") && text.contains("match")) {
            intent = Intent.OPEN
            query = text
            return listAllMatches()
        }

        // Listing comes before the favourite action so "show favourite matches" filters the
        // list instead of trying to favourite a match. "mark ... as favourite" has no
        // listing keyword, so it still falls through to the favourite branch below.
        if (text.contains("show") || text.contains("list") || text.contains("what") ||
            text.contains("upcoming") || text.contains("results") || text.contains("fixtures") ||
            text.contains("matches")
        ) {
            intent = Intent.SHOW
            scope = when {
                text.contains("upcoming") || text.contains("fixture") || text.contains("next") -> "upcoming"
                text.contains("result") || text.contains("finished") || text.contains("played") -> "results"
                else -> "all"
            }
            favoritesOnly = text.contains("favourite") || text.contains("favorite")
            return listAllMatches()
        }

        if (text.contains("favourite") || text.contains("favorite")) {
            intent = Intent.FAVORITE
            query = text
            return listAllMatches()
        }

        return plain(helpText())
    }

    private fun onToolResults(payload: String): String {
        val results = try {
            JSONArray(payload)
        } catch (_: Exception) {
            return plain("I could not read the tool result. Try again.")
        }
        val last = results.optJSONObject(results.length() - 1)
            ?: return plain("I could not read the tool result. Try again.")
        val result = last.optJSONObject("result") ?: JSONObject()

        if (!result.optBoolean("ok", false)) {
            return plain("That did not work: ${result.optString("error", "unknown error")}.")
        }

        return when (intent) {
            Intent.SHOW -> plain(summarizeMatches(result))
            Intent.DARK, Intent.FILTER -> plain(result.optString("summary", "Done."))
            Intent.FAVORITE -> handleFavorite(result)
            Intent.SCORE -> handleScore(result)
            Intent.DELETE -> handleDelete(result)
            Intent.OPEN -> handleOpen(result)
            Intent.RESCHEDULE -> handleReschedule(result)
            Intent.ADD -> handleAdd(result)
            Intent.NONE -> plain(result.optString("summary", "Done."))
        }
    }

    private fun handleFavorite(result: JSONObject): String {
        if (step == 0) {
            val match = findMatch(result)
                ?: return plain("I could not find a match for that team.")
            step = 1
            return action(
                "set_favorite",
                JSONObject()
                    .put("matchId", match.optInt("id"))
                    .put("favorite", true)
            )
        }
        return plain(result.optString("summary", "Done."))
    }

    private fun handleScore(result: JSONObject): String {
        if (step == 0) {
            val match = findMatch(result)
                ?: return plain("I could not find that match. Try naming both teams.")
            step = 1
            return action(
                "update_score",
                JSONObject()
                    .put("matchId", match.optInt("id"))
                    .put("homeScore", scoreHome)
                    .put("awayScore", scoreAway)
            )
        }
        return plain(result.optString("summary", "Done."))
    }

    private fun handleDelete(result: JSONObject): String {
        if (step == 0) {
            val match = findMatch(result)
                ?: return plain("I could not find that match.")
            step = 1
            return action("delete_match", JSONObject().put("matchId", match.optInt("id")))
        }
        return plain(result.optString("summary", "Done."))
    }

    private fun handleReschedule(result: JSONObject): String {
        if (step == 0) {
            val match = findMatch(result)
                ?: return plain("I could not find that match. Try naming both teams.")
            step = 1
            return action(
                "reschedule_match",
                JSONObject()
                    .put("matchId", match.optInt("id"))
                    .put("kickoffMillis", kickoffMillis)
            )
        }
        return plain(result.optString("summary", "Done."))
    }

    private fun handleOpen(result: JSONObject): String {
        if (step == 0) {
            val match = findMatch(result)
                ?: return plain("I could not find that match.")
            step = 1
            return action("open_match_details", JSONObject().put("matchId", match.optInt("id")))
        }
        return plain(result.optString("summary", "Done."))
    }

    private fun handleAdd(result: JSONObject): String {
        if (step == 0) {
            val teams = result.optJSONArray("teams") ?: JSONArray()
            val found = ArrayList<JSONObject>()
            for (index in 0 until teams.length()) {
                val team = teams.optJSONObject(index) ?: continue
                val name = team.optString("name").lowercase()
                if (name.isNotEmpty() && query.contains(name)) {
                    found.add(team)
                }
            }
            if (found.size < 2) {
                return plain(
                    "I need two team names I recognise. " +
                            "Choose from: ${teamNames(teams)}."
                )
            }
            found.sortBy { query.indexOf(it.optString("name").lowercase()) }
            step = 1
            return action(
                "add_match",
                JSONObject()
                    .put("homeTeamId", found[0].optInt("id"))
                    .put("awayTeamId", found[1].optInt("id"))
                    .put("kickoffMillis", kickoffMillis)
            )
        }
        return plain(result.optString("summary", "Done."))
    }

    private fun findMatch(result: JSONObject): JSONObject? {
        val matches = result.optJSONArray("matches") ?: return null
        val both = ArrayList<JSONObject>()
        val partial = ArrayList<JSONObject>()
        for (index in 0 until matches.length()) {
            val match = matches.optJSONObject(index) ?: continue
            val home = match.optString("homeTeam").lowercase()
            val away = match.optString("awayTeam").lowercase()
            if (query.contains(home) && query.contains(away)) {
                both.add(match)
            } else if (query.contains(home) || query.contains(away)) {
                partial.add(match)
            }
        }
        // The tool lists finished matches before upcoming ones, so taking the first hit
        // would always land on a result. Choose by what the user asked for instead.
        return pick(both) ?: pick(partial)
    }

    /** Picks one candidate: honour "upcoming"/"last" hints, otherwise the intent's natural side. */
    private fun pick(candidates: List<JSONObject>): JSONObject? {
        if (candidates.isEmpty()) return null
        fun played(match: JSONObject) = match.optBoolean(
            "played",
            match.has("homeScore") && !match.isNull("homeScore")
        )
        val upcoming = candidates.filter { !played(it) }
        val finished = candidates.filter { played(it) }
        val wantsUpcoming = query.contains("upcoming") || query.contains("next") ||
                query.contains("fixture") || query.contains("tomorrow")
        val wantsFinished = query.contains("result") || query.contains("last") ||
                query.contains("previous") || query.contains("finished") || query.contains("played")
        return when {
            wantsUpcoming && upcoming.isNotEmpty() -> upcoming.first()
            wantsFinished && finished.isNotEmpty() -> finished.first()
            // A score only makes sense for a match that has kicked off.
            intent == Intent.SCORE -> finished.firstOrNull() ?: candidates.first()
            // Reschedule, favourite, open and delete are mostly about the next game.
            else -> upcoming.firstOrNull() ?: candidates.first()
        }
    }

    private fun summarizeMatches(result: JSONObject): String {
        val matches = result.optJSONArray("matches") ?: JSONArray()
        if (matches.length() == 0) {
            return "There are no matches for that request."
        }
        val builder = StringBuilder("Here you go:\n")
        val shown = minOf(matches.length(), 10)
        for (index in 0 until shown) {
            val match = matches.optJSONObject(index) ?: continue
            val star = if (match.optBoolean("favorite")) " ★" else ""
            builder.appendLine(
                "- #${match.optInt("id")} ${match.optString("homeTeam")} " +
                        "${match.optString("score")} ${match.optString("awayTeam")} · " +
                        "${match.optString("kickoff")}$star"
            )
        }
        if (matches.length() > shown) {
            builder.appendLine("…and ${matches.length() - shown} more.")
        }
        return builder.toString().trim()
    }

    private fun teamNames(teams: JSONArray): String {
        val names = ArrayList<String>()
        for (index in 0 until teams.length()) {
            teams.optJSONObject(index)?.optString("name")?.takeIf { it.isNotEmpty() }?.let { names.add(it) }
        }
        return names.joinToString(", ")
    }

    private fun listAllMatches(): String =
        action(
            "list_matches",
            JSONObject()
                .put("scope", scope)
                .put("favoritesOnly", favoritesOnly)
                .put("limit", 100)
        )

    private fun action(tool: String, arguments: JSONObject): String =
        JSONObject()
            .put(
                "actions",
                JSONArray().put(
                    JSONObject()
                        .put("tool", tool)
                        .put("arguments", arguments)
                )
            )
            .toString()

    private fun plain(text: String): String = text

    private fun reset() {
        intent = Intent.NONE
        step = 0
        query = ""
        scoreHome = 0
        scoreAway = 0
        kickoffMillis = 0L
        scope = "all"
        favoritesOnly = false
    }

    /** "tomorrow", "today" and "at HH:mm" are enough for the demo commands. */
    private fun parseLocalKickoff(text: String): Long {
        val time = Regex("""(\d{1,2}):(\d{2})""").find(text)
        val hour = time?.groupValues?.get(1)?.toIntOrNull() ?: 20
        val minute = time?.groupValues?.get(2)?.toIntOrNull() ?: 0

        val calendar = Calendar.getInstance()
        when {
            text.contains("tomorrow") -> calendar.add(Calendar.DAY_OF_YEAR, 1)
            text.contains("today") -> Unit
            else -> {
                val date = Regex("""(\d{4})-(\d{2})-(\d{2})""").find(text)
                if (date != null) {
                    calendar.set(
                        date.groupValues[1].toInt(),
                        date.groupValues[2].toInt() - 1,
                        date.groupValues[3].toInt()
                    )
                } else {
                    calendar.add(Calendar.DAY_OF_YEAR, 1)
                }
            }
        }
        calendar.set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
        calendar.set(Calendar.MINUTE, minute.coerceIn(0, 59))
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    private fun helpText(): String = buildString {
        appendLine("Offline demo mode understands a small set of commands:")
        appendLine("- show upcoming matches")
        appendLine("- show results")
        appendLine("- mark Al Ahly as favourite")
        appendLine("- set the score of Pyramids vs Zamalek to 2-1 (admin only)")
        appendLine("- add a match between Pyramids and Zamalek tomorrow at 20:00 (admin only)")
        appendLine("- move the next Al Ahly match to 2026-12-20 at 18:00 (admin only)")
        appendLine("- delete the Al Ahly match")
        appendLine("- open the Zamalek match")
        appendLine("- turn dark mode on or off")
        appendLine("- show favourites only")
        appendLine(
            "As a regular user, favourites and removed matches stay in your own view. " +
                    "Adding matches, changing scores, and rescheduling need admin login."
        )
        append("Add an API key in the settings to ask freely.")
    }

    private companion object {
        const val TOOL_RESULTS_PREFIX = "TOOL_RESULTS:"
    }
}