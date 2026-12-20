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
import com.example.core.CustomCommand
import com.example.core.DeviceCompatibilityReport
import com.example.core.LocalPrefs
import com.example.core.MemoryCategory
import com.example.core.MessageRole
import com.example.core.OrbState
import com.example.core.PendingConfirmation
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
import com.example.firebase.UltronRepository
import com.example.overlay.FloatingOrbService
import com.example.permissions.PermissionManager
import com.example.permissions.UltronPermissionStatus
import com.example.phonecontrol.PhoneControlManager
import com.example.phonecontrol.SupportedAppSpec
import com.example.settings.UltronPreferencesDataStore
import com.example.voice.SpeechNormalizer
import com.example.voice.VoiceEngineStatus
import com.example.voice.VoiceManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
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
    private val prefsStore: UltronPreferencesDataStore,
    private val aiEngine: UltronAiEngine,
    private val offlineProcessor: OfflineCommandProcessor,
    private val phoneControl: PhoneControlManager,
    private val communication: CommunicationManager,
    private val commandManager: UltronCommandManager,
    private val voiceManager: VoiceManager,
    val permissionManager: PermissionManager,
    private val compatibilityManager: CompatibilityManager,
) : ViewModel() {

    private val speechNormalizer = SpeechNormalizer()

    private val taskEngine = TaskExecutionEngine(
        stepExecutor = { step -> commandManager.executePlannedStep(step) },
        onProgressSi = { progress ->
            UltronRuntimeBus.lastStatusText.value = progress
        },
    )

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

    val voiceEngineStatus: StateFlow<VoiceEngineStatus> = voiceManager.engineStatus
    val availableVoices: StateFlow<List<AvailableVoiceInfo>> = voiceManager.availableVoices
    val activeVoiceLabel: StateFlow<String> = voiceManager.activeVoiceLabel
    val isListening: StateFlow<Boolean> = voiceManager.isListening
    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking
    val partialTranscript: StateFlow<String> = voiceManager.partialText
    val audioLevel: StateFlow<Float> = voiceManager.rmsLevel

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
            localPrefs.collect { p ->
                voiceManager.updateSettings(
                    rate = p.speechRate,
                    pitch = p.speechPitch,
                    language = p.preferredLanguage,
                    volume = p.speechVolume,
                    profile = p.voiceProfile,
                    siVoiceName = p.sinhalaVoiceName,
                    enVoiceName = p.englishVoiceName,
                    autoLang = p.autoLanguageDetect,
                    retries = p.recognitionRetries,
                    customVocab = p.customVocabulary,
                )
            }
        }
        viewModelScope.launch {
            voiceManager.isSpeaking.collect { speaking ->
                if (speaking) {
                    setOrbState(OrbState.SPEAKING, "කතා කරමින් පවතී...")
                } else if (_orbState.value == OrbState.SPEAKING) {
                    setOrbState(OrbState.IDLE, "සූදානම්")
                }
            }
        }
        viewModelScope.launch {
            voiceManager.rmsLevel.collect { lvl ->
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

    fun startVoiceListening() {
        refreshPermissions()
        val hasMic = permissionManager.isGranted(android.Manifest.permission.RECORD_AUDIO)
        if (!hasMic) {
            setOrbState(OrbState.ERROR, "මයික්‍රොෆෝන අවසරය අවශ්‍යයි.")
            showBanner("හඬ විධාන සඳහා මයික්‍රොෆෝන අවසරය (Microphone) ලබා දෙන්න.", isError = true)
            return
        }
        _lastConfidenceNote.value = ""
        setOrbState(OrbState.LISTENING, "සවන් දෙනවා...")
        voiceManager.startListening(
            onCandidate = { candidate ->
                val confNote = if (candidate.confidence >= 0f) {
                    "හඳුනාගැනීමේ විශ්වාසය: ${(candidate.confidence * 100).toInt()}% (${candidate.usedLocale})"
                } else {
                    "භාෂාව: ${candidate.usedLocale}"
                }
                _lastConfidenceNote.value = confNote

                if (candidate.lowConfidenceWarning && candidate.clarificationSi != null) {
                    _lastUserPrompt.value = candidate.normalizedText
                    setAssistantReplyText(candidate.clarificationSi)
                    setOrbState(OrbState.IDLE, "නැවත කියන්න")
                    voiceManager.speak(candidate.clarificationSi)
                    showBanner(candidate.clarificationSi, isError = true)
                    return@startListening
                }
                submitCommand(candidate.normalizedText, autoSpeak = true)
            },
            onErrorSi = { err ->
                setOrbState(OrbState.ERROR, err)
                showBanner(err, isError = true)
            }
        )
    }

    fun stopListeningOrSpeaking() {
        voiceManager.stopListening()
        voiceManager.stopSpeaking()
        if (_orbState.value == OrbState.EXECUTING) {
            cancelActiveTask()
        } else {
            setOrbState(OrbState.IDLE, "සූදානම්")
        }
    }

    fun cancelActiveTask() {
        taskEngine.requestCancel()
        _pendingConfirmation.value = null
        val msg = "හරි, දැනට ක්‍රියාත්මක වන කාර්යය නවත්තුවා."
        setAssistantReplyText(msg)
        setOrbState(OrbState.IDLE, "අවලංගු කළා")
        voiceManager.speak(msg)
        showBanner(msg)
    }

    fun speakText(text: String) {
        voiceManager.speak(text)
    }

    fun previewVoiceProfile(profile: UltronVoiceProfile) {
        voiceManager.previewVoiceProfile(profile)
    }

    fun submitCommand(rawInput: String, autoSpeak: Boolean = true) {
        val text = rawInput.trim()
        if (text.isEmpty()) return
        _lastUserPrompt.value = text
        _pendingConfirmation.value = null

        val lower = text.lowercase()

        // Immediate cancel interception even before calling AI
        if (speechNormalizer.isCancelCommand(text) && !lower.contains("flash") && !lower.contains("torch") && !lower.contains("ෆ්ලෑෂ්")) {
            if (taskEngine.activeRecord.value?.overallState == TaskState.RUNNING || _pendingConfirmation.value != null) {
                cancelActiveTask()
                return
            }
        }

        // Immediate language switch ("ULTRON, සිංහලෙන් කතා කරන්න.")
        if (lower.contains("සිංහලෙන් කතා") || lower.contains("speak sinhala") || lower.contains("switch to sinhala")) {
            updateLanguage(PreferredLanguage.SINHALA)
            val msg = "හරි, මම දැන් සිංහලෙන් කතා කරනවා."
            setAssistantReplyText(msg)
            setOrbState(OrbState.IDLE, "සිංහල සක්‍රීයයි")
            if (autoSpeak) voiceManager.speak(msg)
            return
        }
        if (lower.contains("speak english") || lower.contains("english වලින් කතා") || lower.contains("switch to english")) {
            updateLanguage(PreferredLanguage.ENGLISH)
            val msg = "Alright, switching to English voice and responses."
            setAssistantReplyText(msg)
            setOrbState(OrbState.IDLE, "English active")
            if (autoSpeak) voiceManager.speak(msg)
            return
        }

        setOrbState(OrbState.THINKING, "සිතමින් පවතී...")

        val currentPrefs = localPrefs.value
        val activeMemories = if (currentPrefs.memoryEnabled) {
            (memoriesState.value as? UiStreamState.Success)?.data.orEmpty()
        } else emptyList()
        val customCommands = (commandsState.value as? UiStreamState.Success)?.data.orEmpty()

        viewModelScope.launch {
            if (currentPrefs.saveHistory) {
                repository.addConversationMessage(
                    role = MessageRole.USER,
                    text = text,
                    actionType = ToolActionType.NONE,
                    offlineSource = !effectiveAiOnline.value,
                )
            }

            // Offline path
            if (!effectiveAiOnline.value) {
                val offlineCmd = offlineProcessor.process(text, customCommands, _activeAppContext.value)
                if (offlineCmd != null) {
                    handleResolvedCommand(text, offlineCmd, autoSpeak, currentPrefs.saveHistory)
                } else {
                    val offlineMsg = "දැනට Offline ආකාරයයි. Apps විවෘත කිරීම, YouTube/Maps සෙවීම, ෆ්ලෑෂ්ලයිට්, ශබ්දය, බැටරි සහ වේලාව වැනි මූලික විධාන ක්‍රියාත්මක කළ හැක."
                    setAssistantReplyText(offlineMsg)
                    setOrbState(OrbState.ERROR, offlineMsg)
                    if (autoSpeak) voiceManager.speak(offlineMsg)
                    if (currentPrefs.saveHistory) {
                        repository.addConversationMessage(
                            role = MessageRole.ASSISTANT,
                            text = offlineMsg,
                            actionType = ToolActionType.NONE,
                            offlineSource = true,
                        )
                    }
                }
                return@launch
            }

            // Online path: Gemini multi-step planner with active app context
            val aiResult = aiEngine.processCommand(
                userText = text,
                history = sessionTurns,
                language = currentPrefs.preferredLanguage,
                style = currentPrefs.responseStyle,
                memories = activeMemories,
                customCommands = customCommands,
                activeAppContext = _activeAppContext.value,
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
                    val fallbackOffline = offlineProcessor.process(text, customCommands, _activeAppContext.value)
                    if (fallbackOffline != null) {
                        handleResolvedCommand(text, fallbackOffline, autoSpeak, currentPrefs.saveHistory)
                    } else {
                        val errMsg = error.message ?: "AI සේවාවට සම්බන්ධ වීමට නොහැකි වුණා."
                        setAssistantReplyText(errMsg)
                        setOrbState(OrbState.ERROR, errMsg)
                        showBanner(errMsg, isError = true)
                    }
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
        // Update conversational app context when relevant
        if (toolCmd.contextApp.isNotBlank()) {
            _activeAppContext.value = toolCmd.contextApp
        } else if (toolCmd.actionType == ToolActionType.OPEN_APP && toolCmd.target.isNotBlank()) {
            _activeAppContext.value = toolCmd.target.lowercase()
        }

        // Handle cancellation action
        if (toolCmd.actionType == ToolActionType.CANCEL_TASK) {
            cancelActiveTask()
            return
        }

        // Handle Voice Selection Center trigger
        if (toolCmd.actionType == ToolActionType.OPEN_VOICE_SETTINGS) {
            setAssistantReplyText(toolCmd.reply)
            setOrbState(OrbState.IDLE, "Voice Selection Center")
            if (autoSpeak) voiceManager.speak(toolCmd.reply)
            _openVoiceCenterEvent.tryEmit(Unit)
            return
        }

        // Clarification safety guard
        if (toolCmd.needsClarification || toolCmd.actionType == ToolActionType.CLARIFY) {
            setAssistantReplyText(toolCmd.reply)
            setOrbState(OrbState.IDLE, "පැහැදිලි කිරීමක් අවශ්‍යයි")
            if (autoSpeak) voiceManager.speak(toolCmd.reply)
            return
        }

        // Sensitive action confirmation & disambiguation gate
        val pending = commandManager.buildPendingConfirmationIfNeeded(toolCmd)
        if (pending != null) {
            _pendingConfirmation.value = pending
            setAssistantReplyText(pending.descriptionSi)
            setOrbState(OrbState.IDLE, "තහවුරු කිරීම අවශ්‍යයි")
            if (autoSpeak) voiceManager.speak(toolCmd.reply)
            if (saveHistory) {
                repository.addConversationMessage(
                    role = MessageRole.ASSISTANT,
                    text = pending.descriptionSi,
                    actionType = toolCmd.actionType,
                    actionSummary = "Pending confirmation",
                    offlineSource = toolCmd.offlineSource,
                )
            }
            return
        }

        // Save memory if requested and memory enabled
        if (toolCmd.actionType == ToolActionType.REMEMBER_FACT) {
            if (localPrefs.value.memoryEnabled && toolCmd.target.isNotBlank() && toolCmd.message.isNotBlank()) {
                repository.addMemory(toolCmd.target, toolCmd.message, MemoryCategory.PREFERENCE)
            }
        }

        val steps = toolCmd.effectiveActions()
        if (steps.isEmpty()) {
            setAssistantReplyText(toolCmd.reply)
            setOrbState(OrbState.IDLE, "සූදානම්")
            if (autoSpeak) voiceManager.speak(toolCmd.reply)
            if (saveHistory) {
                repository.addConversationMessage(
                    role = MessageRole.ASSISTANT,
                    text = toolCmd.reply,
                    actionType = toolCmd.actionType,
                    offlineSource = toolCmd.offlineSource,
                )
            }
            return
        }

        // Multi-step verified task execution
        setOrbState(OrbState.EXECUTING, "ක්‍රියාත්මක වෙමින්...")
        val record = taskEngine.executePlan(commandText = commandText, plan = toolCmd)

        if (steps.any { it.type == ToolActionType.TORCH_ON || it.type == ToolActionType.TORCH_OFF }) {
            _torchOn.value = phoneControl.isTorchOn()
        }

        val finalText = when {
            record.overallState == TaskState.CANCELLED -> record.summarySi
            record.overallState == TaskState.FAILED -> record.summarySi
            steps.any { it.type == ToolActionType.BATTERY_INFO || it.type == ToolActionType.DATE_TIME } ->
                record.summarySi
            else -> record.summarySi.ifBlank { toolCmd.reply }
        }

        setAssistantReplyText(finalText)
        setOrbState(
            if (record.overallState == TaskState.FAILED) OrbState.ERROR else OrbState.IDLE,
            finalText,
        )
        if (autoSpeak) voiceManager.speak(finalText)
        if (record.overallState == TaskState.FAILED) {
            showBanner(finalText, isError = true)
        }

        if (saveHistory) {
            val verifyLabel = record.steps.lastOrNull()?.verification?.labelSi ?: record.overallState.labelSi
            repository.addConversationMessage(
                role = MessageRole.ASSISTANT,
                text = finalText,
                actionType = toolCmd.actionType,
                actionSummary = "${record.steps.size} step(s) • $verifyLabel",
                offlineSource = toolCmd.offlineSource,
            )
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
        voiceManager.speak(result.messageSi)
        showBanner(statusMsg, isError = !result.success)
    }

    fun cancelPendingAction() {
        _pendingConfirmation.value = null
        val msg = "හරි, එම ක්‍රියාව අවලංගු කළා."
        setAssistantReplyText(msg)
        setOrbState(OrbState.IDLE, "සූදානම්")
        voiceManager.speak(msg)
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
                showBanner("${it.title} හඬ තෝරාගත්තා.")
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
                    recognitionRetries = (retries ?: current.recognitionRetries).coerceIn(0, 2),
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
        voiceManager.release()
        super.onCleared()
    }
}
