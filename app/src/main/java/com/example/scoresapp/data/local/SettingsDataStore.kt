package com.example.scoresapp.data.local

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * Settings for the assistant. The API key is kept on the device only and is never
 * written into the repository.
 */
data class AiSettings(
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    val apiKey: String = "",
    val offline: Boolean = false
) {
    /** Offline demo mode is used when the switch is on or no key has been entered. */
    val useOffline: Boolean get() = offline || apiKey.isBlank()

    companion object {
        // Gemini exposes an OpenAI-compatible endpoint, so one client works with Gemini,
        // OpenAI, Groq, OpenRouter and Ollama (the base URL is editable in the app).
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/openai"
        const val DEFAULT_MODEL = "gemini-2.5-flash"
    }
}

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val FAVORITES_ONLY = booleanPreferencesKey("favorites_only")
        val AI_BASE_URL = stringPreferencesKey("ai_base_url")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val AI_API_KEY = stringPreferencesKey("ai_api_key")
        val AI_OFFLINE = booleanPreferencesKey("ai_offline")
        val ADMIN_LOGGED_IN = booleanPreferencesKey("admin_logged_in")
        val ADMIN_PIN = stringPreferencesKey("admin_pin")
        val USER_FAVORITE_IDS = stringSetPreferencesKey("user_favorite_ids")
        val USER_HIDDEN_IDS = stringSetPreferencesKey("user_hidden_ids")
    }

    private val preferences: Flow<Preferences> =
        context.dataStore.data.catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }

    val darkMode: Flow<Boolean> =
        preferences.map { it[Keys.DARK_MODE] ?: false }

    val favoritesOnly: Flow<Boolean> =
        preferences.map { it[Keys.FAVORITES_ONLY] ?: false }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setFavoritesOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FAVORITES_ONLY] = enabled }
    }

    val aiSettings: Flow<AiSettings> = preferences.map { prefs ->
        AiSettings(
            baseUrl = prefs[Keys.AI_BASE_URL] ?: AiSettings.DEFAULT_BASE_URL,
            model = prefs[Keys.AI_MODEL] ?: AiSettings.DEFAULT_MODEL,
            apiKey = prefs[Keys.AI_API_KEY] ?: "",
            offline = prefs[Keys.AI_OFFLINE] ?: false
        )
    }

    suspend fun setAiSettings(settings: AiSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AI_BASE_URL] = settings.baseUrl.trim()
            prefs[Keys.AI_MODEL] = settings.model.trim()
            prefs[Keys.AI_API_KEY] = settings.apiKey.trim()
            prefs[Keys.AI_OFFLINE] = settings.offline
        }
    }

    val isAdmin: Flow<Boolean> =
        preferences.map { it[Keys.ADMIN_LOGGED_IN] ?: false }

    val adminPin: Flow<String> =
        preferences.map { it[Keys.ADMIN_PIN] ?: DEFAULT_ADMIN_PIN }

    suspend fun setAdminLoggedIn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ADMIN_LOGGED_IN] = enabled }
    }

    suspend fun setAdminPin(pin: String) {
        context.dataStore.edit { it[Keys.ADMIN_PIN] = pin }
    }

    /**
     * A regular user's favourites and removed matches are kept here, not on the match
     * rows, so they never change the shared scores that an admin manages.
     */
    val userFavoriteIds: Flow<Set<Int>> = preferences.map { prefs ->
        prefs[Keys.USER_FAVORITE_IDS].orEmpty()
            .mapNotNull { it.toIntOrNull() }
            .toSet()
    }

    val userHiddenMatchIds: Flow<Set<Int>> = preferences.map { prefs ->
        prefs[Keys.USER_HIDDEN_IDS].orEmpty()
            .mapNotNull { it.toIntOrNull() }
            .toSet()
    }

    suspend fun setUserFavorite(matchId: Int, favorite: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.USER_FAVORITE_IDS].orEmpty()
            val key = matchId.toString()
            prefs[Keys.USER_FAVORITE_IDS] =
                if (favorite) current + key else current - key
        }
    }

    suspend fun hideMatchForUser(matchId: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.USER_HIDDEN_IDS] =
                prefs[Keys.USER_HIDDEN_IDS].orEmpty() + matchId.toString()
        }
    }

    suspend fun restoreMatchForUser(matchId: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.USER_HIDDEN_IDS] =
                prefs[Keys.USER_HIDDEN_IDS].orEmpty() - matchId.toString()
        }
    }

    companion object {
        const val DEFAULT_ADMIN_PIN = "1234"
    }
}


