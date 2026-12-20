# ULTRON Development Status — Stage 3: Complete Voice Engine Rebuild

## 1. Root Causes Identified
- **Female Default Voice**: Previous `VoiceManager.kt` relied exclusively on on-device Android `TextToSpeech`. On most Android devices only one Sinhala TTS voice is installed (typically female), causing all previous profiles to sound identical and female.
- **SpeechRecognizer Error 11 (`ERROR_SERVER_DISCONNECTED`)**: `VoiceManager.kt` and `WakeWordEngine.kt` created separate uncoordinated `SpeechRecognizer` instances, lacked destroy-recreate cooldown debouncing, and did not handle Error 11 or exponential backoff recovery.
- **Inconsistent Voice Across Components**: `VoiceManager` was scoped only to `UltronViewModel`; `UltronForegroundService` and `FloatingOrbService` had no shared access to the user's selected voice.
- **No TTS/Mic Anti-Collision Gate**: Wake-word detection did not pause while ULTRON spoke, risking self-recognition loops.

## 2. Files Added & Modified
- **Added** `voice/AudioSessionManager.kt`: Centralized `AudioFocus`, telephony/call check, single mic ownership lock (`NONE`, `WAKE_WORD`, `COMMAND`), TTS playing gate with callbacks, and activation chime.
- **Added** `voice/NeuralTtsEngine.kt`: Real Firebase AI Logic Gemini Neural TTS (`gemini-3.1-flash-tts-preview` primary, `gemini-3.8-flash-tts` fallback), WAV/RIFF + raw L16 PCM decoding, `AudioTrack` playback with speed/pitch/volume, bounded LRU preview cache (12 entries), honest `VoiceAvailabilityState` tracking, and instant stop.
- **Added** `voice/SpeechRecognitionManager.kt`: Centralized lifecycle-safe `SpeechRecognizer` with 350ms destroy-rebind cooldown, Error 11 handling, exponential backoff retries (max 3), `OrbState.RECOVERING` signal, partial-vs-final separation, and Sinhala error messages.
- **Added** `voice/GlobalVoiceManager.kt`: Single process-wide voice hub with `Channel` speech queue, DataStore preference sync, neural-first + male-only device TTS fallback, separate Sinhala/English preview phrases, and diagnostics builder.
- **Added** `voice/UltronVoiceSystem.kt`: Process-wide singleton bundle shared across `MainActivity`, `UltronViewModel`, `UltronForegroundService`, `FloatingOrbService`, and `WakeWordEngine`.
- **Added** `ui/screens/VoiceDiagnosticsScreen.kt`: Live diagnostics dashboard with Refresh and Copy Diagnostic Report button.
- **Added** `src/test/java/com/example/UltronVoiceSystemTest.kt`: Unit tests for voice profiles, legacy migration, Error 11 backoff & messages, WAV/PCM decoding, voice gender classification, wake-word separation, and diagnostics report.
- **Modified** `core/UltronModels.kt`, `settings/UltronPreferencesDataStore.kt`, `voice/VoiceManager.kt`, `wakeword/WakeWordEngine.kt`, `background/UltronForegroundService.kt`, `overlay/FloatingOrbService.kt`, `ui/components/UltronOrbCanvas.kt`, `ui/UltronViewModel.kt`, `ui/screens/VoiceSelectionScreen.kt`, `ui/screens/VoiceAssistantScreen.kt`, `ui/screens/SettingsHubScreen.kt`, `MainActivity.kt`.

## 3. Five Distinct Masculine AI Voices
1. **JARVIS** → `Charon` (`en-GB` / `si-LK`, calm sophisticated British-inspired AI, no copyrighted recordings/cloning)
2. **ULTRON ORIGINAL** → `Orus` (`en-US` / `si-LK`, deep, authoritative, futuristic)
3. **ULTRON COMMANDER** → `Algenib` (`en-US` / `si-LK`, strong, gravelly, command-center)
4. **ULTRON NEURAL** → `Fenrir` (`en-US` / `si-LK`, crisp, digital, futuristic)
5. **ULTRON NATURAL** → `Puck` (`en-US` / `si-LK`, warm, friendly, everyday)

## 4. Capabilities & Limitations
- **Online**: Full Gemini Neural TTS male voices in Sinhala and English via Firebase AI Logic (zero API key required; App Check attested).
- **Offline**: Device `TextToSpeech` fallback strictly prefers male voices; honestly displays a warning banner if the device only has a female/default Sinhala voice pack installed.
- **API / Billing**: Uses Firebase AI Logic (`gemini-3.1-flash-tts-preview`), which requires App Check and internet access; no `GEMINI_API_KEY` is hardcoded or required.
- **Hardware / OEM Limits**: Continuous background wake-word listening depends on Android OEM battery policies and Google App speech service stability.

---

# Stage 4: Complete Intelligence, Voice, Execution & Performance Overhaul

## 1. Root Causes Identified & Fixed
1. **Constant `"පැහැදිලි මදි"` rejections**: `SpeechNormalizer.kt` previously rejected `confidence in 0f..0.48f` (and `0f..0.62f` for sensitive keywords). Android's Sinhala recognizer frequently emits `0.0f` (missing score) or low confidence scores even for exact transcripts. Fixed by treating `0.0f` as unknown (`-1f`), boosting candidates with recognizable intent keywords, and only prompting clarification for unrecognizable noise with very low confidence (`0.01f..0.24f`).
2. **Severe 3-minute latency delays**:
   - `UltronViewModel.kt` only checked `OfflineCommandProcessor` when offline, forcing simple commands like Flashlight or YouTube Open through Firestore writes + Gemini (`25s + 35s`) + TTS (`18s + unsupported gemini-3.8-flash-tts 18s`).
   - `UltronAiEngine.kt` buffered the entire JSON stream before emitting any reply text.
   - Fixed with **Hybrid Engine A → B → C routing** (local fast-path always runs FIRST online or offline), `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`, `10s`) primary + `gemini-4-hydrogen` (`ThinkingLevel.LOW`, `15s`) fallback, live streaming extraction of the JSON `"reply"` field, fire-and-forget Firestore history writes, 600ms duplicate-command debounce, cancellation of stale in-flight AI jobs, and removing the unsupported `gemini-3.8-flash-tts` retry (`9s` timeout on `gemini-3.1-flash-tts-preview`).
3. **Silent female voice substitution**: `GlobalVoiceManager.kt` previously fell back to `si-lk-x-sin-local` (female device TTS) silently when Neural TTS failed or was offline. Fixed to block silent substitution of a female voice for masculine profiles; reports the real failure, active provider detail, Voice ID, and male alternatives honestly (female device TTS only plays if the user explicitly selected that voice override).
4. **Missing multi-turn conversation state**: Generic `"YouTube එකෙන් සින්දුවක් Play කරන්න"` previously launched `"relaxing music"` instead of asking which song and retaining the pending task. Fixed via `ConversationStateManager.kt` (supports multi-turn song/artist choice, 90s timeout, and natural cancellation).
5. **Torch verification & app-launch reporting**: Added `CameraManager.TorchCallback`, `toggleTorch()`, exact `CameraAccessException` reasons, and `DEVICE_INFO` action. App launches report `APPLICATION_LAUNCHED` honestly rather than claiming a downstream task completed.

## 2. Files Added & Modified (Stage 4)
- **Added**: `core/PerformanceTracker.kt`, `core/ConversationStateManager.kt`, `src/test/java/com/example/UltronAcceptanceTest.kt`.
- **Modified**: `core/UltronModels.kt`, `core/UltronCommandManager.kt`, `voice/SpeechNormalizer.kt`, `ai/OfflineCommandProcessor.kt`, `phonecontrol/PhoneControlManager.kt`, `ai/UltronAiEngine.kt`, `voice/NeuralTtsEngine.kt`, `voice/GlobalVoiceManager.kt`, `ui/UltronViewModel.kt`, `ui/screens/VoiceSelectionScreen.kt`, `ui/screens/VoiceDiagnosticsScreen.kt`, `src/test/java/com/example/UltronUpgradeTest.kt`.

## 3. Active Male Voice Providers & Voice IDs
- **Cloud Neural TTS**: Firebase AI Logic (`gemini-3.1-flash-tts-preview`, App Check attested, no hardcoded key)
  - `JARVIS` → `Charon` (`en-GB` / `si-LK`)
  - `ULTRON ORIGINAL` → `Orus` (`en-US` / `si-LK`)
  - `ULTRON COMMANDER` → `Algenib` (`en-US` / `si-LK`)
  - `ULTRON NEURAL` → `Fenrir` (`en-US` / `si-LK`)
  - `ULTRON NATURAL` → `Puck` (`en-US` / `si-LK`)
- **Offline Device TTS**: Male-only auto-selection (`looksMaleVoice && !looksFemaleVoice`). Many Android devices lack an offline Sinhala male pack (only female `si-lk-x-sin-local`); ULTRON now blocks silent female fallback and surfaces a clear Sinhala alert with alternatives.

## 4. Latency Architecture
- **Engine A (Local Fast Path)**: Targets `<500ms` (zero Gemini/network latency) for Flashlight, Open App, Bluetooth/Wi-Fi Settings, Volume, Brightness, Battery, Device Info, Time/Date, and generic YouTube song prompt.
- **Engine B (Gemini Streaming)**: `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`, `10s` cap) → `gemini-4-hydrogen` (`ThinkingLevel.LOW`, `15s` cap). Live `"reply"` field streaming begins before the closing JSON brace.
- **TTS**: `gemini-3.1-flash-tts-preview` (`9s` cap) with LRU preview cache.
- Live measurements (`LocalExec`, `AI TTFT`, `AI Total`, `TTS Synth`, `TTS PlayStart`, `AI Timeouts`) are recorded in `PerformanceTracker` and displayed in `VoiceDiagnosticsScreen`.

## 5. Remaining Android Platform Limitations
- Offline Sinhala **male** voice availability depends on the device's installed Google/Samsung TTS pack; cloud Neural TTS is required for true masculine Sinhala speech on devices that only ship a female `si-LK` pack.
- Android does not expose automatic third-party in-app playback confirmation (e.g., verifying YouTube audio started playing after launching a search/play intent) without Accessibility automation.
- Background wake-word reliability varies across OEM battery savers (Xiaomi, Oppo, Vivo, Realme, Samsung).

