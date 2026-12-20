package com.example.scoresapp.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.scoresapp.data.local.MatchWithTeams
import kotlinx.coroutines.flow.map

/** Wraps the stream value so "still loading" (null) differs from "match not found". */
private data class MatchState(val item: MatchWithTeams?)

/**
 * Detail screen for a single match. It is opened with an explicit [android.content.Intent]
 * from the list screen and reads the match id from the intent extras.
 */
class MatchDetailsActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MATCH_ID = "extra_match_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val matchId = intent.getIntExtra(EXTRA_MATCH_ID, -1)
        if (matchId == -1) {
            finish()
            return
        }

        setContent {
            val viewModel: MatchViewModel = viewModel()
            val darkMode by viewModel.darkMode.collectAsStateWithLifecycle()
            val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
            ScoresTheme(darkTheme = darkMode) {
                MatchDetailsScreen(
                    matchId = matchId,
                    isAdmin = isAdmin,
                    onBack = ::finish,
                    onDeleted = ::finish,
                    viewModel = viewModel
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MatchDetailsScreen(
    matchId: Int,
    isAdmin: Boolean,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    viewModel: MatchViewModel
) {
    // Build the flow once per match id. Creating it inline hands the collector a new Flow on
    // every recomposition, which restarts the subscription and flashes "Match not found".
    val matchFlow = remember(matchId) { viewModel.match(matchId).map { MatchState(it) } }
    val matchState by matchFlow.collectAsStateWithLifecycle(initialValue = null)
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Match details") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val state = matchState
            val item = state?.item
            if (state == null) {
                // Still waiting for the first value from the database.
            } else if (item == null) {
                Text(
                    text = "Match not found",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(24.dp)
                )
            } else {
                MatchDetailsContent(
                    item = item,
                    isAdmin = isAdmin,
                    onToggleFavorite = { viewModel.toggleFavorite(item.match) },
                    onSaveScore = { home, away -> viewModel.updateScore(item.match, home, away) },
                    onReschedule = { kickoff -> viewModel.reschedule(item.match, kickoff) },
                    onDelete = {
                        viewModel.deleteMatch(item.match)
                        onDeleted()
                    },
                    onOpenInFlutter = {
                        if (!FlutterBridge.openInFlutter(context, item)) {
                            Toast.makeText(
                                context,
                                "The Flutter app is not installed. Build flutter_scores first.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun MatchDetailsContent(
    item: MatchWithTeams,
    isAdmin: Boolean,
    onToggleFavorite: () -> Unit,
    onSaveScore: (Int, Int) -> Unit,
    onReschedule: (Long) -> Unit,
    onDelete: () -> Unit,
    onOpenInFlutter: () -> Unit
) {
    val match = item.match
    val started = match.kickoffTime <= System.currentTimeMillis()
    var showScore by remember { mutableStateOf(false) }
    var showReschedule by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = item.homeTeam.name,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = item.awayTeam.name,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = item.scoreLabel(),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = formatKickoff(match.kickoffTime),
            style = MaterialTheme.typography.bodyLarge
        )
        Text(
            text = when {
                item.isPlayed() -> "Finished"
                started -> "Awaiting result"
                else -> "Upcoming"
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        if (match.isFavorite) {
            Text(
                text = "Favorite",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        Button(
            onClick = onToggleFavorite,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = if (match.isFavorite) {
                    Icons.Filled.Favorite
                } else {
                    Icons.Filled.FavoriteBorder
                },
                contentDescription = null
            )
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    match.isFavorite && isAdmin -> "Remove from favourites"
                    match.isFavorite -> "Remove from my favourites"
                    isAdmin -> "Add to favourites"
                    else -> "Add to my favourites"
                }
            )
        }

        if (isAdmin) {
            // A score only makes sense once the match has kicked off.
            if (started) {
                OutlinedButton(
                    onClick = { showScore = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (item.isPlayed()) "Edit score" else "Set final score")
                }
            }

            OutlinedButton(
                onClick = { showReschedule = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reschedule")
            }
        }

        OutlinedButton(
            onClick = onOpenInFlutter,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Open in Flutter companion")
        }

        TextButton(
            onClick = { showDelete = true },
            colors = ButtonDefaults.textButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            )
        ) {
            Text(if (isAdmin) "Delete match" else "Remove from my list")
        }

        Text(
            text = "The Flutter app is a separate project in flutter_scores/. It receives this " +
                "match and can send new fixtures back to Scores.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }

    if (showScore) {
        ScoreDialog(
            item = item,
            onDismiss = { showScore = false },
            onSave = { home, away ->
                onSaveScore(home, away)
                showScore = false
            }
        )
    }

    if (showReschedule) {
        RescheduleDialog(
            item = item,
            onDismiss = { showReschedule = false },
            onSave = { kickoff ->
                onReschedule(kickoff)
                showReschedule = false
            }
        )
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text(if (isAdmin) "Delete match?" else "Remove from your list?") },
            text = {
                Text(
                    if (isAdmin) {
                        "Delete ${item.homeTeam.name} vs ${item.awayTeam.name}? " +
                            "This changes the shared scores and cannot be undone."
                    } else {
                        "Remove ${item.homeTeam.name} vs ${item.awayTeam.name} from your own list? " +
                            "The shared scores stay the same, and an admin can still see the match."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = onDelete) {
                    Text(if (isAdmin) "Delete" else "Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ScoreDialog(
    item: MatchWithTeams,
    onDismiss: () -> Unit,
    onSave: (Int, Int) -> Unit
) {
    var home by remember { mutableStateOf((item.match.homeScore ?: 0).toString()) }
    var away by remember { mutableStateOf((item.match.awayScore ?: 0).toString()) }
    val homeValue = home.toIntOrNull()
    val awayValue = away.toIntOrNull()
    val valid = homeValue != null && homeValue in 0..99 &&
        awayValue != null && awayValue in 0..99

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Match score") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${item.homeTeam.name} vs ${item.awayTeam.name}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = home,
                        onValueChange = { text ->
                            if (text.length <= 2 && text.all { it.isDigit() }) home = text
                        },
                        label = { Text("Home") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    Text(text = " - ", style = MaterialTheme.typography.headlineSmall)
                    OutlinedTextField(
                        value = away,
                        onValueChange = { text ->
                            if (text.length <= 2 && text.all { it.isDigit() }) away = text
                        },
                        label = { Text("Away") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { onSave(homeValue ?: 0, awayValue ?: 0) }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun RescheduleDialog(
    item: MatchWithTeams,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit
) {
    var kickoff by remember { mutableStateOf(item.match.kickoffTime) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reschedule match") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${item.homeTeam.name} vs ${item.awayTeam.name}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Current kickoff: ${formatKickoff(item.match.kickoffTime)}",
                    style = MaterialTheme.typography.bodySmall
                )
                KickoffField(kickoff = kickoff, onChange = { kickoff = it })
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(kickoff) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
