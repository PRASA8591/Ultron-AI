package com.example.ui

import android.content.Context
import android.media.AudioManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiConversationTurn
import com.example.ai.OfflineCommandProcessor
import com.example.ai.UltronAiEngine
import com.example.background.UltronForegroundService
import com.example.communication.CommunicationManager
import com.example.core.AvailableVoiceInfo
import com.example.core.CompatibilityManager
import com.example.core.ContactMatch
import com.example.core.ConversationMessage
import com.example.core.ConversationPhase
import com.example.core.ConversationStateManager
import com.example.core.CustomCommand
import com.example.core.DeviceCompatibilityReport
import com.example.core.LocalPrefs
import com.example.core.MemoryCategory
import com.example.core.MessageRole
import com.example.core.OrbState
import com.example.core.PendingConfirmation
import com.example.core.PendingConversationTask
import com.example.core.PerformanceTracker
import com.example.core.PreferredLanguage
import com.example.core.ResponseStyle
import com.example.core.TaskExecutionEngine
import com.example.core.TaskExecutionRecord
import com.example.core.TaskState
import com.example.core.ToolActionType
import com.example.core.UiStreamState
import com.example.core.UltronCommandManager
import com.example.core.UltronMemory
import com.example.core.UltronRuntimeBus
import com.example.core.UltronToolCommand
import com.example.core.UltronVoiceProfile
import com.example.core.UserProfile
import com.example.core.VerificationStatus
import com.example.core.VoiceAvailabilityState
import com.example.core.VoiceDiagnosticsSnapshot
import com.example.core.VoiceProviderMode
import com.example.firebase.UltronRepository
import com.example.overlay.FloatingOrbService
import com.example.permissions.PermissionManager
import com.example.permissions.UltronPermissionStatus
import com.example.phonecontrol.PhoneControlManager
import com.example.phonecontrol.SupportedAppSpec
import com.example.settings.UltronPreferencesDataStore
import com.example.voice.SpeechNormalizer
import com.example.voice.UltronVoiceSystem
import com.example.voice.VoiceEngineStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AssistantBanner(
    val messageSi: String,
    val isError: Boolean = false,
)

class UltronViewModel(
    private val appContext: Context,
    private val userId: String,
    private val repository: UltronRepository,
    private val voiceSystem: UltronVoiceSystem.VoiceBundle,
    private val aiEngine: UltronAiEngine,
    private val offlineProcessor: OfflineCommandProcessor,
    private val phoneControl: PhoneControlManager,
    private val communication: CommunicationManager,
    private val commandManager: UltronCommandManager,
    val permissionManager: PermissionManager,
    private val compatibilityManager: CompatibilityManager,
) : ViewModel() {

    private val prefsStore: UltronPreferencesDataStore = voiceSystem.prefsStore
    private val globalVoice = voiceSystem.globalVoice
    private val recognition = voiceSystem.recognition
    private val audioSession = voiceSystem.audioSession
    private val speechNormalizer = SpeechNormalizer()
    private val conversationState = ConversationStateManager()

    private val taskEngine = TaskExecutionEngine(
        stepExecutor = { step -> commandManager.executePlannedStep(step) },
        onProgressSi = { progress ->
            UltronRuntimeBus.lastStatusText.value = progress
        },
    )

    private var activeAiJob: Job? = null
    private var lastSubmittedText: String = ""
    private var lastSubmittedAtMs: Long = 0L

    val localPrefs: StateFlow<LocalPrefs> = prefsStore.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LocalPrefs())

    val isOnlineNetwork: StateFlow<Boolean> = compatibilityManager.observeConnectivity()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), compatibilityManager.isOnlineNow())

    val effectiveAiOnline: StateFlow<Boolean> = combine(isOnlineNetwork, localPrefs) { online, prefs ->
        online && !prefs.offlineModeForced
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), compatibilityManager.isOnlineNow())

    val conversationsState: StateFlow<UiStreamState<List<ConversationMessage>>> = repository.observeConversations()
        .map<List<ConversationMessage>, UiStreamState<List<ConversationMessage>>> { UiStreamState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(UiStreamState.Error(fsError?.message ?: "සංවාද ඉතිහාසය ලබාගැනීමට නොහැකි වුණා."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiStreamState.Loading)

    val memoriesState: StateFlow<UiStreamState<List<UltronMemory>>> = repository.observeMemories()
        .map<List<UltronMemory>, UiStreamState<List<UltronMemory>>> { UiStreamState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(UiStreamState.Error(fsError?.message ?: "මතකයන් ලබාගැනීමට නොහැකි වුණා."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiStreamState.Loading)

    val commandsState: StateFlow<UiStreamState<List<CustomCommand>>> = repository.observeCommands()
        .map<List<CustomCommand>, UiStreamState<List<CustomCommand>>> { UiStreamState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(UiStreamState.Error(fsError?.message ?: "Custom විධාන ලබාගැනීමට නොහැකි වුණා."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiStreamState.Loading)

    val profileState: StateFlow<UiStreamState<UserProfile?>> = repository.observeProfile()
        .map<UserProfile?, UiStreamState<UserProfile?>> { UiStreamState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            emit(UiStreamState.Error(fsError?.message ?: "පැතිකඩ ලබාගැනීමට නොහැකි වුණා."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiStreamState.Loading)

    val voiceEngineStatus: StateFlow<VoiceEngineStatus> = globalVoice.engineStatus
    val availableVoices: StateFlow<List<AvailableVoiceInfo>> = globalVoice.availableVoices
    val activeVoiceLabel: StateFlow<String> = globalVoice.activeVoiceLabel
    val neuralAvailability: StateFlow<Map<UltronVoiceProfile, VoiceAvailabilityState>> =
        globalVoice.neuralAvailability
    val previewPlayingProfile: StateFlow<UltronVoiceProfile?> = globalVoice.previewPlayingProfile
    val usingFallbackNotice: StateFlow<String?> = globalVoice.usingFallbackNotice
    val activeProviderDetail: StateFlow<String> = globalVoice.activeProviderDetail
    val voiceFailureAlert: StateFlow<String?> = globalVoice.voiceFailureAlert
    val conversationPhase: StateFlow<ConversationPhase> = conversationState.phase
    val isListening: StateFlow<Boolean> = recognition.isListening
    val isRecovering: StateFlow<Boolean> = recognition.isRecovering
    val isSpeaking: StateFlow<Boolean> = globalVoice.isSpeaking
    val partialTranscript: StateFlow<String> = recognition.partialText
    val audioLevel: StateFlow<Float> = recognition.rmsLevel

    val activeTask: StateFlow<TaskExecutionRecord?> = taskEngine.activeRecord
    val taskHistory: StateFlow<List<TaskExecutionRecord>> = taskEngine.history
    val supportedApps: List<SupportedAppSpec> = phoneControl.appRegistry.supportedApps

    val serviceRunning: StateFlow<Boolean> = UltronRuntimeBus.serviceRunning
    val servicePaused: StateFlow<Boolean> = UltronRuntimeBus.servicePaused
    val overlayRunning: StateFlow<Boolean> = UltronRuntimeBus.overlayRunning

    private val _orbState = MutableStateFlow(OrbState.IDLE)
    val orbState: StateFlow<OrbState> = _orbState.asStateFlow()

    private val _assistantReply = MutableStateFlow("ආයුබෝවන්! මම ULTRON. ඔබට අද කොහොමද උදව් කරන්න පුළුවන්?")
    val assistantReply: StateFlow<String> = _assistantReply.asStateFlow()

    private val _lastUserPrompt = MutableStateFlow("")
    val lastUserPrompt: StateFlow<String> = _lastUserPrompt.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingConfirmation?> = _pendingConfirmation.asStateFlow()

    private val _activeAppContext = MutableStateFlow("")
    val activeAppContext: StateFlow<String> = _activeAppContext.asStateFlow()

    private val _lastConfidenceNote = MutableStateFlow("")
    val lastConfidenceNote: StateFlow<String> = _lastConfidenceNote.asStateFlow()

    private val _torchOn = MutableStateFlow(phoneControl.isTorchOn())
    val torchOn: StateFlow<Boolean> = _torchOn.asStateFlow()

    private val _banner = MutableStateFlow<AssistantBanner?>(null)
    val banner: StateFlow<AssistantBanner?> = _banner.asStateFlow()

    private val _openVoiceCenterEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val openVoiceCenterEvent: SharedFlow<Unit> = _openVoiceCenterEvent.asSharedFlow()

    private val _permissions = MutableStateFlow(permissionManager.getAllStatuses())
    val permissions: StateFlow<List<UltronPermissionStatus>> = _permissions.asStateFlow()

    val compatibilityReport: DeviceCompatibilityReport = compatibilityManager.buildReport()

    private val sessionTurns = mutableListOf<AiConversationTurn>()

    init {
        viewModelScope.launch {
            val user = Firebase.auth.currentUser
            if (user != null && user.uid == userId) {
                val p = localPrefs.value
                repository.ensureUserProfile(
                    displayName = user.displayName ?: user.email?.substringBefore('@') ?: "ULTRON User",
                    photoUrl = user.photoUrl?.toString(),
                    language = p.preferredLanguage,
                    style = p.responseStyle,
                    wakeWordPhrase = p.wakeWordPhrase,
                )
            }
        }
        viewModelScope.launch {
            globalVoice.isSpeaking.collect { speaking ->
                if (speaking) {
                    conversationState.transition(ConversationPhase.SPEAKING)
                    setOrbState(OrbState.SPEAKING, "කතා කරමින් පවතී...")
                } else if (_orbState.value == OrbState.SPEAKING) {
                    val hasPending = conversationState.currentPendingTaskOrNull() != null
                    conversationState.transition(
                        if (hasPending) ConversationPhase.WAITING_FOR_USER else ConversationPhase.IDLE
                    )
                    setOrbState(OrbState.IDLE, if (hasPending) "ඔබගේ පිළිතුර බලාපොරොත්තුවෙන්..." else "සූදානම්")
                }
            }
        }
        viewModelScope.launch {
            globalVoice.voiceFailureAlert.collect { alert ->
                if (!alert.isNullOrBlank()) {
                    showBanner(alert, isError = true)
                }
            }
        }
        viewModelScope.launch {
            recognition.isRecovering.collect { recovering ->
                if (recovering) {
                    conversationState.transition(ConversationPhase.RECOVERING)
                    setOrbState(OrbState.RECOVERING, "හඬ සේවාව නැවත සම්බන්ධ කරමින්...")
                } else if (_orbState.value == OrbState.RECOVERING && !recognition.isListening.value) {
                    conversationState.transition(ConversationPhase.IDLE)
                    setOrbState(OrbState.IDLE, "සූදානම්")
                }
            }
        }
        viewModelScope.launch {
            recognition.rmsLevel.collect { lvl ->
                UltronRuntimeBus.audioLevel.value = lvl
            }
        }
        viewModelScope.launch {
            UltronRuntimeBus.cancelTaskTrigger.collect {
                cancelActiveTask()
            }
        }
        viewModelScope.launch {
            UltronRuntimeBus.openVoiceCenterTrigger.collect {
                _openVoiceCenterEvent.tryEmit(Unit)
            }
        }
    }

    private fun setOrbState(state: OrbState, statusSi: String) {
        _orbState.value = state
        UltronRuntimeBus.orbState.value = state
        UltronRuntimeBus.lastStatusText.value = statusSi
    }

    private fun setAssistantReplyText(text: String) {
        _assistantReply.value = text
        UltronRuntimeBus.lastPreviewText.value = text
    }

    fun refreshPermissions() {
        _permissions.value = permissionManager.getAllStatuses()
    }

    fun clearBanner() {
        _banner.value = null
    }

    private fun showBanner(msg: String, isError: Boolean = false) {
        _banner.value = AssistantBanner(msg, isError)
    }

    fun buildDiagnostics(): VoiceDiagnosticsSnapshot = globalVoice.buildDiagnostics()

    fun startVoiceListening() {
        refreshPermissions()
        val hasMic = permissionManager.isGranted(android.Manifest.permission.RECORD_AUDIO)
        if (!hasMic) {
            setOrbState(OrbState.ERROR, "මයික්‍රොෆෝන අවසරය අවශ්‍යයි.")
            showBanner("හඬ විධාන සඳහා මයික්‍රොෆෝන අවසරය (Microphone) ලබා දෙන්න.", isError = true)
            return
        }
        // Always stop TTS before acquiring the mic to avoid self-recognition
        globalVoice.stopSpeaking()
        if (localPrefs.value.wakeWordSoundEnabled) {
            audioSession.playActivationChime()
        }
        _lastConfidenceNote.value = ""
        conversationState.transition(ConversationPhase.LISTENING)
        setOrbState(OrbState.LISTENING, "සවන් දෙනවා...")
        recognition.startListening(
            onCandidate = { candidate ->
                conversationState.transition(ConversationPhase.TRANSCRIBING)
                val confNote = if (candidate.confidence >= 0f) {
                    "හඳුනාගැනීමේ විශ්වාසය: ${(candidate.confidence * 100).toInt()}% (${candidate.usedLocale})"
                } else {
                    "භාෂාව: ${candidate.usedLocale}"
                }
                _lastConfidenceNote.value = confNote

                if (candidate.lowConfidenceWarning && candidate.clarificationSi != null) {
                    _lastUserPrompt.value = candidate.normalizedText
                    setAssistantReplyText(candidate.clarificationSi)
                    conversationState.transition(ConversationPhase.WAITING_FOR_USER)
                    setOrbState(OrbState.IDLE, "නැවත කියන්න")
                    globalVoice.speak(candidate.clarificationSi)
                    showBanner(candidate.clarificationSi, isError = true)
                    return@startListening
                }
                submitCommand(candidate.normalizedText, autoSpeak = true)
            },
            onErrorSi = { err ->
                conversationState.transition(ConversationPhase.ERROR)
                setOrbState(OrbState.ERROR, err)
                showBanner(err, isError = true)
            }
        )
    }

    fun stopListeningOrSpeaking() {
        recognition.cancel()
        globalVoice.stopSpeaking()
        if (_orbState.value == OrbState.EXECUTING) {
            cancelActiveTask()
        } else {
            activeAiJob?.cancel()
            activeAiJob = null
            conversationState.transition(ConversationPhase.IDLE)
            setOrbState(OrbState.IDLE, "සූදානම්")
        }
    }

    fun stopPreviewPlayback() {
        globalVoice.stopSpeaking()
    }

    fun cancelActiveTask() {
        activeAiJob?.cancel()
        activeAiJob = null
        taskEngine.requestCancel()
        conversationState.clearPendingTask()
        _pendingConfirmation.value = null
        val msg = "හරි, දැනට ක්‍රියාත්මක වන කාර්යය නවත්තුවා."
        setAssistantReplyText(msg)
        conversationState.transition(ConversationPhase.IDLE)
        setOrbState(OrbState.IDLE, "අවලංගු කළා")
        globalVoice.speak(msg)
        showBanner(msg)
    }

    fun speakText(text: String) {
        globalVoice.speak(text)
    }

    fun previewVoiceProfile(profile: UltronVoiceProfile, languageCode: String = "si-LK") {
        globalVoice.previewVoiceProfile(profile, languageCode)
    }

    fun submitCommand(rawInput: String, autoSpeak: Boolean = true) {
        val text = rawInput.trim()
        if (text.isEmpty()) return

        // Debounce duplicate identical submissions within 600ms
        val now = System.currentTimeMillis()
        if (text.equals(lastSubmittedText, ignoreCase = true) && now - lastSubmittedAtMs < 600L) {
            return
        }
        lastSubmittedText = text
        lastSubmittedAtMs = now

        // Cancel any outdated in-flight AI request so ULTRON stays responsive
        activeAiJob?.cancel()
        activeAiJob = null

        val lower = text.lowercase().trimEnd('.', '!', '?', ',')
        val wakeNorm = localPrefs.value.wakeWordPhrase.trim().lowercase()

        // Two-stage wake word guard: never send a lone wake phrase to Gemini
        val isPureWakePhrase = lower == wakeNorm ||
            lower == "hey ultron" ||
            lower == "ok ultron" ||
            lower == "ultron" ||
            lower == "හේ අල්ට්‍රොන්" ||
            lower == "අල්ට්‍රොන්"
        if (isPureWakePhrase) {
            conversationState.transition(ConversationPhase.WAKE_WORD_DETECTED)
            val greeting = when (localPrefs.value.preferredLanguage) {
                PreferredLanguage.ENGLISH -> "At your service. How may I assist you?"
                else -> "මම සූදානම්. ඔබට මගෙන් මොනවද අවශ්‍ය?"
            }
            setAssistantReplyText(greeting)
            setOrbState(OrbState.IDLE, "මම සූදානම්.")
            if (autoSpeak) globalVoice.speak(greeting) else conversationState.transition(ConversationPhase.IDLE)
            return
        }

        _lastUserPrompt.value = text
        _pendingConfirmation.value = null

        // Immediate cancel interception (only if an active task/pending confirmation/follow-up exists)
        if (speechNormalizer.isCancelCommand(text) && !lower.contains("flash") && !lower.contains("torch") && !lower.contains("ෆ්ලෑෂ්")) {
            val hasActive = taskEngine.activeRecord.value?.overallState == TaskState.RUNNING ||
                conversationState.currentPendingTaskOrNull() != null
            if (hasActive) {
                cancelActiveTask()
                return
            }
        }

        // Immediate language switch
        if (lower.contains("සිංහලෙන් කතා") || lower.contains("speak sinhala") || lower.contains("switch to sinhala")) {
            updateLanguage(PreferredLanguage.SINHALA)
            val msg = "හරි, මම දැන් සිංහලෙන් කතා කරනවා."
            setAssistantReplyText(msg)
            conversationState.transition(ConversationPhase.IDLE)
            setOrbState(OrbState.IDLE, "සිංහල සක්‍රීයයි")
            if (autoSpeak) globalVoice.speak(msg)
            return
        }
        if (lower.contains("speak english") || lower.contains("english වලින් කතා") || lower.contains("switch to english")) {
            updateLanguage(PreferredLanguage.ENGLISH)
            val msg = "Alright, switching to English voice and responses."
            setAssistantReplyText(msg)
            conversationState.transition(ConversationPhase.IDLE)
            setOrbState(OrbState.IDLE, "English active")
            if (autoSpeak) globalVoice.speak(msg)
            return
        }

        conversationState.transition(ConversationPhase.UNDERSTANDING)
        setOrbState(OrbState.THINKING, "තේරුම් ගනිමින්...")

        val currentPrefs = localPrefs.value
        val activeMemories = if (currentPrefs.memoryEnabled) {
            (memoriesState.value as? UiStreamState.Success)?.data.orEmpty()
        } else emptyList()
        val customCommands = (commandsState.value as? UiStreamState.Success)?.data.orEmpty()

        // Fire-and-forget Firestore history write so it NEVER adds latency to command execution or AI
        if (currentPrefs.saveHistory) {
            val isOffline = !effectiveAiOnline.value
            viewModelScope.launch {
                repository.addConversationMessage(
                    role = MessageRole.USER,
                    text = text,
                    actionType = ToolActionType.NONE,
                    offlineSource = isOffline,
                )
            }
        }

        // Step 1: Multi-turn follow-up resolution (e.g., YouTube song / artist choice / cancel)
        val followUpCmd = conversationState.resolveFollowUp(text)
        if (followUpCmd != null) {
            activeAiJob = viewModelScope.launch {
                PerformanceTracker.recordLocalExecution(0L)
                handleResolvedCommand(text, followUpCmd, autoSpeak, currentPrefs.saveHistory)
            }
            return
        }

        // Step 2: Engine A – Fast Local Command Engine ALWAYS runs first (online OR offline!)
        val localStartMs = System.currentTimeMillis()
        val localCmd = offlineProcessor.process(text, customCommands, _activeAppContext.value)
        if (localCmd != null) {
            val localMs = System.currentTimeMillis() - localStartMs
            PerformanceTracker.recordLocalExecution(localMs)
            activeAiJob = viewModelScope.launch {
                if (localCmd.intent == "YOUTUBE_ASK_SONG") {
                    conversationState.setPendingTask(PendingConversationTask.WaitingForYouTubeSong())
                }
                handleResolvedCommand(text, localCmd, autoSpeak, currentPrefs.saveHistory)
            }
            return
        }

        // Step 3: If offline and Engine A had no match, respond honestly with supported local commands
        if (!effectiveAiOnline.value) {
            val offlineMsg = "දැනට Offline ආකාරයයි. Apps විවෘත කිරීම, YouTube/Maps සෙවීම, ෆ්ලෑෂ්ලයිට්, ශබ්දය, බැටරි, උපාංග තොරතුරු සහ වේලාව වැනි මූලික විධාන ක්‍රියාත්මක කළ හැක."
            setAssistantReplyText(offlineMsg)
            conversationState.transition(ConversationPhase.ERROR)
            setOrbState(OrbState.ERROR, offlineMsg)
            if (autoSpeak) globalVoice.speak(offlineMsg)
            if (currentPrefs.saveHistory) {
                viewModelScope.launch {
                    repository.addConversationMessage(
                        role = MessageRole.ASSISTANT,
                        text = offlineMsg,
                        actionType = ToolActionType.NONE,
                        offlineSource = true,
                    )
                }
            }
            return
        }

        // Step 4: Engine B – Fast Gemini Streaming (gemini-3.5-flash-lite -> gemini-4-hydrogen fallback)
        activeAiJob = viewModelScope.launch {
            val aiResult = aiEngine.processCommand(
                userText = text,
                history = sessionTurns,
                language = currentPrefs.preferredLanguage,
                style = currentPrefs.responseStyle,
                memories = activeMemories,
                customCommands = customCommands,
                activeAppContext = _activeAppContext.value,
                onPartialReply = { partial ->
                    setAssistantReplyText(partial)
                },
            )

            aiResult.fold(
                onSuccess = { toolCmd ->
                    sessionTurns.add(AiConversationTurn(isUser = true, text = text))
                    sessionTurns.add(AiConversationTurn(isUser = false, text = toolCmd.reply))
                    if (sessionTurns.size > 16) {
                        sessionTurns.removeAt(0)
                        sessionTurns.removeAt(0)
                    }
                    handleResolvedCommand(text, toolCmd, autoSpeak, currentPrefs.saveHistory)
                },
                onFailure = { error ->
                    val errMsg = error.message ?: "AI සේවාවට සම්බන්ධ වීමට නොහැකි වුණා."
                    setAssistantReplyText(errMsg)
                    conversationState.transition(ConversationPhase.ERROR)
                    setOrbState(OrbState.ERROR, errMsg)
                    if (autoSpeak) globalVoice.speak(errMsg)
                    showBanner(errMsg, isError = true)
                }
            )
        }
    }

    private suspend fun handleResolvedCommand(
        commandText: String,
        toolCmd: UltronToolCommand,
        autoSpeak: Boolean,
        saveHistory: Boolean,
    ) {
        if (toolCmd.contextApp.isNotBlank()) {
            _activeAppContext.value = toolCmd.contextApp
            conversationState.setAppContext(toolCmd.contextApp)
        } else if (toolCmd.actionType == ToolActionType.OPEN_APP && toolCmd.target.isNotBlank()) {
            _activeAppContext.value = toolCmd.target.lowercase()
            conversationState.setAppContext(toolCmd.target)
        }

        if (toolCmd.actionType == ToolActionType.CANCEL_TASK) {
            cancelActiveTask()
            return
        }

        if (toolCmd.actionType == ToolActionType.OPEN_VOICE_SETTINGS) {
            setAssistantReplyText(toolCmd.reply)
            conversationState.transition(ConversationPhase.IDLE)
            setOrbState(OrbState.IDLE, "Voice Selection Center")
            if (autoSpeak) globalVoice.speak(toolCmd.reply)
            _openVoiceCenterEvent.tryEmit(Unit)
            return
        }

        if (toolCmd.needsClarification || toolCmd.actionType == ToolActionType.CLARIFY) {
            setAssistantReplyText(toolCmd.reply)
            conversationState.transition(ConversationPhase.WAITING_FOR_USER)
            setOrbState(OrbState.IDLE, "ඔබගේ පිළිතුර බලාපොරොත්තුවෙන්...")
            if (autoSpeak) globalVoice.speak(toolCmd.reply)
            if (saveHistory) {
                viewModelScope.launch {
                    repository.addConversationMessage(
                        role = MessageRole.ASSISTANT,
                        text = toolCmd.reply,
                        actionType = ToolActionType.CLARIFY,
                        actionSummary = toolCmd.intent,
                        offlineSource = toolCmd.offlineSource,
                    )
                }
            }
            return
        }

        val pending = commandManager.buildPendingConfirmationIfNeeded(toolCmd)
        if (pending != null) {
            _pendingConfirmation.value = pending
            setAssistantReplyText(pending.descriptionSi)
            conversationState.transition(ConversationPhase.WAITING_FOR_USER)
            setOrbState(OrbState.IDLE, "තහවුරු කිරීම අවශ්‍යයි")
            if (autoSpeak) globalVoice.speak(toolCmd.reply)
            if (saveHistory) {
                viewModelScope.launch {
                    repository.addConversationMessage(
                        role = MessageRole.ASSISTANT,
                        text = pending.descriptionSi,
                        actionType = toolCmd.actionType,
                        actionSummary = "Pending confirmation",
                        offlineSource = toolCmd.offlineSource,
                    )
                }
            }
            return
        }

        if (toolCmd.actionType == ToolActionType.REMEMBER_FACT) {
            if (localPrefs.value.memoryEnabled && toolCmd.target.isNotBlank() && toolCmd.message.isNotBlank()) {
                viewModelScope.launch {
                    repository.addMemory(toolCmd.target, toolCmd.message, MemoryCategory.PREFERENCE)
                }
            }
        }

        val steps = toolCmd.effectiveActions()
        if (steps.isEmpty()) {
            setAssistantReplyText(toolCmd.reply)
            conversationState.transition(ConversationPhase.IDLE)
            setOrbState(OrbState.IDLE, "සූදානම්")
            if (autoSpeak) globalVoice.speak(toolCmd.reply)
            if (saveHistory) {
                viewModelScope.launch {
                    repository.addConversationMessage(
                        role = MessageRole.ASSISTANT,
                        text = toolCmd.reply,
                        actionType = toolCmd.actionType,
                        offlineSource = toolCmd.offlineSource,
                    )
                }
            }
            return
        }

        // Engine C – Verified Action Execution
        conversationState.transition(ConversationPhase.EXECUTING)
        setOrbState(OrbState.EXECUTING, "ක්‍රියාත්මක වෙමින්...")
        val record = taskEngine.executePlan(commandText = commandText, plan = toolCmd)

        conversationState.transition(ConversationPhase.VERIFYING)
        if (steps.any {
                it.type == ToolActionType.TORCH_ON ||
                    it.type == ToolActionType.TORCH_OFF ||
                    it.type == ToolActionType.TORCH_TOGGLE
            }
        ) {
            _torchOn.value = phoneControl.isTorchOn()
        }

        val lastVerify = record.steps.lastOrNull()?.verification
        val onlyLaunchedApp = lastVerify == VerificationStatus.APPLICATION_LAUNCHED
        val finalText = when {
            record.overallState == TaskState.CANCELLED -> record.summarySi
            record.overallState == TaskState.FAILED -> record.summarySi
            onlyLaunchedApp -> "${record.summarySi} (${VerificationStatus.APPLICATION_LAUNCHED.labelSi})"
            steps.any {
                it.type == ToolActionType.BATTERY_INFO ||
                    it.type == ToolActionType.DATE_TIME ||
                    it.type == ToolActionType.DEVICE_INFO
            } -> record.summarySi
            else -> record.summarySi.ifBlank { toolCmd.reply }
        }

        setAssistantReplyText(finalText)
        if (record.overallState == TaskState.FAILED) {
            conversationState.transition(ConversationPhase.ERROR)
            setOrbState(OrbState.ERROR, finalText)
            showBanner(finalText, isError = true)
        } else {
            conversationState.transition(ConversationPhase.IDLE)
            setOrbState(OrbState.IDLE, finalText)
        }
        if (autoSpeak) globalVoice.speak(finalText)

        if (saveHistory) {
            val verifyLabel = lastVerify?.labelSi ?: record.overallState.labelSi
            viewModelScope.launch {
                repository.addConversationMessage(
                    role = MessageRole.ASSISTANT,
                    text = finalText,
                    actionType = toolCmd.actionType,
                    actionSummary = "${record.steps.size} step(s) • $verifyLabel",
                    offlineSource = toolCmd.offlineSource,
                )
            }
        }
    }

    fun selectDisambiguatedContact(contact: ContactMatch) {
        val current = _pendingConfirmation.value ?: return
        val updatedNote = when (current.command.actionType) {
            ToolActionType.CALL_CONTACT -> "${contact.name} (${contact.phoneNumber}) වෙත ඇමතුමක් ගන්නද?"
            ToolActionType.WHATSAPP_MESSAGE ->
                "${contact.name} වෙත WhatsApp පණිවිඩය සූදානම් කරන්නද?\n\"${current.command.message}\""
            ToolActionType.SMS_MESSAGE ->
                "${contact.name} වෙත SMS පණිවිඩය සූදානම් කරන්නද?\n\"${current.command.message}\""
            else -> current.descriptionSi
        }
        _pendingConfirmation.value = current.copy(
            resolvedName = contact.name,
            resolvedPhone = contact.phoneNumber,
            descriptionSi = updatedNote,
            disambiguationOptions = emptyList(),
        )
    }

    fun confirmPendingAction() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        setOrbState(OrbState.EXECUTING, "තහවුරු කළ ක්‍රියාව අරඹමින්...")
        val result = commandManager.executeConfirmed(pending)
        val statusMsg = "${result.messageSi}\n[${result.verification.labelSi}]"
        setAssistantReplyText(result.messageSi)
        setOrbState(if (result.success) OrbState.IDLE else OrbState.ERROR, result.verification.labelSi)
        globalVoice.speak(result.messageSi)
        showBanner(statusMsg, isError = !result.success)
    }

    fun cancelPendingAction() {
        _pendingConfirmation.value = null
        val msg = "හරි, එම ක්‍රියාව අවලංගු කළා."
        setAssistantReplyText(msg)
        setOrbState(OrbState.IDLE, "සූදානම්")
        globalVoice.speak(msg)
    }

    // Quick Dashboard Actions
    fun toggleTorch() {
        val next = !phoneControl.isTorchOn()
        val result = phoneControl.setTorch(next)
        _torchOn.value = phoneControl.isTorchOn()
        showBanner(result.messageSi, isError = !result.success)
    }

    fun adjustVolumeUp() = showBanner(phoneControl.adjustVolume(AudioManager.ADJUST_RAISE).messageSi)
    fun adjustVolumeDown() = showBanner(phoneControl.adjustVolume(AudioManager.ADJUST_LOWER).messageSi)
    fun openSettings(category: String) = phoneControl.openSettings(category)
    fun checkBatteryQuick() {
        val res = phoneControl.getBatteryInfo()
        setAssistantReplyText(res.messageSi)
        showBanner(res.messageSi)
    }

    fun launchQuickApp(appName: String) {
        val res = phoneControl.openApp(appName)
        if (res.success) _activeAppContext.value = appName.lowercase()
        showBanner("${res.messageSi} [${res.verification.labelSi}]", isError = !res.success)
    }

    // Services Control
    fun toggleBackgroundService(enable: Boolean) {
        viewModelScope.launch {
            if (enable) {
                if (!permissionManager.isGranted(android.Manifest.permission.RECORD_AUDIO)) {
                    showBanner("පසුබිම් Wake-Word සේවාවට මයික්‍රොෆෝන අවසරය අවශ්‍යයි.", isError = true)
                    return@launch
                }
                UltronForegroundService.start(appContext, localPrefs.value.wakeWordPhrase)
                prefsStore.update { it.copy(backgroundWakeEnabled = true) }
                showBanner("ULTRON පසුබිම් සේවාව ආරම්භ කළා.")
            } else {
                UltronForegroundService.stop(appContext)
                prefsStore.update { it.copy(backgroundWakeEnabled = false) }
                showBanner("ULTRON පසුබිම් සේවාව නතර කළා.")
            }
        }
    }

    fun togglePauseService() {
        if (servicePaused.value) UltronForegroundService.resume(appContext)
        else UltronForegroundService.pause(appContext)
    }

    fun toggleFloatingOrb(enable: Boolean) {
        viewModelScope.launch {
            if (enable) {
                if (!permissionManager.canDrawOverlays()) {
                    showBanner("Floating Orb පෙන්වීමට 'Display over other apps' අවසරය ලබා දෙන්න.", isError = true)
                    permissionManager.openOverlaySettings()
                    return@launch
                }
                FloatingOrbService.start(appContext)
                prefsStore.update { it.copy(floatingOrbEnabled = true) }
                showBanner("Floating ULTRON Orb සක්‍රීය කළා.")
            } else {
                FloatingOrbService.stop(appContext)
                prefsStore.update { it.copy(floatingOrbEnabled = false) }
                showBanner("Floating ULTRON Orb නතර කළා.")
            }
        }
    }

    // Preferences updates
    fun updateLanguage(language: PreferredLanguage) {
        viewModelScope.launch {
            prefsStore.update { it.copy(preferredLanguage = language) }
            repository.updateProfilePreferences(preferredLanguage = language)
        }
    }

    fun updateResponseStyle(style: ResponseStyle) {
        viewModelScope.launch {
            prefsStore.update { it.copy(responseStyle = style) }
            repository.updateProfilePreferences(responseStyle = style)
        }
    }

    fun updateWakePhrase(phrase: String) {
        val clean = phrase.trim().ifBlank { "Hey ULTRON" }.take(40)
        viewModelScope.launch {
            prefsStore.update { it.copy(wakeWordPhrase = clean) }
            repository.updateProfilePreferences(wakeWordPhrase = clean)
            showBanner("Wake Phrase එක '$clean' ලෙස සුරැකුවා.")
        }
    }

    fun updateSpeechParams(rate: Float, pitch: Float, volume: Float = localPrefs.value.speechVolume) {
        viewModelScope.launch {
            prefsStore.update {
                it.copy(
                    speechRate = rate.coerceIn(0.6f, 1.8f),
                    speechPitch = pitch.coerceIn(0.6f, 1.6f),
                    speechVolume = volume.coerceIn(0.2f, 1.0f),
                )
            }
        }
    }

    fun updateVoiceSelection(
        profile: UltronVoiceProfile? = null,
        sinhalaVoiceName: String? = null,
        englishVoiceName: String? = null,
    ) {
        viewModelScope.launch {
            prefsStore.update { current ->
                current.copy(
                    voiceProfile = profile ?: current.voiceProfile,
                    sinhalaVoiceName = sinhalaVoiceName ?: current.sinhalaVoiceName,
                    englishVoiceName = englishVoiceName ?: current.englishVoiceName,
                )
            }
            profile?.let {
                showBanner("${it.title} (${it.geminiVoiceName}) හඬ ගෝලීයව තෝරාගත්තා.")
            }
        }
    }

    fun updateVoiceProviderMode(mode: VoiceProviderMode) {
        viewModelScope.launch {
            prefsStore.update { it.copy(voiceProviderMode = mode) }
            showBanner("Voice Provider: ${mode.labelSi}")
        }
    }

    fun updateVoiceAdvancedSettings(
        voiceResponsesEnabled: Boolean? = null,
        interruptSpeechEnabled: Boolean? = null,
        wakeWordSoundEnabled: Boolean? = null,
        preferredPronunciation: String? = null,
        englishLocaleTag: String? = null,
        autoLanguageDetect: Boolean? = null,
    ) {
        viewModelScope.launch {
            prefsStore.update { current ->
                current.copy(
                    voiceResponsesEnabled = voiceResponsesEnabled ?: current.voiceResponsesEnabled,
                    interruptSpeechEnabled = interruptSpeechEnabled ?: current.interruptSpeechEnabled,
                    wakeWordSoundEnabled = wakeWordSoundEnabled ?: current.wakeWordSoundEnabled,
                    preferredPronunciation = preferredPronunciation?.trim()?.take(32) ?: current.preferredPronunciation,
                    englishLocaleTag = englishLocaleTag ?: current.englishLocaleTag,
                    autoLanguageDetect = autoLanguageDetect ?: current.autoLanguageDetect,
                )
            }
        }
    }

    fun updateRecognitionSettings(
        autoLanguageDetect: Boolean? = null,
        retries: Int? = null,
        customVocabulary: String? = null,
    ) {
        viewModelScope.launch {
            prefsStore.update { current ->
                current.copy(
                    autoLanguageDetect = autoLanguageDetect ?: current.autoLanguageDetect,
                    recognitionRetries = (retries ?: current.recognitionRetries).coerceIn(0, 3),
                    customVocabulary = customVocabulary ?: current.customVocabulary,
                )
            }
            if (customVocabulary != null) {
                showBanner("Custom Vocabulary සුරැකුවා.")
            }
        }
    }

    fun setOfflineModeForced(forced: Boolean) {
        viewModelScope.launch {
            prefsStore.update { it.copy(offlineModeForced = forced) }
            showBanner(if (forced) "Offline ආකාරය සක්‍රීයයි." else "Online Gemini AI ආකාරය සක්‍රීයයි.")
        }
    }

    fun setMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.update { it.copy(memoryEnabled = enabled) }
            repository.updateProfilePreferences(memoryEnabled = enabled)
        }
    }

    fun setSaveHistory(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.update { it.copy(saveHistory = enabled) }
            repository.updateProfilePreferences(saveHistory = enabled)
        }
    }

    fun setAutoStartOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            prefsStore.update { it.copy(autoStartOnBoot = enabled) }
        }
    }

    // Memory CRUD
    fun addMemory(key: String, value: String, category: MemoryCategory) {
        viewModelScope.launch {
            repository.addMemory(key, value, category)
                .onSuccess { showBanner("මතකය සුරැකුවා.") }
                .onFailure { showBanner(it.message ?: "මතකය සුරැකීමට නොහැකි වුණා.", isError = true) }
        }
    }

    fun updateMemory(id: String, key: String, value: String, category: MemoryCategory) {
        viewModelScope.launch {
            repository.updateMemory(id, key, value, category)
                .onSuccess { showBanner("මතකය යාවත්කාලීන කළා.") }
                .onFailure { showBanner(it.message ?: "යාවත්කාලීන කිරීමට නොහැකි වුණා.", isError = true) }
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch {
            repository.deleteMemory(id)
                .onFailure { showBanner("මතකය මැකීමට නොහැකි වුණා.", isError = true) }
        }
    }

    // Custom Commands CRUD
    fun addCustomCommand(trigger: String, actionType: ToolActionType, target: String, payload: String?) {
        viewModelScope.launch {
            repository.addCommand(trigger, actionType, target, payload)
                .onSuccess { showBanner("Custom විධානය එක් කළා.") }
                .onFailure { showBanner(it.message ?: "විධානය සුරැකීමට නොහැකි වුණා.", isError = true) }
        }
    }

    fun toggleCustomCommand(id: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleCommand(id, enabled)
        }
    }

    fun deleteCustomCommand(id: String) {
        viewModelScope.launch {
            repository.deleteCommand(id)
        }
    }

    fun runCustomCommand(cmd: CustomCommand) {
        submitCommand(cmd.triggerPhrase, autoSpeak = true)
    }

    // History & Privacy Cleanup
    fun deleteConversationItem(id: String) {
        viewModelScope.launch {
            repository.deleteConversation(id)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repository.clearAllConversations()
                .onSuccess { showBanner("සියලු සංවාද ඉතිහාසය මැකුවා.") }
                .onFailure { showBanner("මැකීමට නොහැකි වුණා.", isError = true) }
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            repository.clearAllMemories()
                .onSuccess { showBanner("සියලු මතකයන් මැකුවා.") }
                .onFailure { showBanner("මැකීමට නොහැකි වුණා.", isError = true) }
        }
    }

    override fun onCleared() {
        // Only stop any active command listening session when UI VM clears.
        // Never shut down the process-wide GlobalVoiceManager singleton.
        recognition.cancel()
        super.onCleared()
    }
}
