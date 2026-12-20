package com.example.scoresapp.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.scoresapp.ScoresApplication
import com.example.scoresapp.agent.AgentEngine
import com.example.scoresapp.agent.AgentEvent
import com.example.scoresapp.agent.ChatTurn
import com.example.scoresapp.agent.LlmClient
import com.example.scoresapp.agent.LlmException
import com.example.scoresapp.agent.OfflinePlanner
import com.example.scoresapp.agent.OpenAiCompatibleClient
import com.example.scoresapp.agent.ToolCall
import com.example.scoresapp.agent.ToolRegistry
import com.example.scoresapp.data.local.AiSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AgentMessageRole { USER, ASSISTANT, TOOL, ERROR }

/** One line in the chat transcript. Tool lines show what the agent actually did. */
data class AgentMessage(
    val id: Long,
    val role: AgentMessageRole,
    val text: String,
    val toolOk: Boolean = true
)

/** A delete the model asked for, waiting for the user to allow or deny it. */
data class PendingDeletion(
    val id: Long,
    val description: String
)

data class AgentUiState(
    val messages: List<AgentMessage> = emptyList(),
    val running: Boolean = false,
    val status: String? = null,
    val pendingDeletion: PendingDeletion? = null,
    val settings: AiSettings = AiSettings(),
    val isAdmin: Boolean = false
)

/**
 * Drives the Assistant tab. It builds a fresh client for every request so changing the
 * settings (provider, model, key, offline switch) takes effect on the next message.
 */
class AgentViewModel(app: Application) : AndroidViewModel(app) {

    private val scoresApp = app as ScoresApplication
    private val repository = scoresApp.repository
    private val settingsStore = scoresApp.settings

    private val _state = MutableStateFlow(AgentUiState())
    val state: StateFlow<AgentUiState> = _state.asStateFlow()

    /** Asks the activity to open a match the model selected. */
    private val _openMatch = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val openMatch: SharedFlow<Int> = _openMatch.asSharedFlow()

    private var job: Job? = null
    private var nextMessageId = 1L
    private var nextDeletionId = 1L
    private var pendingConfirmation: CompletableDeferred<Boolean>? = null

    init {
        viewModelScope.launch {
            settingsStore.aiSettings.collect { settings ->
                _state.update { it.copy(settings = settings) }
            }
        }
        viewModelScope.launch {
            settingsStore.isAdmin.collect { admin ->
                _state.update { it.copy(isAdmin = admin) }
            }
        }
    }

    fun send(raw: String) {
        val text = raw.trim()
        if (text.isEmpty() || _state.value.running) return

        val history = _state.value.messages
            .filter { it.role == AgentMessageRole.USER || it.role == AgentMessageRole.ASSISTANT }
            .takeLast(20)
            .map {
                ChatTurn(
                    role = if (it.role == AgentMessageRole.USER) "user" else "assistant",
                    content = it.text
                )
            }

        append(AgentMessageRole.USER, text)
        _state.update { it.copy(running = true, status = "Thinking...") }

        job = viewModelScope.launch {
            try {
                val settings = settingsStore.aiSettings.first()
                val isAdmin = settingsStore.isAdmin.first()
                _state.update { it.copy(settings = settings, isAdmin = isAdmin) }
                val tools = ToolRegistry(
                    repository = repository,
                    settings = settingsStore,
                    onOpenMatch = { matchId -> _openMatch.tryEmit(matchId) },
                    isAdmin = { _state.value.isAdmin }
                )
                val engine = AgentEngine(
                    clientFor(settings, isAdmin),
                    tools,
                    confirm = ::askForDeletion
                )
                engine.run(history = history, userMessage = text, isAdmin = isAdmin, onEvent = ::onEvent)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                val message = if (error is LlmException) {
                    error.message ?: "The assistant could not reach the model."
                } else {
                    error.message ?: "The assistant failed."
                }
                append(AgentMessageRole.ERROR, message)
            } finally {
                pendingConfirmation?.complete(false)
                pendingConfirmation = null
                _state.update {
                    it.copy(running = false, status = null, pendingDeletion = null)
                }
            }
        }
    }

    fun stop() {
        if (job == null) return
        job?.cancel()
        job = null
        append(AgentMessageRole.ASSISTANT, "Stopped.")
    }

    fun confirmDeletion(allowed: Boolean) {
        val pending = pendingConfirmation ?: return
        pendingConfirmation = null
        _state.update { it.copy(pendingDeletion = null) }
        pending.complete(allowed)
    }

    fun saveSettings(settings: AiSettings) {
        viewModelScope.launch { settingsStore.setAiSettings(settings) }
    }

    fun clearChat() {
        job?.cancel()
        job = null
        _state.update {
            it.copy(
                messages = emptyList(),
                running = false,
                status = null,
                pendingDeletion = null
            )
        }
    }

    private fun clientFor(settings: AiSettings, isAdmin: Boolean): LlmClient =
        if (settings.useOffline) {
            OfflinePlanner(isAdmin = isAdmin)
        } else {
            OpenAiCompatibleClient(
                baseUrl = settings.baseUrl,
                model = settings.model,
                apiKey = settings.apiKey
            )
        }

    private fun onEvent(event: AgentEvent) {
        when (event) {
            is AgentEvent.ToolStarted -> _state.update {
                it.copy(status = "Using ${event.name.replace('_', ' ')}...")
            }

            is AgentEvent.ToolFinished -> {
                val prefix = if (event.ok) "OK" else "Error"
                append(
                    AgentMessage(
                        id = nextMessageId++,
                        role = AgentMessageRole.TOOL,
                        text = "$prefix: ${event.summary}",
                        toolOk = event.ok
                    )
                )
                _state.update { it.copy(status = "Thinking...") }
            }

            is AgentEvent.FinalAnswer -> {
                append(AgentMessageRole.ASSISTANT, event.text)
                _state.update { it.copy(status = null) }
            }
        }
    }

    private suspend fun askForDeletion(call: ToolCall): Boolean {
        val matchId = call.arguments.optInt("matchId", -1)
        val match = if (matchId >= 0) {
            runCatching { repository.matchOnce(matchId) }.getOrNull()
        } else {
            null
        }
        val description = match?.let { "${it.homeTeam.name} vs ${it.awayTeam.name}" }
            ?: if (matchId >= 0) "match #$matchId" else "this match"

        val deferred = CompletableDeferred<Boolean>()
        pendingConfirmation = deferred
        _state.update {
            it.copy(pendingDeletion = PendingDeletion(nextDeletionId++, description))
        }

        return try {
            deferred.await()
        } finally {
            if (pendingConfirmation === deferred) pendingConfirmation = null
            _state.update { it.copy(pendingDeletion = null) }
        }
    }

    private fun append(role: AgentMessageRole, text: String) {
        append(AgentMessage(id = nextMessageId++, role = role, text = text))
    }

    private fun append(message: AgentMessage) {
        _state.update { it.copy(messages = it.messages + message) }
    }
}
