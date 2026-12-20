package com.example.scoresapp.agent

import com.example.scoresapp.data.local.MatchWithTeams
import com.example.scoresapp.data.local.SettingsDataStore
import com.example.scoresapp.data.repository.MatchRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/**
 * The actions the language model is allowed to perform. Every tool returns a small JSON
 * object; the model reads it and decides what to do next.
 */
class ToolRegistry(
    private val repository: MatchRepository,
    private val settings: SettingsDataStore,
    private val onOpenMatch: (Int) -> Unit = {},
    private val isAdmin: () -> Boolean = { false }
) : ToolExecutor {

    override val specs: List<ToolSpec> = listOf(
        ToolSpec(
            "list_matches",
            "List matches with their ids, teams, score and kickoff time.",
            """{"scope":"results|upcoming|all","favoritesOnly":false,"limit":30}"""
        ),
        ToolSpec(
            "get_match",
            "Read a single match by id.",
            """{"matchId":5}"""
        ),
        ToolSpec(
            "list_teams",
            "List the team ids and names. Use this before adding a match.",
            """{}"""
        ),
        ToolSpec(
            "set_favorite",
            "Favourite a match. For a regular user this only affects their own view; for an admin it changes the shared match.",
            """{"matchId":5,"favorite":true}"""
        ),
        ToolSpec(
            "update_score",
            "Set the final score of a match that has already kicked off. Admin only.",
            """{"matchId":5,"homeScore":2,"awayScore":1}"""
        ),
        ToolSpec(
            "reschedule_match",
            "Change the kickoff time of a match. Admin only.",
            """{"matchId":5,"kickoff":"2026-12-11T20:00"}"""
        ),
        ToolSpec(
            "add_match",
            "Add a new fixture between two existing teams. Admin only.",
            """{"homeTeamId":1,"awayTeamId":2,"kickoff":"2026-12-11T20:00"}"""
        ),
        ToolSpec(
            "delete_match",
            "Delete a match for everyone (admin) or remove it from the current user's list (regular user). The app asks for confirmation first.",
            """{"matchId":5}"""
        ),
        ToolSpec(
            "set_dark_mode",
            "Turn the app's dark mode on or off.",
            """{"enabled":true}"""
        ),
        ToolSpec(
            "set_favorites_only",
            "Turn the favourites-only list filter on or off.",
            """{"enabled":true}"""
        ),
        ToolSpec(
            "open_match_details",
            "Open a match on the screen.",
            """{"matchId":5}"""
        ),
        ToolSpec(
            "get_app_status",
            "Get the current app mode and what actions are allowed.",
            """{}"""
        )
    )

    override suspend fun execute(call: ToolCall): JSONObject {
        return try {
            when (call.name) {
                "list_matches" -> listMatches(call.arguments)
                "get_match" -> getMatch(call.arguments)
                "list_teams" -> listTeams()
                "set_favorite" -> setFavorite(call.arguments)
                "update_score" -> updateScore(call.arguments)
                "reschedule_match" -> rescheduleMatch(call.arguments)
                "add_match" -> addMatch(call.arguments)
                "delete_match" -> deleteMatch(call.arguments)
                "set_dark_mode" -> setDarkMode(call.arguments)
                "set_favorites_only" -> setFavoritesOnly(call.arguments)
                "open_match_details" -> openMatchDetails(call.arguments)
                "get_app_status" -> getAppStatus()
                else -> errorResult("Unknown tool '${call.name}'.")
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            errorResult(throwable.message ?: "The tool failed.")
        }
    }

    private suspend fun listMatches(args: JSONObject): JSONObject {
        val scope = args.optString("scope", "all").lowercase().ifBlank { "all" }
        val favoritesOnly = args.optBoolean("favoritesOnly", false)
        val limit = args.optInt("limit", 30).coerceIn(1, 100)
        val admin = isAdmin()
        val matches = when (scope) {
            "results" -> repository.results().first()
            "upcoming" -> repository.upcoming().first()
            else -> repository.snapshot()
        }
        val visible = if (admin) {
            matches
        } else {
            val hidden = settings.userHiddenMatchIds.first()
            val favorites = settings.userFavoriteIds.first()
            matches
                .filter { it.match.id !in hidden }
                .map { item ->
                    item.copy(
                        match = item.match.copy(isFavorite = item.match.id in favorites)
                    )
                }
        }
        val filtered = visible
            .asSequence()
            .filter { !favoritesOnly || it.match.isFavorite }
            .take(limit)
            .toList()
        val array = JSONArray()
        filtered.forEach { array.put(matchJson(it)) }
        val label = when {
            favoritesOnly -> "favourite matches"
            scope == "results" -> "results"
            scope == "upcoming" -> "upcoming fixtures"
            else -> "matches"
        }
        return success("Found ${filtered.size} $label.") {
            put("scope", scope)
            put("matches", array)
        }
    }

    private suspend fun getMatch(args: JSONObject): JSONObject {
        val id = args.intArg("matchId")
        val admin = isAdmin()
        var match = repository.matchOnce(id)
            ?: throw IllegalArgumentException("There is no match with id $id.")
        if (!admin) {
            if (match.match.id in settings.userHiddenMatchIds.first()) {
                throw IllegalArgumentException("There is no match with id $id in your list.")
            }
            val favorites = settings.userFavoriteIds.first()
            match = match.copy(
                match = match.match.copy(isFavorite = match.match.id in favorites)
            )
        }
        return success("Read ${match.homeTeam.name} vs ${match.awayTeam.name}.") {
            put("match", matchJson(match))
        }
    }

    private suspend fun listTeams(): JSONObject {
        val teams = repository.teams().first()
        val array = JSONArray()
        teams.forEach { team ->
            array.put(JSONObject().put("id", team.id).put("name", team.name))
        }
        return success("Found ${teams.size} teams.") { put("teams", array) }
    }

    private suspend fun setFavorite(args: JSONObject): JSONObject {
        val id = args.intArg("matchId")
        val favorite = if (args.has("favorite")) args.optBoolean("favorite") else true
        val admin = isAdmin()
        val match = repository.matchOnce(id)
            ?: throw IllegalArgumentException("There is no match with id $id.")
        if (!admin && id in settings.userHiddenMatchIds.first()) {
            throw IllegalArgumentException("There is no match with id $id in your list.")
        }
        if (admin) {
            repository.setFavorite(match.match, favorite)
        } else {
            settings.setUserFavorite(id, favorite)
        }
        val updated = repository.matchOnce(id) ?: match
        val shown = if (admin) {
            updated
        } else {
            updated.copy(match = updated.match.copy(isFavorite = favorite))
        }
        val verb = if (favorite) "Added" else "Removed"
        val preposition = if (favorite) "to" else "from"
        val target = if (admin) "favourites" else "your favourites"
        return success(
            "$verb ${shown.homeTeam.name} vs ${shown.awayTeam.name} $preposition $target."
        ) {
            put("match", matchJson(shown))
        }
    }

    private suspend fun updateScore(args: JSONObject): JSONObject {
        if (!isAdmin()) {
            return errorResult(
                "Only the admin can change scores. Log in with the lock icon in the top bar first."
            )
        }
        val id = args.intArg("matchId")
        val home = args.intArg("homeScore")
        val away = args.intArg("awayScore")
        if (home !in 0..99 || away !in 0..99) {
            throw IllegalArgumentException("Scores must be between 0 and 99.")
        }
        val match = repository.matchOnce(id)
            ?: throw IllegalArgumentException("There is no match with id $id.")
        if (match.match.kickoffTime > System.currentTimeMillis()) {
            throw IllegalArgumentException(
                "${match.homeTeam.name} vs ${match.awayTeam.name} has not kicked off yet " +
                    "(${formatPromptTime(match.match.kickoffTime)}), so it cannot have a score."
            )
        }
        repository.updateScore(match.match, home, away)
        val updated = repository.matchOnce(id) ?: match
        return success("Score set to $home - $away for ${updated.homeTeam.name} vs ${updated.awayTeam.name}.") {
            put("match", matchJson(updated))
        }
    }

    private suspend fun rescheduleMatch(args: JSONObject): JSONObject {
        if (!isAdmin()) {
            return errorResult(
                "Only the admin can reschedule matches. Log in with the lock icon in the top bar first."
            )
        }
        val id = args.intArg("matchId")
        val kickoff = args.kickoffArg()
        val match = repository.matchOnce(id)
            ?: throw IllegalArgumentException("There is no match with id $id.")
        repository.reschedule(match.match, kickoff)
        val updated = repository.matchOnce(id) ?: match
        return success(
            "Moved ${updated.homeTeam.name} vs ${updated.awayTeam.name} to ${formatPromptTime(kickoff)}."
        ) {
            put("match", matchJson(updated))
        }
    }

    private suspend fun addMatch(args: JSONObject): JSONObject {
        if (!isAdmin()) {
            return errorResult("Only the admin can add new matches. Ask an admin to log in first.")
        }
        val homeId = args.intArg("homeTeamId")
        val awayId = args.intArg("awayTeamId")
        if (homeId == awayId) {
            throw IllegalArgumentException("A team cannot play against itself.")
        }
        val kickoff = args.kickoffArg()
        val teams = repository.teams().first().associateBy { it.id }
        val home = teams[homeId]
            ?: throw IllegalArgumentException("There is no team with id $homeId. Use list_teams first.")
        val away = teams[awayId]
            ?: throw IllegalArgumentException("There is no team with id $awayId. Use list_teams first.")
        val id = repository.addMatch(homeId, awayId, kickoff)
        val created = repository.matchOnce(id.toInt())
        return success("Added ${home.name} vs ${away.name} on ${formatPromptTime(kickoff)}.") {
            put("matchId", id)
            created?.let { put("match", matchJson(it)) }
        }
    }

    private suspend fun deleteMatch(args: JSONObject): JSONObject {
        val id = args.intArg("matchId")
        val admin = isAdmin()
        val match = repository.matchOnce(id)
            ?: throw IllegalArgumentException("There is no match with id $id.")
        return if (admin) {
            repository.deleteMatchById(id)
            success("Deleted ${match.homeTeam.name} vs ${match.awayTeam.name} for everyone.")
        } else {
            settings.hideMatchForUser(id)
            success(
                "Removed ${match.homeTeam.name} vs ${match.awayTeam.name} from your list. " +
                    "The shared scores are unchanged."
            )
        }
    }

    private suspend fun setDarkMode(args: JSONObject): JSONObject {
        val enabled = args.booleanArg("enabled")
        settings.setDarkMode(enabled)
        return success("Dark mode is now ${if (enabled) "on" else "off"}.")
    }

    private suspend fun setFavoritesOnly(args: JSONObject): JSONObject {
        val enabled = args.booleanArg("enabled")
        settings.setFavoritesOnly(enabled)
        return success("The favourites-only filter is now ${if (enabled) "on" else "off"}.")
    }

    private suspend fun openMatchDetails(args: JSONObject): JSONObject {
        val id = args.intArg("matchId")
        val admin = isAdmin()
        val match = repository.matchOnce(id)
            ?: throw IllegalArgumentException("There is no match with id $id.")
        if (!admin && id in settings.userHiddenMatchIds.first()) {
            throw IllegalArgumentException("There is no match with id $id in your list.")
        }
        onOpenMatch(id)
        return success("Opened ${match.homeTeam.name} vs ${match.awayTeam.name}.")
    }

    private fun getAppStatus(): JSONObject {
        val admin = isAdmin()
        return success(
            if (admin) {
                "Current mode: admin. You can add matches, update scores, reschedule, delete for everyone, favourite, and change settings."
            } else {
                "Current mode: regular user. You can favourite matches and remove them from your own list. " +
                    "Adding matches, changing scores, and rescheduling need admin login."
            }
        ) {
            put("isAdmin", admin)
            put("canAddMatch", admin)
            put("canUpdateScore", admin)
            put("canReschedule", admin)
            put("canEditMatch", admin)
            put("canDeleteMatch", true)
            put("deleteIsPersonal", !admin)
            put("canFavoriteMatch", true)
            put("favoriteIsPersonal", !admin)
            put("canChangeSettings", true)
        }
    }

    private fun matchJson(item: MatchWithTeams): JSONObject {
        val match = item.match
        val played = match.homeScore != null && match.awayScore != null
        return JSONObject().apply {
            put("id", match.id)
            put("homeTeamId", match.homeTeamId)
            put("awayTeamId", match.awayTeamId)
            put("homeTeam", item.homeTeam.name)
            put("awayTeam", item.awayTeam.name)
            put("homeScore", match.homeScore ?: JSONObject.NULL)
            put("awayScore", match.awayScore ?: JSONObject.NULL)
            put("score", if (played) "${match.homeScore} - ${match.awayScore}" else "vs")
            put("kickoff", formatPromptTime(match.kickoffTime))
            put("kickoffMillis", match.kickoffTime)
            put("favorite", match.isFavorite)
            put("played", played)
        }
    }

    private fun success(summary: String, block: JSONObject.() -> Unit = {}): JSONObject =
        JSONObject()
            .put("ok", true)
            .put("summary", summary)
            .apply(block)

    private fun errorResult(message: String): JSONObject =
        JSONObject().put("ok", false).put("error", message)

    private fun JSONObject.intArg(name: String): Int {
        if (!has(name) || isNull(name)) {
            throw IllegalArgumentException("Missing '$name'.")
        }
        return try {
            getInt(name)
        } catch (_: Exception) {
            throw IllegalArgumentException("'$name' must be a whole number.")
        }
    }

    private fun JSONObject.booleanArg(name: String): Boolean {
        if (!has(name) || isNull(name)) {
            throw IllegalArgumentException("Missing '$name'.")
        }
        return optBoolean(name)
    }

    private fun JSONObject.kickoffArg(): Long {
        if (has("kickoffMillis") && !isNull("kickoffMillis")) {
            val millis = try {
                getLong("kickoffMillis")
            } catch (_: Exception) {
                0L
            }
            if (millis > 0L) return millis
        }
        val text = optString("kickoff").ifBlank { optString("kickoffTime") }
        if (text.isBlank()) {
            throw IllegalArgumentException("Missing 'kickoff'. Use a date such as 2026-12-11T20:00.")
        }
        return parseKickoff(text)
            ?: throw IllegalArgumentException("Could not read the date '$text'. Use yyyy-MM-ddTHH:mm.")
    }
}
