package com.example.scoresapp.data.repository

import com.example.scoresapp.data.local.MatchDao
import com.example.scoresapp.data.local.TeamDao
import com.example.scoresapp.data.local.TeamEntity
import com.example.scoresapp.match
import com.example.scoresapp.team
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.InjectMocks
import org.mockito.Mock
import org.mockito.junit.MockitoJUnitRunner
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(MockitoJUnitRunner::class)
class MatchRepositoryTest {

    @Mock
    lateinit var matchDao: MatchDao

    @Mock
    lateinit var teamDao: TeamDao

    @InjectMocks
    lateinit var repository: MatchRepository

    @Test
    fun `addMatch inserts a fixture and returns the new row id`() = runTest {
        whenever(matchDao.insert(any())).thenReturn(42L)

        val id = repository.addMatch(homeTeamId = 1, awayTeamId = 2, kickoffTime = 999L)

        assertEquals(42L, id)
        val captor = argumentCaptor<com.example.scoresapp.data.local.MatchEntity>()
        verify(matchDao).insert(captor.capture())
        assertEquals(1, captor.firstValue.homeTeamId)
        assertEquals(2, captor.firstValue.awayTeamId)
        assertEquals(999L, captor.firstValue.kickoffTime)
    }

    @Test
    fun `updateScore copies the score onto the stored match`() = runTest {
        val item = match(homeScore = null, awayScore = null)

        repository.updateScore(item.match, home = 3, away = 2)

        verify(matchDao).update(item.match.copy(homeScore = 3, awayScore = 2))
    }

    @Test
    fun `setFavorite writes the requested value instead of toggling`() = runTest {
        val item = match(favorite = false)

        repository.setFavorite(item.match, favorite = true)

        verify(matchDao).setFavorite(item.match.id, true)
    }

    @Test
    fun `deleteMatchById delegates to the delete query`() = runTest {
        repository.deleteMatchById(7)

        verify(matchDao).deleteById(7)
    }

    @Test
    fun `snapshot combines results and upcoming matches`() = runTest {
        val played = match(id = 1, homeScore = 2, awayScore = 1)
        val upcoming = match(id = 2)
        whenever(matchDao.getResults(any())).thenReturn(flowOf(listOf(played)))
        whenever(matchDao.getUpcoming(any())).thenReturn(flowOf(listOf(upcoming)))

        val snapshot = repository.snapshot()

        assertEquals(listOf(played, upcoming), snapshot)
    }

    @Test
    fun `ensureTeam reuses an existing name ignoring case and spaces`() = runTest {
        val existing = team(1, "Al Ahly")
        whenever(teamDao.getAll()).thenReturn(flowOf(listOf(existing)))

        val result = repository.ensureTeam("  al ahly ")

        assertSame(existing, result)
        verify(teamDao, never()).insertAll(any())
    }

    @Test
    fun `ensureTeam creates a new team with the next id`() = runTest {
        whenever(teamDao.getAll()).thenReturn(flowOf(emptyList()))
        whenever(teamDao.maxId()).thenReturn(4)

        val result = repository.ensureTeam("New Club")

        assertEquals(5, result.id)
        assertEquals("New Club", result.name)
        verify(teamDao).insertAll(listOf(TeamEntity(5, "New Club")))
    }

    @Test
    fun `importMatch applies the score and favourite flag from Flutter`() = runTest {
        val home = team(1, "Al Ahly")
        val away = team(2, "Zamalek")
        val created = match(id = 9, home = home, away = away, kickoff = 500L)
        whenever(teamDao.getAll()).thenReturn(flowOf(listOf(home, away)))
        whenever(matchDao.insert(any())).thenReturn(9L)
        whenever(matchDao.getById(9)).thenReturn(flowOf(created))

        val id = repository.importMatch(
            homeTeam = "Al Ahly",
            awayTeam = "Zamalek",
            kickoffTime = 500L,
            homeScore = 2,
            awayScore = 1,
            favorite = true
        )

        assertEquals(9, id)
        verify(matchDao).update(
            created.match.copy(homeScore = 2, awayScore = 1, isFavorite = true)
        )
    }
}
