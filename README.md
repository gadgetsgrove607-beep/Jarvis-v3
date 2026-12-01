# JARVIS v3 – Android voice assistant

Say **"Hey Jarvis"**, **"Hi Jarvis"** or just **"Jarvis"** → beep → speak your command (English / Hindi / Hinglish).

- Wake word runs offline with Vosk.
- Wake recognition uses the small Indian-English Vosk model and a short wake-phrase grammar.
- The app logs recognised wake text as `heard:` lines.
- **Extra wake phrases** can be added from the Log when the recognizer consistently hears a specific variant.
- Commands use Android SpeechRecognizer.
- Commands are executed by the Kotlin command processor.
- Package: `com.faishal.jarvis`.
- Release APK is debug-signed for personal installation.

## Build

Open GitHub Actions and run **Build JARVIS v3 APK**, or push to main.

The workflow uses Java 17, downloads the Vosk small Indian-English model, builds the release APK, verifies it, and uploads `JARVIS-v3-apk`.

## Phone setup

1. Install `app-release.apk`.
2. Grant microphone, contacts, phone and notification permissions.
3. Enable Accessibility for JARVIS.
4. Allow display over other apps.
5. Disable battery optimization if needed.
6. Tap START JARVIS.

On Android 13+, restricted settings may need to be allowed before Accessibility can be enabled. On Android 14+, after a reboot, open the app and tap START again. The first start may take a few seconds while the voice model is unpacked.

## Wake-word tuning

Say **"Hey Jarvis"** or **"Jarvis"** from about 30 cm away.

If the Log shows lines such as `heard: god of his` or `heard: head out of his` when you say Jarvis, copy only the phrases you actually see and put them into **Extra wake phrases**, separated by commas. Save settings, then tap STOP and START.

Do not add common phrases just because they sound similar; that can create false wake-ups.

## Commands

Examples:
- `Chrome kholo`
- `Google par PCMFlash search karo`
- `YouTube par arijit singh gana chalao`
- `Call Rahul`
- `torch on`
- `volume badhao`
- `5 minute ka timer`
- `back`, `home`, `recents`, `notifications`, `screenshot`, `lock screen`
- `scroll down`, `scroll up`
- `click Settings`
- `type hello`

Optional Gemini integration is available from the app settings. Without a Gemini key, unknown requests fall back to Google search.
