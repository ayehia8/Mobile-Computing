package com.example.scoresapp.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.scoresapp.ScoresApplication
import com.example.scoresapp.data.local.MatchEntity
import com.example.scoresapp.data.local.MatchWithTeams
import com.example.scoresapp.data.local.TeamEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MatchViewModel(app: Application) : AndroidViewModel(app) {

    private val scoresApp = app as ScoresApplication
    private val repo = scoresApp.repository
    private val settings = scoresApp.settings

    private val whileSubscribed = SharingStarted.WhileSubscribed(5_000)

    val darkMode: StateFlow<Boolean> =
        settings.darkMode.stateIn(viewModelScope, whileSubscribed, false)

    val favoritesOnly: StateFlow<Boolean> =
        settings.favoritesOnly.stateIn(viewModelScope, whileSubscribed, false)

    val isAdmin: StateFlow<Boolean> =
        settings.isAdmin.stateIn(viewModelScope, whileSubscribed, false)

    val results: StateFlow<List<MatchWithTeams>> =
        combine(
            repo.results(),
            favoritesOnly,
            isAdmin,
            settings.userFavoriteIds,
            settings.userHiddenMatchIds
        ) { list, onlyFav, admin, favorites, hidden ->
            personalize(list, onlyFav, admin, favorites, hidden)
        }.stateIn(viewModelScope, whileSubscribed, emptyList())

    val upcoming: StateFlow<List<MatchWithTeams>> =
        combine(
            repo.upcoming(),
            favoritesOnly,
            isAdmin,
            settings.userFavoriteIds,
            settings.userHiddenMatchIds
        ) { list, onlyFav, admin, favorites, hidden ->
            personalize(list, onlyFav, admin, favorites, hidden)
        }.stateIn(viewModelScope, whileSubscribed, emptyList())

    val teams: StateFlow<List<TeamEntity>> =
        repo.teams().stateIn(viewModelScope, whileSubscribed, emptyList())

    val adminPin: StateFlow<String> =
        settings.adminPin.stateIn(viewModelScope, whileSubscribed, com.example.scoresapp.data.local.SettingsDataStore.DEFAULT_ADMIN_PIN)

    /** Single match stream used by the details screen (opened via an explicit Intent). */
    fun match(id: Int): Flow<MatchWithTeams?> = combine(
        repo.match(id),
        isAdmin,
        settings.userFavoriteIds,
        settings.userHiddenMatchIds
    ) { item, admin, favorites, hidden ->
        when {
            item == null -> null
            admin -> item
            item.match.id in hidden -> null
            else -> item.copy(
                match = item.match.copy(isFavorite = item.match.id in favorites)
            )
        }
    }

    /** Adding matches changes the shared data, so only an admin may do it. */
    fun addMatch(homeId: Int, awayId: Int, kickoff: Long) =
        viewModelScope.launch {
            if (!settings.isAdmin.first()) return@launch
            repo.addMatch(homeId, awayId, kickoff)
        }

    /** Inserts a fixture received from the Flutter companion app. */
    fun importMatch(imported: ImportedMatch) =
        viewModelScope.launch {
            if (!settings.isAdmin.first()) return@launch
            repo.importMatch(
                homeTeam = imported.homeTeam,
                awayTeam = imported.awayTeam,
                kickoffTime = imported.kickoffTime,
                homeScore = imported.homeScore,
                awayScore = imported.awayScore,
                favorite = imported.favorite
            )
        }

    /** Scores and kickoff times belong to the shared data, so only an admin may change them. */
    fun updateScore(match: MatchEntity, home: Int, away: Int) =
        viewModelScope.launch {
            if (!settings.isAdmin.first()) return@launch
            if (match.kickoffTime > System.currentTimeMillis()) return@launch
            repo.updateScore(match, home, away)
        }

    fun reschedule(match: MatchEntity, newKickoff: Long) =
        viewModelScope.launch {
            if (!settings.isAdmin.first()) return@launch
            repo.reschedule(match, newKickoff)
        }

    fun toggleFavorite(match: MatchEntity) =
        viewModelScope.launch {
            if (settings.isAdmin.first()) {
                repo.toggleFavorite(match)
            } else {
                settings.setUserFavorite(match.id, !match.isFavorite)
            }
        }

    fun deleteMatch(match: MatchEntity) =
        viewModelScope.launch {
            if (settings.isAdmin.first()) {
                repo.deleteMatch(match)
            } else {
                settings.hideMatchForUser(match.id)
            }
        }

    fun restoreMatch(match: MatchEntity) =
        viewModelScope.launch { settings.restoreMatchForUser(match.id) }

    /**
     * Admin mode uses the shared columns in Room. Regular-user mode overlays personal
     * favourites and hides the matches that user removed, without touching the database.
     */
    private fun personalize(
        items: List<MatchWithTeams>,
        favoritesOnly: Boolean,
        isAdmin: Boolean,
        favorites: Set<Int>,
        hidden: Set<Int>
    ): List<MatchWithTeams> {
        val visible = if (isAdmin) items else items.filter { it.match.id !in hidden }
        val mapped = if (isAdmin) {
            visible
        } else {
            visible.map { item ->
                item.copy(
                    match = item.match.copy(isFavorite = item.match.id in favorites)
                )
            }
        }
        return if (favoritesOnly) mapped.filter { it.match.isFavorite } else mapped
    }

    fun setDarkMode(enabled: Boolean) =
        viewModelScope.launch { settings.setDarkMode(enabled) }

    fun setFavoritesOnly(enabled: Boolean) =
        viewModelScope.launch { settings.setFavoritesOnly(enabled) }

    fun loginAdmin(pin: String, currentPin: String): Boolean {
        val ok = pin.trim() == currentPin
        if (ok) viewModelScope.launch { settings.setAdminLoggedIn(true) }
        return ok
    }

    fun logoutAdmin() = viewModelScope.launch { settings.setAdminLoggedIn(false) }

    fun changeAdminPin(newPin: String) = viewModelScope.launch {
        settings.setAdminPin(newPin.trim())
    }
}
