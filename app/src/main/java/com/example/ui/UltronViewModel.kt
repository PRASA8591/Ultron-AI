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
import com.example.core.CompatibilityManager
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
import com.example.core.ToolActionType
import com.example.core.UiStreamState
import com.example.core.UltronCommandManager
import com.example.core.UltronMemory
import com.example.core.UltronRuntimeBus
import com.example.core.UltronToolCommand
import com.example.core.UserProfile
import com.example.firebase.UltronRepository
import com.example.overlay.FloatingOrbService
import com.example.permissions.PermissionManager
import com.example.permissions.UltronPermissionStatus
import com.example.phonecontrol.PhoneControlManager
import com.example.settings.UltronPreferencesDataStore
import com.example.voice.VoiceEngineStatus
import com.example.voice.VoiceManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
    val isListening: StateFlow<Boolean> = voiceManager.isListening
    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking
    val partialTranscript: StateFlow<String> = voiceManager.partialText
    val audioLevel: StateFlow<Float> = voiceManager.rmsLevel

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

    private val _torchOn = MutableStateFlow(phoneControl.isTorchOn())
    val torchOn: StateFlow<Boolean> = _torchOn.asStateFlow()

    private val _banner = MutableStateFlow<AssistantBanner?>(null)
    val banner: StateFlow<AssistantBanner?> = _banner.asStateFlow()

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
                voiceManager.updateSettings(p.speechRate, p.speechPitch, p.preferredLanguage)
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
    }

    private fun setOrbState(state: OrbState, statusSi: String) {
        _orbState.value = state
        UltronRuntimeBus.orbState.value = state
        UltronRuntimeBus.lastStatusText.value = statusSi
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
        setOrbState(OrbState.LISTENING, "සවන් දෙනවා...")
        voiceManager.startListening(
            onResult = { spokenText ->
                submitCommand(spokenText, autoSpeak = true)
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
        setOrbState(OrbState.IDLE, "සූදානම්")
    }

    fun speakText(text: String) {
        voiceManager.speak(text)
    }

    fun submitCommand(rawInput: String, autoSpeak: Boolean = true) {
        val text = rawInput.trim()
        if (text.isEmpty()) return
        _lastUserPrompt.value = text
        _pendingConfirmation.value = null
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

            // Try offline local commands immediately when offline mode is forced or network unavailable
            if (!effectiveAiOnline.value) {
                val offlineCmd = offlineProcessor.process(text, customCommands)
                if (offlineCmd != null) {
                    handleResolvedCommand(offlineCmd, autoSpeak, currentPrefs.saveHistory)
                } else {
                    val offlineMsg = "දැනට Offline ආකාරයයි. Apps විවෘත කිරීම, ෆ්ලෑෂ්ලයිට්, ශබ්දය, බැටරි සහ වේලාව වැනි මූලික විධාන ක්‍රියාත්මක කළ හැක."
                    _assistantReply.value = offlineMsg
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

            // Online path: Gemini via Firebase AI Logic with structured tool calling
            val aiResult = aiEngine.processCommand(
                userText = text,
                history = sessionTurns,
                language = currentPrefs.preferredLanguage,
                style = currentPrefs.responseStyle,
                memories = activeMemories,
                customCommands = customCommands,
            )

            aiResult.fold(
                onSuccess = { toolCmd ->
                    sessionTurns.add(AiConversationTurn(isUser = true, text = text))
                    sessionTurns.add(AiConversationTurn(isUser = false, text = toolCmd.reply))
                    if (sessionTurns.size > 16) {
                        sessionTurns.removeAt(0)
                        sessionTurns.removeAt(0)
                    }
                    handleResolvedCommand(toolCmd, autoSpeak, currentPrefs.saveHistory)
                },
                onFailure = { error ->
                    // Fallback to offline processor if a basic command matches
                    val fallbackOffline = offlineProcessor.process(text, customCommands)
                    if (fallbackOffline != null) {
                        handleResolvedCommand(fallbackOffline, autoSpeak, currentPrefs.saveHistory)
                    } else {
                        val errMsg = error.message ?: "AI සේවාවට සම්බන්ධ වීමට නොහැකි වුණා."
                        _assistantReply.value = errMsg
                        setOrbState(OrbState.ERROR, errMsg)
                        showBanner(errMsg, isError = true)
                    }
                }
            )
        }
    }

    private suspend fun handleResolvedCommand(
        toolCmd: UltronToolCommand,
        autoSpeak: Boolean,
        saveHistory: Boolean,
    ) {
        val pending = commandManager.buildPendingConfirmationIfNeeded(toolCmd)
        if (pending != null) {
            _pendingConfirmation.value = pending
            _assistantReply.value = pending.descriptionSi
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

        val execResult = commandManager.executeImmediate(toolCmd)
        if (toolCmd.actionType == ToolActionType.TORCH_ON || toolCmd.actionType == ToolActionType.TORCH_OFF) {
            _torchOn.value = phoneControl.isTorchOn()
        }

        val finalText = when (toolCmd.actionType) {
            ToolActionType.BATTERY_INFO, ToolActionType.DATE_TIME -> execResult.messageSi
            ToolActionType.NONE, ToolActionType.REMEMBER_FACT -> toolCmd.reply
            else -> if (execResult.success) toolCmd.reply else execResult.messageSi
        }

        _assistantReply.value = finalText
        setOrbState(if (execResult.success) OrbState.IDLE else OrbState.ERROR, finalText)
        if (autoSpeak) voiceManager.speak(finalText)
        if (!execResult.success) showBanner(execResult.messageSi, isError = true)

        if (saveHistory) {
            repository.addConversationMessage(
                role = MessageRole.ASSISTANT,
                text = finalText,
                actionType = toolCmd.actionType,
                actionSummary = execResult.summary.ifBlank { null },
                offlineSource = toolCmd.offlineSource,
            )
        }
    }

    fun confirmPendingAction() {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null
        val result = commandManager.executeConfirmed(pending)
        _assistantReply.value = result.messageSi
        setOrbState(if (result.success) OrbState.IDLE else OrbState.ERROR, result.messageSi)
        voiceManager.speak(result.messageSi)
        showBanner(result.messageSi, isError = !result.success)
    }

    fun cancelPendingAction() {
        _pendingConfirmation.value = null
        val msg = "හරි, එම ක්‍රියාව අවලංගු කළා."
        _assistantReply.value = msg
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
        _assistantReply.value = res.messageSi
        showBanner(res.messageSi)
    }

    fun launchQuickApp(appName: String) {
        val res = phoneControl.openApp(appName)
        showBanner(res.messageSi, isError = !res.success)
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

    fun updateSpeechParams(rate: Float, pitch: Float) {
        viewModelScope.launch {
            prefsStore.update { it.copy(speechRate = rate, speechPitch = pitch) }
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
