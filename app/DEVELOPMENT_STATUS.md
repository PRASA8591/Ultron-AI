# ULTRON — Development Status & Upgrade Report (v2.0)

## Stage 2 Upgrade Summary (In-Place Upgrade)

### Fully Implemented
1. **Advanced Voice Recognition Pipeline (`voice/SpeechNormalizer.kt`, `voice/VoiceManager.kt`)**
   - VAD-inspired silence tuning extras (`EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS = 2200L`, `EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS = 1800L`, `EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS = 1500L`) to avoid cutting off natural Sinhala sentences.
   - Multi-candidate confidence ranking (`RESULTS_RECOGNITION` + `CONFIDENCE_SCORES`, `EXTRA_MAX_RESULTS = 5`).
   - Custom vocabulary boosting and Sinhala/English/mixed normalization (ULTRON, YouTube, WhatsApp, Chrome, Maps, Gmail, Arijit Singh, colloquial Sinhala-English phrases).
   - Low-confidence safety guard (stricter threshold for sensitive call/message intents; prompts clarification instead of acting).
   - Configurable retries and automatic `si-LK` ↔ `en-US` fallback on `ERROR_NO_MATCH` / `ERROR_SPEECH_TIMEOUT`.
2. **Voice Selection Center (`ui/screens/VoiceSelectionScreen.kt`, `voice/VoiceManager.kt`)**
   - 4 distinct selectable voice profiles: `ULTRON ORIGINAL`, `ULTRON COMMANDER`, `ULTRON ASSISTANT`, `ULTRON NEURAL`.
   - Distinct device `tts.voices` mapping (when multiple voices exist) + per-profile speed, pitch, and volume tuning via `TextToSpeech.Engine.KEY_PARAM_VOLUME`.
   - Live profile preview buttons, device TTS engine/Sinhala voice availability banner, Speed/Pitch/Volume sliders, and per-language Sinhala/English device voice overrides.
   - Accessible from Settings Hub, Voice Assistant chip, Floating Orb quick shortcut, and voice command (`"ඔයාගේ Voice එක වෙනස් කරන්න"`).
3. **Universal App Action Registry (`phonecontrol/AppActionRegistry.kt`, `phonecontrol/PhoneControlManager.kt`)**
   - YouTube (`ACTION_SEARCH`, HTTPS search deep link fallback, `INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH`, media key dispatch).
   - Chrome (`chromeSearch`, `openUrl`).
   - Google Maps (`geo:0,0?q=...`, `google.navigation:q=...`).
   - Gmail (`mailto:` compose).
   - Camera (photo and video intents).
   - WhatsApp / SMS message preparation (`MESSAGE_PREPARED`) and multi-match contact disambiguation (`findContacts`) for calls/messages.
4. **Structured Multi-Step AI Action Planner (`ai/UltronAiEngine.kt`, `ai/OfflineCommandProcessor.kt`)**
   - Upgraded Gemini JSON schema returning `intent`, `reply`, `targetApp`, `query`, `contactName`, `message`, `confidenceSufficient`, `requiresConfirmation`, and ordered `actions[]`.
   - Active app context tracking across turns (e.g., `"YouTube එකට යන්න"` → `"දැන් මට Arijit Singh ගේ සින්දුවක් දාන්න"`).
   - Offline parity for YouTube search/play, contextual follow-ups, Maps, Chrome, Camera, media controls, voice selection trigger, language switch, and task cancellation.
   - Primary/fallback Gemini routing (`gemini-4-hydrogen` → `gemini-3.5-flash-lite`) with split timeouts preserved.
5. **Task Execution Engine & Honest Verification (`core/TaskExecutionEngine.kt`, `core/UltronCommandManager.kt`)**
   - Tracks `PENDING`, `RUNNING`, `WAITING_FOR_USER`, `COMPLETED`, `FAILED`, `CANCELLED`.
   - Single retry on transient step failures, per-step timeout, and cancellation via `"මේක නවත්තන්න"`, UI button, or Floating Orb.
   - Honest `VerificationStatus` badges: `APPLICATION_LAUNCHED`, `TASK_STARTED`, `TASK_COMPLETED`, `TASK_FAILED`, `DIALER_OPENED`, `CALL_INITIATED`, `MESSAGE_PREPARED`, `UNVERIFIED`.
6. **UI & Floating Orb Enhancements**
   - `OrbState.EXECUTING` animated teal ring state in both Compose `UltronOrbCanvas` and native `FloatingOrbService`.
   - Live Multi-Step Task Progress Tracker card & Contact Disambiguation picker in `VoiceAssistantScreen`.
   - Enhanced `FloatingOrbService` panel with conversation preview, task progress text, Cancel button, and Voice Selection shortcut.
   - Recognition settings (auto-language toggle, retries, custom vocabulary) and Automation Hub (supported apps + recent task history) in `SettingsHubScreen`.

### Partially Implemented (Hardware / OS Dependent)
- **Sinhala TTS Voice Variety**: Quality and distinctness of the 4 profiles depend on how many `si-LK` voices are installed in the user's device TTS engine (typically Google Speech Services). When only one Sinhala voice is installed, ULTRON honestly reports this and differentiates profiles via Pitch/Speed/Volume tuning.
- **YouTube Auto-Play**: `INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH` requests playback, but YouTube controls whether playback auto-starts or requires tapping a result (reported honestly as `UNVERIFIED` or `TASK_STARTED`).
- **Wake-Word Background Listening**: Uses Android-compliant foreground service; OEM battery optimization policies on Xiaomi/Oppo/Vivo/Samsung can restrict background behavior unless exempted by the user.

### Unavailable Due to Android / Third-Party Restrictions
- **Silent WhatsApp Sending**: WhatsApp does not expose a public API for silent background message sending; ULTRON prepares the chat and marks it `MESSAGE_PREPARED` for user review.
- **Custom Cloud Neural TTS Voices / Actor Voice Cloning**: Not bundled (no copyrighted voices cloned; optional future Cloud TTS integration would require a separate server-side endpoint and billing configuration).
- **Lock-Screen / Security Bypass**: ULTRON strictly respects Android Lock Screen, PIN, biometrics, YouTube Premium/ads, and WhatsApp security.
