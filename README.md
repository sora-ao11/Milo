# MILO — Gemini Android App

A fresh native Android project. This project intentionally does **not** include Qwen, llama.kt, a local model download, or Android NDK build steps. MILO uses the Gemini Developer API online.

## Requirements
- Android Studio with JDK 17 support, or GitHub Actions
- Internet access
- A Gemini API key from https://aistudio.google.com/app/apikey

## Build with GitHub Actions (phone-friendly)
1. Create a **new** GitHub repository, for example `Milo-Gemini`.
2. Extract this ZIP on your device/computer.
3. Upload the extracted project contents (including the hidden `.github` folder) to the new repository. If using GitHub's web editor, create `.github/workflows/build.yml` with the included workflow contents.
4. Open the repository's **Actions** tab. The workflow builds the debug APK automatically after upload. You can also choose **Build MILO APK → Run workflow**.
5. Open the completed workflow run, go to **Artifacts**, and download `MILO-debug-apk`.
6. Extract the artifact ZIP and install `app-debug.apk` on your Android phone.

## First launch
1. Open MILO.
2. Get a Gemini API key from Google AI Studio.
3. Tap Settings and paste your key, then Save.
4. Speak Malay using the microphone or type a message.

## Notes
- The app interface is English. Speech recognition is requested in `ms-MY`; actual recognition quality also depends on the Android speech-recognition service installed on the phone and may require internet.
- Text-to-speech requests the `ms-MY` voice. If your phone does not have a Malay voice installed, Android may use a fallback or may not speak until a voice is installed in system Text-to-speech settings.
- Gemini free-tier access has usage limits and can change. It is not unlimited. Check Google AI Studio's Usage and Limits page.
- The API key is entered on the phone and stored in the app's private preferences; it is not committed to this repository. A key used by a mobile client can still potentially be extracted from a rooted/compromised device. Use a key restricted to the Gemini API, monitor usage, and rotate it if exposed. For a public production app, use a protected backend or Firebase AI Logic with App Check.
- No APK is included in this source ZIP; GitHub Actions builds it for you.
