package com.example.scoresapp.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.scoresapp.data.local.MatchWithTeams
import com.example.scoresapp.data.local.TeamEntity
import java.util.Calendar
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    /** Filled when the Flutter companion app sends a fixture back to this app. */
    private val pendingImport = MutableStateFlow<ImportedMatch?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            // Only a fresh launch carries a handoff. After a rotation Android delivers the same
            // intent again, which would show (or add) a fixture that was already handled.
            readHandoff(intent)
        } else {
            restorePendingImport(savedInstanceState)
        }

        setContent {
            val viewModel: MatchViewModel = viewModel()
            val agentViewModel: AgentViewModel = viewModel()
            val darkMode by viewModel.darkMode.collectAsStateWithLifecycle()
            val imported by pendingImport.collectAsStateWithLifecycle()

            ScoresTheme(darkTheme = darkMode) {
                ScoresApp(
                    viewModel = viewModel,
                    agentViewModel = agentViewModel,
                    darkMode = darkMode,
                    imported = imported,
                    onImportHandled = { pendingImport.value = null }
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Keep a fixture that is still waiting for confirmation across a rotation.
        pendingImport.value?.let { item ->
            outState.putString(STATE_HOME, item.homeTeam)
            outState.putString(STATE_AWAY, item.awayTeam)
            outState.putLong(STATE_KICKOFF, item.kickoffTime)
            outState.putInt(STATE_HOME_SCORE, item.homeScore ?: -1)
            outState.putInt(STATE_AWAY_SCORE, item.awayScore ?: -1)
            outState.putBoolean(STATE_FAVORITE, item.favorite)
        }
    }

    private fun restorePendingImport(state: Bundle) {
        val home = state.getString(STATE_HOME) ?: return
        val away = state.getString(STATE_AWAY) ?: return
        pendingImport.value = ImportedMatch(
            homeTeam = home,
            awayTeam = away,
            kickoffTime = state.getLong(STATE_KICKOFF),
            homeScore = state.getInt(STATE_HOME_SCORE, -1).takeIf { it >= 0 },
            awayScore = state.getInt(STATE_AWAY_SCORE, -1).takeIf { it >= 0 },
            favorite = state.getBoolean(STATE_FAVORITE)
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readHandoff(intent)
    }

    private fun readHandoff(intent: Intent?) {
        FlutterBridge.readImportedMatch(intent)?.let { pendingImport.value = it }
    }

    private companion object {
        const val STATE_HOME = "pending_import_home"
        const val STATE_AWAY = "pending_import_away"
        const val STATE_KICKOFF = "pending_import_kickoff"
        const val STATE_HOME_SCORE = "pending_import_home_score"
        const val STATE_AWAY_SCORE = "pending_import_away_score"
        const val STATE_FAVORITE = "pending_import_favorite"
    }
}

private enum class ScoresTab { RESULTS, UPCOMING, ASSISTANT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScoresApp(
    viewModel: MatchViewModel,
    agentViewModel: AgentViewModel,
    darkMode: Boolean,
    imported: ImportedMatch?,
    onImportHandled: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableStateOf(ScoresTab.RESULTS) }
    var showAddMatch by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<MatchWithTeams?>(null) }
    var showAdminDialog by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current

    val favoritesOnly by viewModel.favoritesOnly.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val upcoming by viewModel.upcoming.collectAsStateWithLifecycle()
    val teams by viewModel.teams.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val adminPin by viewModel.adminPin.collectAsStateWithLifecycle()

    val matches = when (selectedTab) {
        ScoresTab.RESULTS -> results
        ScoresTab.UPCOMING -> upcoming
        ScoresTab.ASSISTANT -> emptyList()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Scores")
                        Text(
                            text = if (isAdmin) "Admin mode" else "Regular user mode",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (selectedTab != ScoresTab.ASSISTANT) {
                        IconToggleButton(
                            checked = favoritesOnly,
                            onCheckedChange = viewModel::setFavoritesOnly
                        ) {
                            Icon(
                                imageVector = if (favoritesOnly) {
                                    Icons.Filled.Favorite
                                } else {
                                    Icons.Filled.FavoriteBorder
                                },
                                contentDescription = "Show favorites only"
                            )
                        }
                        IconToggleButton(
                            checked = darkMode,
                            onCheckedChange = viewModel::setDarkMode
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DarkMode,
                                contentDescription = "Dark mode"
                            )
                        }
                    }
                    IconButton(onClick = { showAdminDialog = true }) {
                        Icon(
                            imageVector = if (isAdmin) Icons.Filled.LockOpen else Icons.Filled.Lock,
                            contentDescription = if (isAdmin) "Admin mode" else "Admin login"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (selectedTab != ScoresTab.ASSISTANT && isAdmin) {
                ExtendedFloatingActionButton(
                    onClick = { showAddMatch = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Add match") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!isAdmin && selectedTab != ScoresTab.ASSISTANT) {
                Text(
                    text = "Viewing as regular user. You can favourite matches and remove them from your own list. Scores and fixtures are managed by the admin.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            TabRow(selectedTabIndex = selectedTab.ordinal) {
                Tab(
                    selected = selectedTab == ScoresTab.RESULTS,
                    onClick = { selectedTab = ScoresTab.RESULTS },
                    text = { Text("Results") }
                )
                Tab(
                    selected = selectedTab == ScoresTab.UPCOMING,
                    onClick = { selectedTab = ScoresTab.UPCOMING },
                    text = { Text("Upcoming") }
                )
                Tab(
                    selected = selectedTab == ScoresTab.ASSISTANT,
                    onClick = { selectedTab = ScoresTab.ASSISTANT },
                    text = { Text("Assistant") }
                )
            }

            if (selectedTab == ScoresTab.ASSISTANT) {
                AgentScreen(viewModel = agentViewModel)
            } else if (matches.isEmpty()) {
                EmptyState(selectedTab)
            } else {
                MatchList(
                    matches = matches,
                    isAdmin = isAdmin,
                    onMatchClick = { matchId ->
                        context.startActivity(
                            Intent(context, MatchDetailsActivity::class.java)
                                .putExtra(MatchDetailsActivity.EXTRA_MATCH_ID, matchId)
                        )
                    },
                    onToggleFavorite = { item -> viewModel.toggleFavorite(item.match) },
                    onDelete = { item -> pendingDelete = item }
                )
            }
        }
    }

    if (showAddMatch && isAdmin) {
        AddMatchDialog(
            teams = teams,
            onDismiss = { showAddMatch = false },
            onAdd = { homeId, awayId, kickoff ->
                viewModel.addMatch(homeId, awayId, kickoff)
                showAddMatch = false
                selectedTab = if (kickoff >= System.currentTimeMillis()) {
                    ScoresTab.UPCOMING
                } else {
                    ScoresTab.RESULTS
                }
            }
        )
    }

    val deleting = pendingDelete
    if (deleting != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(if (isAdmin) "Delete match?" else "Remove from your list?") },
            text = {
                Text(
                    if (isAdmin) {
                        "Delete ${deleting.homeTeam.name} vs ${deleting.awayTeam.name}? " +
                            "This changes the shared scores and cannot be undone."
                    } else {
                        "Remove ${deleting.homeTeam.name} vs ${deleting.awayTeam.name} from your own list? " +
                            "The shared scores stay the same, and an admin can still see the match."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteMatch(deleting.match)
                        pendingDelete = null
                        if (!isAdmin) {
                            Toast.makeText(context, "Removed from your list", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text(if (isAdmin) "Delete" else "Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    // The import dialog hides while the admin dialog is open, then comes back with the
    // fixture still pending, so logging in does not lose it.
    if (imported != null && !showAdminDialog) {
        ImportMatchDialog(
            imported = imported,
            isAdmin = isAdmin,
            onAdminLogin = { showAdminDialog = true },
            onCancel = onImportHandled,
            onConfirm = {
                if (!isAdmin) {
                    Toast.makeText(context, "Admin login is required to add matches", Toast.LENGTH_SHORT).show()
                    return@ImportMatchDialog
                }
                viewModel.importMatch(imported)
                onImportHandled()
                selectedTab = if (imported.kickoffTime >= System.currentTimeMillis()) {
                    ScoresTab.UPCOMING
                } else {
                    ScoresTab.RESULTS
                }
                Toast.makeText(context, "Match added from Flutter", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showAdminDialog) {
        AdminDialog(
            isAdmin = isAdmin,
            onDismiss = { showAdminDialog = false },
            onLogin = { pin -> viewModel.loginAdmin(pin, adminPin) },
            onLogout = {
                viewModel.logoutAdmin()
                showAdminDialog = false
            },
            onChangePin = { newPin -> viewModel.changeAdminPin(newPin) }
        )
    }
}

/**
 * One column on phones, two on tablets (>= 600dp wide). The same cards are reused in both
 * layouts, so the screen adapts without duplicating UI code.
 */
@Composable
private fun MatchList(
    matches: List<MatchWithTeams>,
    isAdmin: Boolean,
    onMatchClick: (Int) -> Unit,
    onToggleFavorite: (MatchWithTeams) -> Unit,
    onDelete: (MatchWithTeams) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wideLayout = maxWidth >= 600.dp
        val contentPadding = PaddingValues(16.dp)
        val spacing = 12.dp

        if (wideLayout) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(spacing),
                verticalArrangement = Arrangement.spacedBy(spacing)
            ) {
                gridItems(matches, key = { it.match.id }) { item ->
                    MatchCard(
                        item = item,
                        isAdmin = isAdmin,
                        onClick = { onMatchClick(item.match.id) },
                        onToggleFavorite = { onToggleFavorite(item) },
                        onDelete = { onDelete(item) }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(spacing)
            ) {
                items(matches, key = { it.match.id }) { item ->
                    MatchCard(
                        item = item,
                        isAdmin = isAdmin,
                        onClick = { onMatchClick(item.match.id) },
                        onToggleFavorite = { onToggleFavorite(item) },
                        onDelete = { onDelete(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyState(tab: ScoresTab) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (tab == ScoresTab.RESULTS) {
                "No results yet"
            } else {
                "No upcoming matches"
            },
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
private fun MatchCard(
    item: MatchWithTeams,
    isAdmin: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDelete: () -> Unit
) {
    val match = item.match
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = item.homeTeam.name, style = MaterialTheme.typography.titleMedium)
                Text(text = item.awayTeam.name, style = MaterialTheme.typography.titleMedium)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = item.scoreLabel(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = formatKickoff(match.kickoffTime),
                    style = MaterialTheme.typography.labelSmall
                )
            }

            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (match.isFavorite) {
                        Icons.Filled.Favorite
                    } else {
                        Icons.Filled.FavoriteBorder
                    },
                    tint = if (match.isFavorite) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    contentDescription = "Toggle favorite"
                )
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = if (isAdmin) "Delete match" else "Remove from my list"
                )
            }
        }
    }
}

@Composable
private fun AddMatchDialog(
    teams: List<TeamEntity>,
    onDismiss: () -> Unit,
    onAdd: (homeId: Int, awayId: Int, kickoff: Long) -> Unit
) {
    val defaultKickoff = remember {
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    var homeId by remember { mutableStateOf(teams.firstOrNull()?.id ?: -1) }
    var awayId by remember { mutableStateOf(teams.getOrNull(1)?.id ?: -1) }
    var kickoff by remember { mutableStateOf(defaultKickoff) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add match") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (teams.size < 2) {
                    Text("At least two teams are needed before a match can be added.")
                } else {
                    TeamDropdown(
                        label = "Home team",
                        teams = teams,
                        selectedId = homeId,
                        onSelect = { homeId = it }
                    )
                    TeamDropdown(
                        label = "Away team",
                        teams = teams,
                        selectedId = awayId,
                        onSelect = { awayId = it }
                    )
                    KickoffField(kickoff = kickoff, onChange = { kickoff = it })
                    error?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = teams.size >= 2,
                onClick = {
                    if (homeId == awayId) {
                        error = "Choose two different teams."
                    } else {
                        onAdd(homeId, awayId, kickoff)
                    }
                }
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun TeamDropdown(
    label: String,
    teams: List<TeamEntity>,
    selectedId: Int,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = teams.firstOrNull { it.id == selectedId }

    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = selected?.name ?: label,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Start
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            teams.forEach { team ->
                DropdownMenuItem(
                    text = { Text(team.name) },
                    onClick = {
                        onSelect(team.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

/** Uses the platform date and time pickers, so no custom calendar UI is needed. */
@Composable
private fun ImportMatchDialog(
    imported: ImportedMatch,
    isAdmin: Boolean,
    onAdminLogin: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Match from Flutter") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "${imported.homeTeam} vs ${imported.awayTeam}",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = formatKickoff(imported.kickoffTime),
                    style = MaterialTheme.typography.bodyMedium
                )
                val home = imported.homeScore
                val away = imported.awayScore
                if (home != null && away != null) {
                    Text(
                        text = "Score: $home - $away",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (imported.favorite) {
                    Text(
                        text = "Marked as favourite in Flutter",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (isAdmin) {
                    Text(
                        text = "Add this fixture to your Scores database?",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Text(
                        text = "Admin login is required before a new match can be added.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Row {
                if (!isAdmin) {
                    TextButton(onClick = onAdminLogin) { Text("Admin login") }
                }
                TextButton(onClick = onConfirm, enabled = isAdmin) { Text("Add to Scores") }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    )
}

@Composable
private fun AdminDialog(
    isAdmin: Boolean,
    onDismiss: () -> Unit,
    onLogin: (String) -> Boolean,
    onLogout: () -> Unit,
    onChangePin: (String) -> Unit
) {
    var pin by rememberSaveable { mutableStateOf("") }
    var newPin by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isAdmin) "Admin mode" else "Admin login") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isAdmin) {
                    Text("You are logged in as admin. Only admin can add new matches.")
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) newPin = it },
                        label = { Text("New PIN (4-8 digits)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation()
                    )
                    if (message != null) {
                        Text(message!!, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text("Enter the admin PIN to manage matches. Default PIN is 1234.")
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pin = it },
                        label = { Text("PIN") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation()
                    )
                    if (message != null) {
                        Text(message!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            if (isAdmin) {
                Row {
                    TextButton(onClick = {
                        if (newPin.length in 4..8) {
                            onChangePin(newPin)
                            newPin = ""
                            message = "PIN updated."
                        } else {
                            message = "Use 4 to 8 digits."
                        }
                    }) { Text("Change PIN") }
                    TextButton(onClick = onLogout) { Text("Log out") }
                }
            } else {
                TextButton(onClick = {
                    val ok = onLogin(pin)
                    if (ok) onDismiss() else message = "Wrong PIN."
                }) { Text("Login") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
