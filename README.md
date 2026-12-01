# JARVIS v3 – Android voice assistant

This repository contains the JARVIS v2 source adapted as the JARVIS v3 build target.

Say **"Hey Jarvis"**, **"Hi Jarvis"** or just **"Jarvis"** → beep → speak your command (English / Hindi / Hinglish).

- Wake word runs offline with Vosk.
- Commands use Android SpeechRecognizer.
- Commands are executed by the Kotlin command processor.
- Package: `com.faishal.jarvis`.
- Release APK is debug-signed for personal installation.

## Build

Open GitHub Actions and run **Build JARVIS v3 APK**, or push to main.

The workflow:
1. Uses Java 17.
2. Downloads the Vosk small English model.
3. Builds the release APK.
4. Verifies APK signature and zip alignment.
5. Uploads `JARVIS-v3-apk`.

## Phone setup

1. Install `app-release.apk`.
2. Grant microphone, contacts, phone and notification permissions.
3. Enable Accessibility for JARVIS.
4. Allow display over other apps.
5. Disable battery optimization if needed.
6. Tap START JARVIS.

On Android 13+, restricted settings may need to be allowed before Accessibility can be enabled. On Android 14+, after a reboot, open the app and tap START again.

## Commands

Examples include:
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
