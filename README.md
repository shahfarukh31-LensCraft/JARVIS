# J.A.R.V.I.S. — Native Android Project (Kotlin + Jetpack Compose)

This repository is a complete, buildable native Android Studio project for the **JARVIS** AI assistant (package: `com.aistudio.jarvis.s23xvk`).

## Included Features
- **Black & Gold Iron Man HUD**: Animated Jetpack Compose `Canvas` Arc Reactor, OLED dark theme, custom bundled Google Fonts (`Chakra Petch`, `Space Grotesk`, `JetBrains Mono`), and custom adaptive launcher icon.
- **Voice Assistant & Wake Word**: Android `SpeechRecognizer` + `TextToSpeech` with `"JARVIS"` / `"जार्विस"` wake word matching, live audio RMS feedback, and natural voice tuning (rate, pitch, device voice picker).
- **Hindi & English Support**: `AUTO`, `ENGLISH` (`en-IN`), and `HINDI` (`hi-IN`) modes with Hinglish detection.
- **Secure Gemini AI Integration**: Uses **Firebase AI Logic** (`gemini-4-hydrogen` with automatic failover to `gemini-3.5-flash-lite`) and **Firebase App Check** — no `GEMINI_API_KEY` is hardcoded or bundled in the APK.
- **Memory & Preferences**: Google Sign-In via Jetpack Credential Manager + per-user isolated Cloud Firestore sync (`/users/{uid}/messages` and `/users/{uid}/preferences/profile`).
- **Modular Architecture**: Plug-in `JarvisModule` + `ModuleRegistry` (`AppLauncherModule`, `DeviceSettingsModule`, `BilingualVoiceModule`, `SystemDiagnosticsModule`).
- **Background & Lock Screen Support**: Android 14+ `microphone` Foreground Service (`JarvisForegroundService`) and toggleable Lock Screen HUD mode.

---

## Step 1: Export Project as ZIP (or Build APK Directly)
1. In **AI Studio**, open the top-right **Settings / Export** menu.
2. Choose **Download / Export as ZIP** (or use **Generate APK / AAB** directly if you just want the pre-built APK without Android Studio).
3. Extract the downloaded ZIP to a folder without spaces (for example `C:\Projects\Jarvis` or `~/Projects/Jarvis`).

---

## Step 2: Prepare `debug.keystore` (Important for Google Sign-In)
The project's `debug` build type uses `debug.keystore` at the project root so the APK signing SHA-1 matches the fingerprint registered in Firebase for Google Sign-In.

If `debug.keystore` is not already in the extracted root folder, decode it from `debug.keystore.base64`:

- **macOS / Linux (Terminal in project root):**
  ```bash
  base64 -d debug.keystore.base64 > debug.keystore
  ```
- **Windows (PowerShell in project root):**
  ```powershell
  [IO.File]::WriteAllBytes("debug.keystore", [Convert]::FromBase64String((Get-Content -Raw "debug.keystore.base64")))
  ```

---

## Step 3: Open & Sync in Android Studio
1. Open **Android Studio** (latest stable version recommended).
2. Click **Open** and select the extracted `Jarvis` root folder (the folder containing `settings.gradle.kts`).
3. Confirm Android Studio uses **JDK 17 or 21** (`Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK`).
4. Wait for **Gradle Sync** to finish automatically. Android Studio will download any missing SDK/Gradle dependencies and generate `local.properties` automatically (do not commit `local.properties`).

---

## Step 4: Build the Installable APK

### Option A — Android Studio GUI (Easiest)
1. From the top menu, click **Build → Generate App Bundles or APKs → Generate APKs** (or **Build → Build Bundle(s) / APK(s) → Build APK(s)**).
2. When finished, click **locate** in the notification popup.
3. Your installable debug APK will be at:
   ```
   app/build/outputs/apk/debug/app-debug.apk
   ```

### Option B — Command Line (Debug APK)
- **macOS / Linux:**
  ```bash
  chmod +x gradlew
  ./gradlew :app:assembleDebug
  ```
- **Windows (CMD / PowerShell):**
  ```powershell
  .\gradlew.bat :app:assembleDebug
  ```
The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

### Option C — Signed Release APK (For Distribution)
1. In Android Studio, click **Build → Generate Signed App Bundle or APK…**.
2. Select **APK → Next**.
3. Create a new keystore (or select your existing `.jks` upload key) and choose the **release** build variant.
4. Note: If you create a new signing keystore for Google Sign-In in release builds, add its SHA-1 & SHA-256 fingerprints in the Firebase Console under **Project Settings → Your Android App (`com.aistudio.jarvis.s23xvk`)**, and configure a reCAPTCHA Enterprise site key in `app/src/main/res/values/firebase_applet_config.xml`.

---

## Step 5: Install on Samsung Galaxy S23
1. Copy `app-debug.apk` to your phone (USB cable, Google Drive, or Quick Share), **or** connect via USB with **USB Debugging** enabled and click **Run ▶** in Android Studio.
2. On the phone, tap `app-debug.apk` and allow **Install unknown apps** when prompted.
3. After launching **Jarvis**, see `SETUP_GUIDE.md` (or **System → View Setup & Limitations** inside the app) to enable Microphone, Notifications, One UI **Unrestricted Battery**, and **Hindi/English** offline voice packs.

---

## Key Project Structure
```text
├── app/
│   ├── build.gradle.kts              # Dependencies, SDK & signing config
│   ├── google-services.json          # Firebase project config (com.aistudio.jarvis.s23xvk)
│   ├── proguard-rules.pro            # Keep rules for Firestore models
│   └── src/main/
│       ├── AndroidManifest.xml       # Permissions, queries & Foreground Service
│       ├── java/com/example/
│       │   ├── MainActivity.kt       # App Check, Auth gating & adaptive Navigation
│       │   ├── JarvisViewModel.kt    # State, Firestore sync, Gemini & voice routing
│       │   ├── auth/                 # Credential Manager Google Sign-In
│       │   ├── data/                 # Models, Firestore & Gemini AI Logic repos
│       │   ├── firebase/             # App Check & structured error logging
│       │   ├── modules/              # Modular plugin system (Apps, Settings, Telemetry)
│       │   ├── service/              # Background microphone Foreground Service
│       │   ├── ui/                   # Arc Reactor HUD, Memory, Modules, System, Auth
│       │   └── voice/                # Wake word detector, SpeechRecognizer & TTS
│       └── res/
│           ├── drawable/             # Custom launcher icon & HUD artwork
│           ├── font/                 # Bundled Chakra Petch, Space Grotesk, JetBrains Mono
│           ├── mipmap-*/             # Adaptive & legacy PNG launcher icons
│           └── values/               # Strings, colors, theme & Firebase resource IDs
├── gradle/
│   ├── libs.versions.toml            # Version catalog
│   └── wrapper/                      # Gradle 9.3.1 wrapper jar & properties
├── gradlew / gradlew.bat             # Cross-platform Gradle launchers
├── build.gradle.kts / settings.gradle.kts
├── firebase.json / firestore.rules / firestore.test.js
├── SETUP_GUIDE.md                    # Galaxy S23 post-install setup & limitations
└── README.md                         # This build & export guide
```
