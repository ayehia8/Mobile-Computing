package com.example.scoresapp

import com.example.scoresapp.data.local.MatchEntity
import com.example.scoresapp.data.local.MatchWithTeams
import com.example.scoresapp.data.local.TeamEntity

/** Small builders shared by the unit tests. */
fun team(id: Int, name: String): TeamEntity = TeamEntity(id = id, name = name)

fun match(
    id: Int = 1,
    home: TeamEntity = team(1, "Al Ahly"),
    away: TeamEntity = team(2, "Zamalek"),
    kickoff: Long = 1_700_000_000_000L,
    homeScore: Int? = null,
    awayScore: Int? = null,
    favorite: Boolean = false
): MatchWithTeams = MatchWithTeams(
    match = MatchEntity(
        id = id,
        homeTeamId = home.id,
        awayTeamId = away.id,
        kickoffTime = kickoff,
        homeScore = homeScore,
        awayScore = awayScore,
        isFavorite = favorite
    ),
    homeTeam = home,
    awayTeam = away
)
