# ULTRON – Development Status

## Completed Features (Stage 1 – Production Native Foundation)
- **Project Identity & Visual Polish**
  - Package ID configured (`com.aistudio.ultronai.kqxrvz`), launcher name set to `ULTRON`.
  - Custom adaptive launcher icon (glowing crimson neural core on obsidian `#0A0A0D`) and raster density fallbacks.
  - Bundled Google Fonts (`Orbitron`, `Space Grotesk`, `Noto Sans Sinhala`, `JetBrains Mono`).
  - Dark futuristic obsidian + crimson Material 3 theme and custom splash/hero artwork.
- **Firebase Integration**
  - Firebase Auth with Google Sign-In via Jetpack Credential Manager (`GetSignInWithGoogleOption`).
  - Cloud Firestore (named database) storing user profile/preferences, conversation history, personal memories, and custom commands under strict per-user isolation rules (`/users/{uid}/...`).
  - Firebase App Check wired in `MainActivity.onCreate()` before Compose/ViewModels (synchronous debug token persistence + release reCAPTCHA Enterprise lookup).
  - Firebase AI Logic (`Firebase.ai`) powering Gemini (`gemini-4-hydrogen` with `ThinkingLevel.LOW` primary, `gemini-3.5-flash-lite` with `ThinkingLevel.MINIMAL` automatic failover) with structured JSON tool-calling schema (`Schema.obj`).
- **Voice & Wake-Word System**
  - `VoiceManager`: Android `SpeechRecognizer` (Sinhala `si-LK` / English `en-US`, live partial text, RMS audio level reactivity) + `TextToSpeech` (engine & Sinhala voice availability check, adjustable rate/pitch, stop/interrupt).
  - `WakeWordEngine`: Privacy-first local wake-word monitoring (`"Hey ULTRON"` / `"ULTRON"`) without streaming microphone audio to Gemini.
- **Floating ULTRON Orb & Background Architecture**
  - `FloatingOrbService`: Draggable red glowing overlay orb (`SYSTEM_ALERT_WINDOW`) with 5 animated states (`IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `ERROR`) and expandable compact assistant panel.
  - `UltronForegroundService`: Android-compliant foreground service (`foregroundServiceType="microphone"`) with visible pause/resume/stop controls and lock-screen safe notification.
  - `BootReceiver`: Permission-aware optional reboot recovery.
- **Real Android Controls & Communication**
  - `PhoneControlManager`: Open installed apps (`<queries>`-compliant), Flashlight toggle (`CameraManager`), Volume adjust/set/mute (`AudioManager`), Brightness control (when `WRITE_SETTINGS` granted, otherwise opens Display Settings), Battery info, Date/Time, System Settings launchers (Wi-Fi, Bluetooth, Network, Display, Sound, Battery, Accessibility), Google web search.
  - `CommunicationManager`: Contacts lookup with Sinhala relationship aliases (`අම්මා`/`amma`, `තාත්තා`/`thaththa`, etc.), Dialer/Direct Call with mandatory confirmation gate, WhatsApp prepared-message review intent, SMS review intent.
- **Offline Mode**
  - `OfflineCommandProcessor`: Handles Sinhala, English, and mixed basic commands (apps, flashlight, volume, battery, date/time, settings, calls, custom commands) without internet.
- **Jetpack Compose Screens**
  - Splash Screen, Onboarding + Google Sign-In, Dashboard, Voice Assistant, Conversation History, Memory Management, Custom Commands, Permissions & Compatibility Dashboard, Settings Hub (Voice, AI, Wake-Word, Privacy, Data Deletion, About ULTRON).
  - Adaptive layout supporting `NavigationBar` (phones) and `NavigationRail` (tablets/foldables).

## Known Android Platform Limitations
- **Continuous Background Wake-Word**: Android 10–16 aggressively restricts background microphone usage across OEMs (Xiaomi/MIUI, Oppo/ColorOS, Vivo/Funtouch, Samsung One UI). Local `SpeechRecognizer` wake-word detection works best while unlocked or with battery optimization set to Unrestricted, and cannot guarantee identical always-on DSP behavior like system-privileged assistants.
- **Restricted System Toggles**: Ordinary apps cannot silently toggle Wi-Fi, Bluetooth, or Mobile Data on modern Android versions; ULTRON opens the respective official Settings screen instead.
- **Sinhala TTS Voice Data**: Availability of natural Sinhala TTS depends on the device's installed TTS engine (e.g., Speech Services by Google). ULTRON detects missing Sinhala voices and shows a clear Sinhala fallback notice.
- **Lock Screen Security**: ULTRON never bypasses PIN, password, pattern, fingerprint, or face unlock. Limited notification controls are offered while locked.
- **WhatsApp / SMS Safety**: Messages are prepared in the official app for user review before sending rather than bypassing app security or accessibility policies.

## Required Configuration
- Firebase project provisioned automatically (`gen-lang-client-0986826635`).
- On real devices, install Sinhala voice pack under *Settings → Accessibility / System → Text-to-Speech → Speech Services by Google* for spoken Sinhala responses.
- For best background reliability on Xiaomi/Samsung/Oppo/Vivo devices, follow the OEM battery guidance displayed inside the app's **අවසර සහ ගැළපුම** screen.

## Incomplete / Future Enhancements (Stage 2 Ideas)
- Optional on-device ML/Porcupine/Vosk wake-word binary integration for true offline acoustic hotword spotting.
- Live Gemini audio streaming / multimodal camera vision Q&A.
- Home-screen Glance widget for one-tap ULTRON voice launch.
- Multi-turn local Room cache for offline history browsing when disconnected.

## Testing Status
- Local unit tests for `OfflineCommandProcessor` added (`OfflineCommandProcessorTest.kt`).
- Firestore security rules unit test suite written (`firestore.test.js`).
- Build verified via `compile_applet`.
