package com.example.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ConversationPhase {
    IDLE,
    WAKE_WORD_DETECTED,
    LISTENING,
    TRANSCRIBING,
    UNDERSTANDING,
    EXECUTING,
    VERIFYING,
    WAITING_FOR_USER,
    SPEAKING,
    RECOVERING,
    ERROR,
}

sealed class PendingConversationTask(val createdAtMs: Long = System.currentTimeMillis()) {
    /** User said "YouTube එකෙන් සින්දුවක් Play කරන්න" with no song/artist yet. */
    class WaitingForYouTubeSong(createdAtMs: Long = System.currentTimeMillis()) :
        PendingConversationTask(createdAtMs)

    /** User gave an artist ("Arijit Singh ගේ සින්දුවක්") and ULTRON offered specific vs popular. */
    class WaitingForArtistSongChoice(
        val artist: String,
        createdAtMs: Long = System.currentTimeMillis(),
    ) : PendingConversationTask(createdAtMs)
}

/**
 * Stateful multi-turn conversation controller.
 * Maintains the unified conversation lifecycle, active app context, and pending follow-up
 * slots (with timeout & natural Sinhala/English cancellation) so ULTRON never forgets
 * the original task after asking a clarifying question.
 */
class ConversationStateManager(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val taskTimeoutMs: Long = DEFAULT_TASK_TIMEOUT_MS,
) {
    private val _phase = MutableStateFlow(ConversationPhase.IDLE)
    val phase: StateFlow<ConversationPhase> = _phase.asStateFlow()

    private val _pendingTask = MutableStateFlow<PendingConversationTask?>(null)
    val pendingTask: StateFlow<PendingConversationTask?> = _pendingTask.asStateFlow()

    private val _activeAppContext = MutableStateFlow("")
    val activeAppContext: StateFlow<String> = _activeAppContext.asStateFlow()

    fun transition(newPhase: ConversationPhase) {
        _phase.value = newPhase
        UltronRuntimeBus.conversationStateLabel.value = newPhase.name
    }

    fun setAppContext(app: String) {
        if (app.isNotBlank()) {
            _activeAppContext.value = app.trim().lowercase()
        }
    }

    fun setPendingTask(task: PendingConversationTask?) {
        _pendingTask.value = task
        if (task != null) {
            transition(ConversationPhase.WAITING_FOR_USER)
        }
    }

    fun clearPendingTask() {
        _pendingTask.value = null
    }

    fun currentPendingTaskOrNull(): PendingConversationTask? {
        val current = _pendingTask.value ?: return null
        if (clockMs() - current.createdAtMs > taskTimeoutMs) {
            _pendingTask.value = null
            return null
        }
        return current
    }

    /**
     * Resolves a user reply against an active follow-up task (if any).
     * Returns null when there is no active task or the user switched to a completely unrelated command.
     */
    fun resolveFollowUp(rawText: String): UltronToolCommand? {
        val task = currentPendingTaskOrNull() ?: return null
        val text = rawText.trim()
        val lower = text.lowercase()
        if (text.isEmpty()) return null

        // Natural cancellation always aborts the pending task cleanly
        val isCancel = listOf("නවත්තන්න", "නවත්වන්න", "අවලංගු", "එපා", "නෑ", "නැහැ", "cancel", "stop", "never mind")
            .any { lower == it || lower.startsWith("$it ") || lower.contains("ඒක නවත්ත") || lower.contains("මේක නවත්ත") }
        if (isCancel) {
            _pendingTask.value = null
            return UltronToolCommand(
                intent = "cancel_task",
                reply = "හරි, ඒක නවත්තුවා. වෙන මොනවහරි උදව්වක් ඕනෙද?",
                actionType = ToolActionType.CANCEL_TASK,
                offlineSource = true,
                actions = emptyList(),
            )
        }

        // Ignore unrelated explicit system commands (let local fast-path execute them instead)
        val unrelatedSystem = listOf("flashlight", "torch", "ෆ්ලෑෂ්", "ටෝච්", "bluetooth", "wifi", "battery", "බැටරි", "time", "වේලාව", "volume", "ශබ්ද", "settings")
        if (unrelatedSystem.any { lower.contains(it) }) {
            _pendingTask.value = null
            return null
        }

        return when (task) {
            is PendingConversationTask.WaitingForYouTubeSong -> {
                val cleaned = text
                    .replace(Regex("(?i)(youtube|යූටියුබ්|එකේ|එකෙන්|play|දාන්න|දෙන්න|හොයන්න|සින්දුවක්|සින්දුව|ගීතයක්|ගීතය|song|songs|music|ගේ|ගෙ)"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()

                // User asked for popular/any song without specifying a title or artist
                val wantsGenericPopular = cleaned.isEmpty() ||
                    listOf("ජනප්‍රිය", "හොඳ", "popular", "hit", "trending", "any", "ඕන එකක්", "එකක්").any {
                        cleaned.equals(it, ignoreCase = true)
                    }
                if (wantsGenericPopular) {
                    _pendingTask.value = null
                    val q = "trending Sinhala and Hindi hit songs"
                    return UltronToolCommand(
                        intent = "youtube_play",
                        reply = "හරි, YouTube හි ජනප්‍රිය සින්දු හොයනවා.",
                        actionType = ToolActionType.YOUTUBE_PLAY,
                        target = "YouTube",
                        query = q,
                        offlineSource = true,
                        actions = listOf(PlannedAction(ToolActionType.YOUTUBE_PLAY, target = "YouTube", query = q)),
                        contextApp = "youtube",
                    )
                }

                // If the user gave ONLY an artist name generically ("Arijit Singh ගේ සින්දුවක්"),
                // ask whether they want a specific song or a popular hit!
                val onlyArtistRequest = (lower.contains("ගේ") || lower.contains("ගෙ") || lower.contains("by ")) &&
                    (lower.contains("සින්දුවක්") || lower.contains("ගීතයක්") || lower.contains("a song")) &&
                    cleaned.split(" ").size <= 3

                if (onlyArtistRequest) {
                    setPendingTask(PendingConversationTask.WaitingForArtistSongChoice(artist = cleaned, createdAtMs = clockMs()))
                    return UltronToolCommand(
                        intent = "youtube_ask_specific_song",
                        reply = "ඔයා කැමති විශේෂ සින්දුවක් තියෙනවද? නැත්නම් $cleaned ගේ ජනප්‍රිය එකක් හොයන්නද?",
                        actionType = ToolActionType.CLARIFY,
                        target = "YouTube",
                        query = cleaned,
                        offlineSource = true,
                        needsClarification = true,
                        actions = emptyList(),
                        contextApp = "youtube",
                    )
                }

                // Otherwise the user gave a specific song title (or artist + song) — execute immediately!
                _pendingTask.value = null
                UltronToolCommand(
                    intent = "youtube_play",
                    reply = "හරි, YouTube හි '$cleaned' හොයනවා.",
                    actionType = ToolActionType.YOUTUBE_PLAY,
                    target = "YouTube",
                    query = cleaned,
                    offlineSource = true,
                    actions = listOf(PlannedAction(ToolActionType.YOUTUBE_PLAY, target = "YouTube", query = cleaned)),
                    contextApp = "youtube",
                )
            }

            is PendingConversationTask.WaitingForArtistSongChoice -> {
                _pendingTask.value = null
                val wantsPopular = listOf("ජනප්‍රිය", "පොපියුලර්", "popular", "hit", "trending", "ඕන එකක්", "එකක් දාන්න", "හොයන්න")
                    .any { lower.contains(it) }
                val finalQuery = if (wantsPopular) {
                    "${task.artist} popular songs"
                } else {
                    val cleaned = text
                        .replace(Regex("(?i)(play|දාන්න|දෙන්න|හොයන්න|සින්දුව|ගීතය|song|please|එක)"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    if (cleaned.contains(task.artist, ignoreCase = true)) cleaned
                    else "${task.artist} ${cleaned.ifBlank { "popular songs" }}"
                }
                UltronToolCommand(
                    intent = "youtube_play",
                    reply = "හරි, YouTube හි '$finalQuery' වාදනය කිරීමට සූදානම් කරනවා.",
                    actionType = ToolActionType.YOUTUBE_PLAY,
                    target = "YouTube",
                    query = finalQuery,
                    offlineSource = true,
                    actions = listOf(PlannedAction(ToolActionType.YOUTUBE_PLAY, target = "YouTube", query = finalQuery)),
                    contextApp = "youtube",
                )
            }
        }
    }

    companion object {
        const val DEFAULT_TASK_TIMEOUT_MS = 90_000L
    }
}
