# J.A.R.V.I.S. for Samsung Galaxy S23 — Setup & Architecture Guide

## What Works Out of the Box
1. **Iron Man Black & Gold HUD**: OLED obsidian theme, custom bundled fonts (`Chakra Petch`, `Space Grotesk`, `JetBrains Mono`), and a live Jetpack Compose `Canvas` Arc Reactor core reacting to voice RMS energy.
2. **Secure Gemini AI Integration (Zero API Keys)**: Powered by **Firebase AI Logic** (`gemini-4-hydrogen` with automatic failover to `gemini-3.5-flash-lite`) protected by **Firebase App Check**. No `GEMINI_API_KEY` is stored or bundled inside the APK.
3. **Custom Wake Word (`JARVIS`)**: Matches English (`jarvis`, `hey jarvis`, `ok jarvis`) and Devanagari Hindi (`जार्विस`, `जर्विस`, `हे जार्विस`), plus extracts inline commands immediately (e.g., `"JARVIS open YouTube"`).
4. **Hindi & English Voice Engine**: Uses Android `SpeechRecognizer` and `TextToSpeech` with `AUTO`, `ENGLISH`, and `HINDI` modes, audio focus management, selectable device voices, and pitch/rate tuning.
5. **Cloud Memory & Preferences**: Secured with Google Sign-In via Jetpack Credential Manager and per-user isolated Cloud Firestore collections (`/users/{uid}/messages` and `/users/{uid}/preferences/profile`).
6. **Real Phone Controls & App Launcher**:
   - Launches installed apps via compliant `<queries>` package visibility (no `QUERY_ALL_PACKAGES`).
   - Flashlight torch (`CameraManager`), Volume (`AudioManager`), Alarms/Timers (`AlarmClock`), and official Android Settings Panels (Wi-Fi, Bluetooth, Display, DND, Airplane mode).
   - Live telemetry (Battery %, Charging, RAM, Free Storage, Network, Device Model).
7. **Background Operation**: Includes an Android 14+ compliant `microphone` Foreground Service (`JarvisForegroundService`) with persistent notification and Stop/Open actions.
8. **Modular Architecture**: Implement `JarvisModule` and register it in `ModuleRegistry` to add new voice capabilities cleanly.
9. **Easy Update Mechanism**: Play-policy compliant `Update Manager` displaying app version, module manifest status, and Store listing action (no dynamic `.dex`/`.apk` sideloading).

## Samsung Galaxy S23 Post-Install Checklist
1. **Grant Microphone & Notifications** inside the **System** tab.
2. **Disable One UI Battery Throttling**: System tab → **S23 Battery Optimization → Open** → Battery → **Unrestricted**.
3. **Install High-Quality Hindi & English Voices**: Settings → General management → Text-to-speech output → Preferred engine → Google Speech Services → download **Hindi (India)** and **English (India)** voice packs.

## Features Requiring Additional SDK / OS Integration
- **Ultra-Low-Power Screen-Off DSP Wake Word**: Android `SpeechRecognizer` requires active CPU/microphone foreground service. For battery-friendly always-on screen-off `"JARVIS"` detection, integrate an offline wake-word engine (such as Picovoice Porcupine or openWakeWord with a custom `.ppn`/`.onnx` `"JARVIS"` model) behind the existing `WakeWordEngine` path.
- **Lock Screen Restrictions**: Android allows displaying the JARVIS HUD over the lock screen (`setShowWhenLocked`), but requires biometric/PIN unlock before opening protected apps or changing sensitive system settings.
- **Direct Silent Toggles (Wi-Fi / Mobile Data / Brightness)**: Restricted by Android 10+ security policies. JARVIS uses official `Settings.Panel` sheets instead; silent brightness requires `WRITE_SETTINGS` user approval.
- **Publishing Updates**: Release signed AAB builds via Google Play Console or Firebase App Distribution (never dynamic code execution at runtime).
