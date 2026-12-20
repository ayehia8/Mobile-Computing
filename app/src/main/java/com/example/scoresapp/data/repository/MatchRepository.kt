package com.example.scoresapp.data.repository

import com.example.scoresapp.data.local.MatchDao
import com.example.scoresapp.data.local.MatchEntity
import com.example.scoresapp.data.local.MatchWithTeams
import com.example.scoresapp.data.local.TeamDao
import com.example.scoresapp.data.local.TeamEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow

class MatchRepository(
    private val matchDao: MatchDao,
    private val teamDao: TeamDao
) {
    /**
     * Emits the current time immediately, then once a minute. Re-querying with a fresh
     * "now" makes matches move from upcoming to results on their own, instead of only
     * after the process is restarted.
     */
    private fun nowFlow(): Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000L)
        }
    }

    // Read
    @OptIn(ExperimentalCoroutinesApi::class)
    fun results(): Flow<List<MatchWithTeams>> =
        nowFlow().flatMapLatest { now -> matchDao.getResults(now) }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun upcoming(): Flow<List<MatchWithTeams>> =
        nowFlow().flatMapLatest { now -> matchDao.getUpcoming(now) }

    fun match(id: Int): Flow<MatchWithTeams?> = matchDao.getById(id)

    fun teams(): Flow<List<TeamEntity>> = teamDao.getAll()

    /** One-shot read used by the assistant tools: finished and upcoming matches together. */
    suspend fun snapshot(): List<MatchWithTeams> {
        val now = System.currentTimeMillis()
        return matchDao.getResults(now).first() + matchDao.getUpcoming(now).first()
    }

    /** One-shot read used by the assistant tools. */
    suspend fun matchOnce(id: Int): MatchWithTeams? = matchDao.getById(id).first()

    /**
     * Finds a team by name (case-insensitive) or creates it. Used when the Flutter app
     * sends a fixture with team names that are not in the database yet.
     */
    suspend fun ensureTeam(name: String): TeamEntity {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "A team name cannot be empty." }
        val existing = teamDao.getAll().first()
            .firstOrNull { it.name.equals(clean, ignoreCase = true) }
        if (existing != null) return existing

        val team = TeamEntity(id = (teamDao.maxId() ?: 0) + 1, name = clean)
        teamDao.insertAll(listOf(team))
        return team
    }

    /**
     * Creates a fixture received from the Flutter companion app. The kickoff time,
     * optional score and favourite flag are applied in the same operation.
     */
    suspend fun importMatch(
        homeTeam: String,
        awayTeam: String,
        kickoffTime: Long,
        homeScore: Int? = null,
        awayScore: Int? = null,
        favorite: Boolean = false
    ): Int {
        val home = ensureTeam(homeTeam)
        val away = ensureTeam(awayTeam)
        val id = addMatch(home.id, away.id, kickoffTime).toInt()
        val created = matchOnce(id)?.match ?: return id

        // A fixture that has not kicked off cannot have a final score, so a score that
        // arrives with a future kickoff is ignored instead of putting a scored match in Upcoming.
        val scored = homeScore != null && awayScore != null &&
            kickoffTime <= System.currentTimeMillis()
        if (scored || favorite) {
            matchDao.update(
                created.copy(
                    homeScore = if (scored) homeScore else created.homeScore,
                    awayScore = if (scored) awayScore else created.awayScore,
                    isFavorite = favorite
                )
            )
        }
        return id
    }

    // Create
    suspend fun addMatch(homeTeamId: Int, awayTeamId: Int, kickoffTime: Long): Long =
        matchDao.insert(
            MatchEntity(
                homeTeamId = homeTeamId,
                awayTeamId = awayTeamId,
                kickoffTime = kickoffTime
            )
        )

    // Update
    suspend fun updateScore(match: MatchEntity, home: Int, away: Int) =
        matchDao.update(match.copy(homeScore = home, awayScore = away))

    suspend fun reschedule(match: MatchEntity, newKickoff: Long) =
        matchDao.update(
            if (newKickoff > System.currentTimeMillis()) {
                // Moved into the future means not played yet, so the old score no longer applies.
                match.copy(kickoffTime = newKickoff, homeScore = null, awayScore = null)
            } else {
                match.copy(kickoffTime = newKickoff)
            }
        )

    suspend fun toggleFavorite(match: MatchEntity) =
        matchDao.setFavorite(match.id, !match.isFavorite)

    suspend fun setFavorite(match: MatchEntity, favorite: Boolean) =
        matchDao.setFavorite(match.id, favorite)

    // Delete
    suspend fun deleteMatch(match: MatchEntity) = matchDao.delete(match)

    suspend fun deleteMatchById(id: Int) = matchDao.deleteById(id)
}
