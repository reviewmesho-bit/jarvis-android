# JARVIS — Android Voice Assistant

A Tony Stark–style voice assistant for Android: tap the glowing arc reactor, speak,
and JARVIS answers with ChatGPT's voice and a dry British butler's manners.

Built with plain Kotlin and the Android framework — no third-party libraries.

## What it does

- **Arc reactor UI** — a custom-drawn, animated cyan core that pulses with your voice
  (slow idle pulse, fast spin while thinking, bright while speaking).
- **Voice in** — Android's speech recognizer (partial results shown live as you talk).
- **Voice out** — Android text-to-speech in a British voice.
- **Hands-free conversation** — flip the `HANDS-FREE` toggle at the bottom and JARVIS
  listens again automatically after every reply; tap the core to stop the loop.
- **Brain** — the OpenAI Chat Completions API with a JARVIS system prompt and
  conversation memory (last 20 messages).
- **Settings** — tap `SETTINGS` in the top-right to paste your OpenAI API key and pick
  a model (default `gpt-4o-mini`). The key is stored only on the device.

## Install the APK

1. Open the repository's **Actions** tab and pick the latest **Build APK** run.
2. Download the `jarvis-debug-apk` artifact and unzip it.
3. Copy `app-debug.apk` to your phone and install it (allow installs from unknown sources).
4. Open the app, tap `SETTINGS`, paste an OpenAI API key, save, then tap the reactor.

## Build locally

```bash
gradle :app:assembleDebug
# or, with the wrapper:  ./gradlew :app:assembleDebug
# output: app/build/outputs/apk/debug/app-debug.apk
```

Requires JDK 17, Android SDK 34 and Gradle 8.7+.

## Notes

- The speech recognizer uses the Google app / Speech Services by Google on the phone.
  If recognition is unavailable, install that from the Play Store.
- The debug APK is signed with the debug key, fine for personal sideloading.
- Fan project: not affiliated with Marvel, Disney or OpenAI.
