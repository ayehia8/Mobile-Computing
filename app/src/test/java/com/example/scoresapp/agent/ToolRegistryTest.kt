package com.example.scoresapp.agent

import com.example.scoresapp.data.local.SettingsDataStore
import com.example.scoresapp.data.repository.MatchRepository
import com.example.scoresapp.match
import com.example.scoresapp.team
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class ToolRegistryTest {

    private lateinit var repository: MatchRepository
    private lateinit var settings: SettingsDataStore
    private lateinit var registry: ToolRegistry
    private val openedMatches = mutableListOf<Int>()

    @Before
    fun setUp() {
        repository = mock()
        settings = mock()
        openedMatches.clear()
        whenever(settings.userFavoriteIds).thenReturn(flowOf(emptySet()))
        whenever(settings.userHiddenMatchIds).thenReturn(flowOf(emptySet()))
        registry = ToolRegistry(
            repository = repository,
            settings = settings,
            onOpenMatch = { openedMatches += it }
        )
    }

    private fun adminRegistry(isAdmin: Boolean): ToolRegistry = ToolRegistry(
        repository = repository,
        settings = settings,
        onOpenMatch = { openedMatches += it },
        isAdmin = { isAdmin }
    )

    @Test
    fun `list_matches returns ids names scores and kickoff`() = runTest {
        val played = match(
            id = 4,
            home = team(1, "Al Ahly"),
            away = team(2, "Zamalek"),
            homeScore = 2,
            awayScore = 1,
            favorite = true
        )
        whenever(repository.snapshot()).thenReturn(listOf(played))

        val result = adminRegistry(isAdmin = true).execute(
            ToolCall("list_matches", JSONObject().put("scope", "all"))
        )

        assertTrue(result.getBoolean("ok"))
        val matches = result.getJSONArray("matches")
        assertEquals(1, matches.length())
        val first = matches.getJSONObject(0)
        assertEquals(4, first.getInt("id"))
        assertEquals("Al Ahly", first.getString("homeTeam"))
        assertEquals("2 - 1", first.getString("score"))
        assertTrue(first.getBoolean("favorite"))
    }

    @Test
    fun `list_matches can filter favourites only`() = runTest {
        val favourite = match(id = 1, favorite = true)
        val normal = match(id = 2, favorite = false)
        whenever(repository.snapshot()).thenReturn(listOf(favourite, normal))

        val result = adminRegistry(isAdmin = true).execute(
            ToolCall(
                "list_matches",
                JSONObject().put("favoritesOnly", true)
            )
        )

        val matches = result.getJSONArray("matches")
        assertEquals(1, matches.length())
        assertEquals(1, matches.getJSONObject(0).getInt("id"))
    }

    @Test
    fun `list_matches respects the requested scope`() = runTest {
        val upcoming = match(id = 8)
        whenever(repository.upcoming()).thenReturn(flowOf(listOf(upcoming)))

        val result = registry.execute(
            ToolCall("list_matches", JSONObject().put("scope", "upcoming"))
        )

        assertEquals(1, result.getJSONArray("matches").length())
        verify(repository, never()).snapshot()
    }

    @Test
    fun `list_matches overlays personal favourites and hides removed matches for a user`() = runTest {
        val favourite = match(id = 1, favorite = false)
        val hidden = match(id = 2)
        val normal = match(id = 3)
        whenever(repository.snapshot()).thenReturn(listOf(favourite, hidden, normal))
        whenever(settings.userFavoriteIds).thenReturn(flowOf(setOf(1)))
        whenever(settings.userHiddenMatchIds).thenReturn(flowOf(setOf(2)))

        val result = registry.execute(
            ToolCall("list_matches", JSONObject().put("scope", "all"))
        )

        val matches = result.getJSONArray("matches")
        assertEquals(2, matches.length())
        assertTrue(matches.getJSONObject(0).getBoolean("favorite"))
        assertEquals(3, matches.getJSONObject(1).getInt("id"))
    }

    @Test
    fun `add_match rejects a team playing itself`() = runTest {
        val result = adminRegistry(isAdmin = true).execute(
            ToolCall(
                "add_match",
                JSONObject()
                    .put("homeTeamId", 1)
                    .put("awayTeamId", 1)
                    .put("kickoff", "2026-12-11T20:00")
            )
        )

        assertFalse(result.getBoolean("ok"))
        assertTrue(result.getString("error").contains("itself"))
        verify(repository, never()).addMatch(any(), any(), any())
    }

    @Test
    fun `add_match resolves team ids and returns the new match`() = runTest {
        val home = team(1, "Al Ahly")
        val away = team(2, "Zamalek")
        val created = match(id = 12, home = home, away = away, kickoff = 1L)
        whenever(repository.teams()).thenReturn(flowOf(listOf(home, away)))
        whenever(repository.addMatch(1, 2, 1_800_000_000_000L)).thenReturn(12L)
        whenever(repository.matchOnce(12)).thenReturn(created)

        val result = adminRegistry(isAdmin = true).execute(
            ToolCall(
                "add_match",
                JSONObject()
                    .put("homeTeamId", 1)
                    .put("awayTeamId", 2)
                    .put("kickoffMillis", 1_800_000_000_000L)
            )
        )

        assertTrue(result.getBoolean("ok"))
        assertEquals(12L, result.getLong("matchId"))
        verify(repository).addMatch(1, 2, 1_800_000_000_000L)
    }

    @Test
    fun `get_app_status reports the admin mode and what is allowed`() = runTest {
        val admin = adminRegistry(isAdmin = true).execute(ToolCall("get_app_status", JSONObject()))
        assertTrue(admin.getBoolean("ok"))
        assertTrue(admin.getBoolean("isAdmin"))
        assertTrue(admin.getBoolean("canAddMatch"))
        assertTrue(admin.getBoolean("canUpdateScore"))
        assertTrue(admin.getBoolean("canReschedule"))
        assertFalse(admin.getBoolean("deleteIsPersonal"))

        val user = adminRegistry(isAdmin = false).execute(ToolCall("get_app_status", JSONObject()))
        assertTrue(user.getBoolean("ok"))
        assertFalse(user.getBoolean("isAdmin"))
        assertFalse(user.getBoolean("canAddMatch"))
        assertFalse(user.getBoolean("canUpdateScore"))
        assertFalse(user.getBoolean("canReschedule"))
        assertTrue(user.getBoolean("canFavoriteMatch"))
        assertTrue(user.getBoolean("favoriteIsPersonal"))
        assertTrue(user.getBoolean("canDeleteMatch"))
        assertTrue(user.getBoolean("deleteIsPersonal"))
        assertTrue(user.getString("summary").contains("regular user", ignoreCase = true))
    }

    @Test
    fun `add_match is rejected when the user is not an admin`() = runTest {
        val result = adminRegistry(isAdmin = false).execute(
            ToolCall(
                "add_match",
                JSONObject()
                    .put("homeTeamId", 1)
                    .put("awayTeamId", 2)
                    .put("kickoffMillis", 1_800_000_000_000L)
            )
        )

        assertFalse(result.getBoolean("ok"))
        assertTrue(result.getString("error").contains("admin", ignoreCase = true))
        verify(repository, never()).addMatch(any(), any(), any())
    }

    @Test
    fun `set_favorite writes the shared match for an admin`() = runTest {
        val item = match(id = 3, favorite = false)
        whenever(repository.matchOnce(3)).thenReturn(item)

        val result = adminRegistry(isAdmin = true).execute(
            ToolCall(
                "set_favorite",
                JSONObject().put("matchId", 3).put("favorite", true)
            )
        )

        assertTrue(result.getBoolean("ok"))
        verify(repository).setFavorite(item.match, true)
    }

    @Test
    fun `set_favorite stays personal for a regular user`() = runTest {
        val item = match(id = 3, favorite = false)
        whenever(repository.matchOnce(3)).thenReturn(item)

        val result = adminRegistry(isAdmin = false).execute(
            ToolCall(
                "set_favorite",
                JSONObject().put("matchId", 3).put("favorite", true)
            )
        )

        assertTrue(result.getBoolean("ok"))
        verify(settings).setUserFavorite(3, true)
        verify(repository, never()).setFavorite(any(), any())
    }

    @Test
    fun `delete_match removes the shared row for an admin`() = runTest {
        val item = match(id = 7)
        whenever(repository.matchOnce(7)).thenReturn(item)

        val result = adminRegistry(isAdmin = true).execute(
            ToolCall("delete_match", JSONObject().put("matchId", 7))
        )

        assertTrue(result.getBoolean("ok"))
        verify(repository).deleteMatchById(7)
    }

    @Test
    fun `delete_match hides the row only for a regular user`() = runTest {
        val item = match(id = 7)
        whenever(repository.matchOnce(7)).thenReturn(item)

        val result = adminRegistry(isAdmin = false).execute(
            ToolCall("delete_match", JSONObject().put("matchId", 7))
        )

        assertTrue(result.getBoolean("ok"))
        assertTrue(result.getString("summary").contains("your list", ignoreCase = true))
        verify(settings).hideMatchForUser(7)
        verify(repository, never()).deleteMatchById(any())
        verify(repository, never()).deleteMatch(any())
    }

    @Test
    fun `update_score is rejected for a regular user`() = runTest {
        val result = adminRegistry(isAdmin = false).execute(
            ToolCall(
                "update_score",
                JSONObject().put("matchId", 1).put("homeScore", 2).put("awayScore", 1)
            )
        )

        assertFalse(result.getBoolean("ok"))
        assertTrue(result.getString("error").contains("admin", ignoreCase = true))
        verify(repository, never()).updateScore(any(), any(), any())
    }

    @Test
    fun `update_score writes the shared score for an admin`() = runTest {
        val item = match(id = 1)
        whenever(repository.matchOnce(1)).thenReturn(item)

        val result = adminRegistry(isAdmin = true).execute(
            ToolCall(
                "update_score",
                JSONObject().put("matchId", 1).put("homeScore", 2).put("awayScore", 1)
            )
        )

        assertTrue(result.getBoolean("ok"))
        verify(repository).updateScore(item.match, 2, 1)
    }

    @Test
    fun `reschedule is rejected for a regular user`() = runTest {
        val result = adminRegistry(isAdmin = false).execute(
            ToolCall(
                "reschedule_match",
                JSONObject().put("matchId", 1).put("kickoffMillis", 1_800_000_000_000L)
            )
        )

        assertFalse(result.getBoolean("ok"))
        assertTrue(result.getString("error").contains("admin", ignoreCase = true))
        verify(repository, never()).reschedule(any(), any())
    }

    @Test
    fun `reschedule writes the shared kickoff for an admin`() = runTest {
        val item = match(id = 1)
        whenever(repository.matchOnce(1)).thenReturn(item)

        val result = adminRegistry(isAdmin = true).execute(
            ToolCall(
                "reschedule_match",
                JSONObject().put("matchId", 1).put("kickoffMillis", 1_800_000_000_000L)
            )
        )

        assertTrue(result.getBoolean("ok"))
        verify(repository).reschedule(item.match, 1_800_000_000_000L)
    }

    @Test
    fun `open_match_details notifies the ui`() = runTest {
        whenever(repository.matchOnce(5)).thenReturn(match(id = 5))

        val result = registry.execute(
            ToolCall("open_match_details", JSONObject().put("matchId", 5))
        )

        assertTrue(result.getBoolean("ok"))
        assertEquals(listOf(5), openedMatches)
    }

    @Test
    fun `settings tools update the data store`() = runTest {
        registry.execute(ToolCall("set_dark_mode", JSONObject().put("enabled", true)))
        registry.execute(
            ToolCall("set_favorites_only", JSONObject().put("enabled", false))
        )

        verify(settings).setDarkMode(true)
        verify(settings).setFavoritesOnly(false)
    }

    @Test
    fun `an unknown tool returns a readable error`() = runTest {
        val result = registry.execute(ToolCall("launch_rocket", JSONObject()))

        assertFalse(result.getBoolean("ok"))
        assertTrue(result.getString("error").contains("Unknown tool"))
    }
}
