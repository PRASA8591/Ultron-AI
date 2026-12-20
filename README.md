# ULTRON – Universal Android Personal AI Assistant

ULTRON is a Sinhala-first native Android personal AI assistant built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Firebase AI Logic (Gemini)**, **Cloud Firestore**, **Google Sign-In (Credential Manager)**, and **official Android system APIs**.

## Key Capabilities
- **Sinhala, English & Mixed Commands**: Natural conversation and structured tool calling powered by Gemini (`gemini-4-hydrogen` with automatic `gemini-3.5-flash-lite` failover).
- **Floating Red ULTRON Orb**: Draggable overlay above other apps with 5 animated states (`IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `ERROR`).
- **Privacy-First Wake-Word**: Local `"Hey ULTRON"` / `"ULTRON"` detection inside an explicit foreground service with pause/resume/stop notification controls. No continuous audio streaming to the cloud.
- **Safe Phone & Messaging Controls**: Open apps, flashlight, volume, brightness, battery info, date/time, settings shortcuts, web search, contact search, confirmed calling, and user-reviewed WhatsApp/SMS intents.
- **Personal Memory & Custom Commands**: View, edit, add, delete, and toggle user-approved preferences and voice shortcuts stored securely per user in Firestore.
- **Offline Basic Mode**: Core local commands work without internet connectivity.
- **Universal Device Compatibility**: Android version detection, TTS/STT capability checks, and OEM battery guidance for Samsung, Xiaomi/Redmi, Oppo/Realme, Vivo, and Pixel devices.

## Firebase & AI Logic Setup
ULTRON uses **Firebase AI Logic** with **Firebase App Check** — no `GEMINI_API_KEY` is embedded in the APK.
- `app/google-services.json` and `app/src/main/res/values/firebase_applet_config.xml` hold the provisioned project configuration.
- `firestore.rules` enforces strict per-user isolation across `/users/{uid}`, `/conversations`, `/memories`, and `/commands`.

## Build & Run
1. Open the project in Android Studio (or build in AI Studio).
2. Debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```
3. Unit Tests:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
4. Release Signing: Configure your upload keystore via environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) and run `./gradlew :app:assembleRelease`.

## Security Notice
- ULTRON never executes arbitrary shell commands or AI-generated code.
- ULTRON never bypasses Android lock screens, PINs, passwords, or biometric authentication.
- Sensitive actions (calls, WhatsApp, SMS) always require explicit user confirmation/review.
