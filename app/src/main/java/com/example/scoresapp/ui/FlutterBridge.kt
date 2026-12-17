package com.example.scoresapp.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.example.scoresapp.data.local.MatchWithTeams

/**
 * A fixture sent from the Flutter companion app. The two apps talk over an explicit
 * Android intent, so no server, account or network connection is needed.
 */
data class ImportedMatch(
    val homeTeam: String,
    val awayTeam: String,
    val kickoffTime: Long,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val favorite: Boolean = false
)

/**
 * The handoff contract between the native app and `flutter_scores`.
 *
 * Android -> Flutter: [openInFlutter] starts the Flutter activity with the match extras.
 * Flutter -> Android: the Flutter app sends [ACTION_IMPORT_MATCH] to [SCORES_ACTIVITY]
 * with the same extra names; [readImportedMatch] turns it back into an [ImportedMatch].
 */
object FlutterBridge {

    const val FLUTTER_PACKAGE = "com.example.flutter_scores"
    const val FLUTTER_ACTIVITY = "com.example.flutter_scores.MainActivity"

    const val SCORES_PACKAGE = "com.example.scoresapp"
    const val SCORES_ACTIVITY = "com.example.scoresapp.ui.MainActivity"

    const val ACTION_IMPORT_MATCH = "com.example.scoresapp.action.IMPORT_MATCH"

    const val EXTRA_HOME_TEAM = "bridge_home_team"
    const val EXTRA_AWAY_TEAM = "bridge_away_team"
    const val EXTRA_KICKOFF = "bridge_kickoff"
    const val EXTRA_HOME_SCORE = "bridge_home_score"
    const val EXTRA_AWAY_SCORE = "bridge_away_score"
    const val EXTRA_FAVORITE = "bridge_favorite"
    const val NO_SCORE = -1

    fun isFlutterInstalled(context: Context): Boolean =
        context.packageManager.getLaunchIntentForPackage(FLUTTER_PACKAGE) != null

    /** Starts the Flutter app on the details of [item]. Returns false if it is not installed. */
    fun openInFlutter(context: Context, item: MatchWithTeams): Boolean {
        if (!isFlutterInstalled(context)) return false

        val match = item.match
        val intent = Intent().apply {
            setClassName(FLUTTER_PACKAGE, FLUTTER_ACTIVITY)
            putExtra(EXTRA_HOME_TEAM, item.homeTeam.name)
            putExtra(EXTRA_AWAY_TEAM, item.awayTeam.name)
            putExtra(EXTRA_KICKOFF, match.kickoffTime)
            putExtra(EXTRA_HOME_SCORE, match.homeScore ?: NO_SCORE)
            putExtra(EXTRA_AWAY_SCORE, match.awayScore ?: NO_SCORE)
            putExtra(EXTRA_FAVORITE, match.isFavorite)
        }

        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /** Reads the fixture extras from an intent sent by the Flutter app, or null. */
    fun readImportedMatch(intent: Intent?): ImportedMatch? {
        if (intent == null) return null
        val hasPayload = intent.hasExtra(EXTRA_HOME_TEAM) && intent.hasExtra(EXTRA_AWAY_TEAM)
        if (intent.action != ACTION_IMPORT_MATCH && !hasPayload) return null

        val home = intent.getStringExtra(EXTRA_HOME_TEAM)?.trim().orEmpty()
        val away = intent.getStringExtra(EXTRA_AWAY_TEAM)?.trim().orEmpty()
        val kickoff = intent.getLongExtra(EXTRA_KICKOFF, 0L)
        if (home.isEmpty() || away.isEmpty() || home.equals(away, ignoreCase = true)) return null
        if (kickoff <= 0L) return null

        val homeScore = intent.getIntExtra(EXTRA_HOME_SCORE, NO_SCORE).takeIf { it >= 0 }
        val awayScore = intent.getIntExtra(EXTRA_AWAY_SCORE, NO_SCORE).takeIf { it >= 0 }
        val scored = homeScore != null && awayScore != null

        return ImportedMatch(
            homeTeam = home,
            awayTeam = away,
            kickoffTime = kickoff,
            homeScore = if (scored) homeScore else null,
            awayScore = if (scored) awayScore else null,
            favorite = intent.getBooleanExtra(EXTRA_FAVORITE, false)
        )
    }
}
