# Alpha — Personal Local-First AI Assistant

**Alpha** is a personal, local-first AI assistant designed for **Android 12+ (Kotlin + Jetpack Compose)** alongside a lightweight **Windows Desktop Companion (Python)**. It prioritizes privacy, low power consumption, and offline execution—connecting to Gemini online via Firebase AI Logic only when explicitly enabled or requested.

---

## Key Features

### Android App (`app/`)
- **Local-First & Low Power**: Runs strictly offline by default using an on-device intent engine (`LocalAssistantEngine`), Room database, DataStore preferences, and native Android APIs.
- **Optional Hybrid Online Mode**: Escalate open-ended questions to Gemini via Firebase AI Logic when **Hybrid Online** mode is turned on or when you tap **Ask Gemini Online**.
- **Hands-Free "Alpha" Wake Listening (Lock Screen Ready)**: Background foreground-service listener (`WakeListenService`) that responds *only* when `"Alpha"` is spoken—silently ignoring all other speech—and wakes the screen to respond.
- **Floating Push-to-Talk Button**: System-wide draggable overlay (`FloatingAssistService`) accessible from anywhere on the phone.
- **Native Alarms, Timers & Reminders**: Uses the device's Clock app (`AlarmClock` intents) and `AlarmManager` notifications with `BOOT_COMPLETED` rescheduling.
- **Open Installed Apps**: Launch apps locally by voice or text (e.g., *"Open Camera"*, *"Open YouTube"*, *"List apps"*).
- **Phone Calling & Dialer**: Call contacts by name (`READ_CONTACTS`), place direct calls (`CALL_PHONE`), or open the dialer (`ACTION_DIAL`) with spoken numbers.
- **Custom Voice Shortcuts**: Create 1–3 word personal triggers for reminders, opening apps, calling contacts, or running AI prompts.
- **Pitch-Black High-Contrast UI**: Material 3 dark theme (`#000000` background, neutral dark surfaces, pure white text, crisp `#00E5FF` cyan accents) with animated voice orb/waveform motion graphics and optional Android 12+ wallpaper dynamic color.

### Windows Desktop Companion (`windows_companion/`)
- Animated black-and-cyan **Alpha** character popup anchored to the corner of your Windows desktop.
- Strict **"Alpha"-only** voice wake trigger that ignores unrelated speech.
- Launches Windows apps/Start Menu shortcuts, opens system settings, sets timers & reminders, checks time/battery, and speaks replies offline.

---

## Tech Stack

- **Android**: Kotlin, Jetpack Compose, Material 3, Navigation Compose, Room (KSP), DataStore Preferences, Kotlin Coroutines & Flow, Android `SpeechRecognizer` / `TextToSpeech`, `AlarmManager`, Firebase AI Logic + App Check.
- **SDK Targets**: `minSdk = 31` (Android 12+), `targetSdk = 36`, Java 11.
- **Windows Companion**: Python 3.10+, Tkinter, `SpeechRecognition`, `PyAudio`, `pyttsx3`, `psutil`.

---

## Project Structure

```text
.
├── app/
│   └── src/main/java/com/example/
│       ├── MainActivity.kt                  # App entry, permissions, lock-screen wake handling & navigation
│       ├── AetherContainer.kt               # Lightweight dependency container
│       ├── ai/
│       │   ├── AppCheckInit.kt              # Firebase App Check setup
│       │   └── GeminiCloudRepository.kt     # Optional online Gemini streaming via Firebase AI Logic
│       ├── data/
│       │   ├── local/                       # Room entities, DAOs & database
│       │   └── preferences/                 # DataStore user preferences repository
│       ├── device/
│       │   └── PhoneActionsBridge.kt        # App discovery/launcher, contact lookup & dialer/call intents
│       ├── engine/
│       │   └── LocalAssistantEngine.kt      # Offline NLU engine for alarms, timers, apps, calls & math
│       ├── overlay/
│       │   └── FloatingAssistService.kt     # Floating Push-to-Talk overlay service
│       ├── reminder/
│       │   ├── PhoneAlarmBridge.kt          # Native Clock & system settings intents
│       │   ├── ReminderScheduler.kt         # Notification channels & AlarmManager scheduling
│       │   ├── ReminderAlarmReceiver.kt     # Reminder alert receiver
│       │   └── BootReceiver.kt              # Reschedules reminders after device reboot
│       ├── voice/
│       │   ├── AetherVoiceHelper.kt         # SpeechRecognizer & TextToSpeech wrapper
│       │   └── WakeListenService.kt         # Background "Alpha"-only wake listener service
│       └── ui/
│           ├── AetherViewModel.kt           # State management (StateFlow / MVVM)
│           ├── components/MotionGraphics.kt # Animated Alpha orb, loading card & voice waveform bars
│           ├── screens/                     # Assistant, Reminders/Alarms, Voice Shortcuts & Settings
│           └── theme/                       # Pitch-black Material 3 color scheme, shapes & typography
└── windows_companion/
    ├── alpha_desktop.py                     # Animated Windows Alpha character app
    ├── requirements.txt                     # Python dependencies
    ├── start_alpha.bat                      # One-click Windows launcher
    └── README.md                            # Windows setup & PyInstaller .exe guide
```

---

## How to Build & Run

### Android App (Android Studio)
1. Clone this repository or unzip the exported project.
2. Open the root folder in **Android Studio** (JDK 11+ / Gradle sync).
3. *(Optional for Hybrid Online Gemini)*: Create a Firebase project with **Firebase AI Logic** enabled, download your own `google-services.json`, and place it in `app/google-services.json`. Local Mode works fully without Firebase.
4. Connect an Android 12+ phone (or emulator) and click **Run** — or build a debug APK from the terminal:
   ```bash
   ./gradlew assembleDebug
   ```
   The APK will be generated at `app/build/outputs/apk/debug/app-debug.apk`.

### Windows Companion
1. Install **Python 3.10+** (with *"Add Python to PATH"* checked).
2. Open `windows_companion/` and double-click `start_alpha.bat`, or run:
   ```bat
   pip install -r requirements.txt
   python alpha_desktop.py
   ```
3. To bundle into a standalone `.exe`, see `windows_companion/README.md`.

---

## Permissions Used (Android)

| Permission | Purpose |
| :--- | :--- |
| `RECORD_AUDIO` | Push-to-Talk and optional `"Alpha"` wake listening |
| `FOREGROUND_SERVICE_MICROPHONE` | Background wake listening while screen is locked |
| `SYSTEM_ALERT_WINDOW` | Optional floating Push-to-Talk button |
| `SCHEDULE_EXACT_ALARM` / `SET_ALARM` | Native phone Clock alarms/timers & reliable local reminders |
| `POST_NOTIFICATIONS` | Reminder and wake-service notifications |
| `READ_CONTACTS` | Optional contact lookup to call by name |
| `CALL_PHONE` | Optional direct calling without extra tap (falls back to dialer if denied) |
| `RECEIVE_BOOT_COMPLETED` | Restore scheduled reminders after reboot |
| `INTERNET` / `ACCESS_NETWORK_STATE` | Used only in Hybrid Online mode or when tapping **Ask Gemini Online** |

---

## Saving to GitHub

If you exported this project as a ZIP, run the following inside the extracted folder:

```bash
git init
git add .
git commit -m "Initial commit: Alpha AI assistant"
git branch -M main
git remote add origin https://github.com/<your-username>/<your-repo>.git
git push -u origin main
```

> **Note**: Before pushing to a public repository, keep `.env`, `local.properties`, and keystores out of version control (already listed in `.gitignore`). If you prefer not to publish your own Firebase config, add `app/google-services.json` to `.gitignore` as well.
