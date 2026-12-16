package com.example.flutter_scores

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/**
 * Hosts the Flutter UI and implements the same-device handoff with the Scores app.
 *
 * Android -> Flutter: the launch intent extras are exposed to Dart as a map.
 * Flutter -> Android: Dart calls `sendMatchToScores`; this activity starts the Scores
 * import activity with the fixture extras.
 */
class MainActivity : FlutterActivity() {

    private var channel: MethodChannel? = null
    private var pendingMatch: Map<String, Any?>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // Read before super.onCreate: configureFlutterEngine runs during it and Dart asks
        // for the initial match immediately.
        pendingMatch = readMatch(intent)
        super.onCreate(savedInstanceState)
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)

        val methodChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL)
        methodChannel.setMethodCallHandler { call, result ->
            when (call.method) {
                "getInitialMatch" -> {
                    val match = pendingMatch ?: readMatch(intent)
                    pendingMatch = null
                    result.success(match)
                }

                "sendMatchToScores" -> sendMatchToScores(call, result)

                else -> result.notImplemented()
            }
        }
        channel = methodChannel
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        val match = readMatch(intent) ?: return
        pendingMatch = match
        channel?.invokeMethod("incomingMatch", match)
    }

    private fun sendMatchToScores(call: MethodCall, result: MethodChannel.Result) {
        val arguments = call.arguments as? Map<*, *>
        if (arguments == null) {
            result.error("bad_arguments", "The fixture payload is missing.", null)
            return
        }

        val home = (arguments["homeTeam"] as? String)?.trim().orEmpty()
        val away = (arguments["awayTeam"] as? String)?.trim().orEmpty()
        val kickoff = (arguments["kickoff"] as? Number)?.toLong() ?: 0L

        if (home.isEmpty() || away.isEmpty() || kickoff <= 0L ||
            home.equals(away, ignoreCase = true)
        ) {
            result.error(
                "bad_arguments",
                "A fixture needs two different teams and a kickoff time.",
                null
            )
            return
        }

        val homeScore = (arguments["homeScore"] as? Number)?.toInt() ?: NO_SCORE
        val awayScore = (arguments["awayScore"] as? Number)?.toInt() ?: NO_SCORE
        val favorite = arguments["favorite"] == true

        val intent = Intent().apply {
            setClassName(SCORES_PACKAGE, SCORES_ACTIVITY)
            action = ACTION_IMPORT_MATCH
            putExtra(EXTRA_HOME_TEAM, home)
            putExtra(EXTRA_AWAY_TEAM, away)
            putExtra(EXTRA_KICKOFF, kickoff)
            putExtra(EXTRA_HOME_SCORE, homeScore)
            putExtra(EXTRA_AWAY_SCORE, awayScore)
            putExtra(EXTRA_FAVORITE, favorite)
        }

        try {
            startActivity(intent)
            result.success(true)
        } catch (_: ActivityNotFoundException) {
            result.success(false)
        }
    }

    private fun readMatch(intent: Intent?): Map<String, Any?>? {
        if (intent == null) return null

        val home = intent.getStringExtra(EXTRA_HOME_TEAM)?.trim().orEmpty()
        val away = intent.getStringExtra(EXTRA_AWAY_TEAM)?.trim().orEmpty()
        val kickoff = intent.getLongExtra(EXTRA_KICKOFF, 0L)
        if (home.isEmpty() || away.isEmpty() || kickoff <= 0L) return null

        val homeScore = intent.getIntExtra(EXTRA_HOME_SCORE, NO_SCORE)
        val awayScore = intent.getIntExtra(EXTRA_AWAY_SCORE, NO_SCORE)

        return hashMapOf(
            "homeTeam" to home,
            "awayTeam" to away,
            "kickoff" to kickoff,
            "homeScore" to homeScore.takeIf { it >= 0 },
            "awayScore" to awayScore.takeIf { it >= 0 },
            "favorite" to intent.getBooleanExtra(EXTRA_FAVORITE, false)
        )
    }

    private companion object {
        const val CHANNEL = "com.example.scoresapp/bridge"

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
    }
}
