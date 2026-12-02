<p align="center">
  <img src="docs/assets/icon.svg" width="72" height="72" alt="MurmurDrop icon">
</p>

<h1 align="center">MurmurDrop</h1>

<p align="center">
  A floating dictation mic for Android. Talk in any app, and clean, punctuated text drops into the field you're typing in.<br>
  <a href="https://danyskaaa.github.io/MurmurDrop/"><strong>Try the live demo</strong></a>
</p>

<p align="center">
  <img src="docs/assets/hero-mockup.svg" alt="MurmurDrop recording over a chat app, with the cleaned-up sentence dropped into the message box" width="900">
</p>

## What it does

- **Works in any app.** A small bubble sits on the edge of the screen. In a text field it becomes a mic button; elsewhere it shrinks to a dot.
- **Shows you're being heard.** While you talk, a strip with the timer runs between ✓ and ✕, and sharp dots radiate from it with your voice. Quiet room noise keeps them still.
- **Cleans up what you said.** Groq Whisper transcribes; an LLM removes ums, fixes punctuation and spells your custom vocabulary right.
- **Keeps emphasis.** Say a word noticeably louder and it comes back in CAPS.
- **Drops the text in place.** The accessibility service inserts it into the focused field. If a field refuses, it's on your clipboard.
- **Gets out of the way.** Drag the bubble anywhere; while recording it folds into a line between two dots and springs to the nearest edge.

<p align="center">
  <img src="docs/assets/overlay-states.svg" alt="Overlay states: docked dot, mic button, recording with timer strip, dragging" width="900">
</p>

## The settings screen

<img align="right" src="docs/assets/settings-ui.svg" alt="MurmurDrop settings screen" width="280">

One page of grouped rows, each with a single line of status:

- **Floating mic** switch, with what's still missing spelled out
- **Permissions:** Microphone, Display over other apps, Accessibility service
- **API keys** for Groq and Gemini, each with a Test button
- **Speech & cleanup:** Whisper model, cleanup provider and model, cleanup style
- **Writing:** loud words in CAPS (with sensitivity), custom vocabulary
- **Overlay:** accent color for the mic and the visualizer

Keys are stored with `EncryptedSharedPreferences` (AES-256, master key in the Android Keystore) and are sent only to Groq or Google.

<br clear="right">

## How it works

```
 mic ──► MediaRecorder (m4a) ──► Groq Whisper ──► Groq or Gemini cleanup ──► accessibility service ──► focused field
            │                     whisper-large-v3-turbo   openai/gpt-oss-120b                          (clipboard fallback)
            └─► level meter ──► dot visualizer + loud-word timeline ──► CAPS          or gemini-flash-latest
```

| Part | Where |
| --- | --- |
| Floating overlay (Compose in a `WindowManager` window, spring physics, drag morph) | `ui/overlay/` |
| Foreground service: recording, pipeline, overlay state | `service/OverlayForegroundService.kt` |
| Text insertion and focused-field detection | `service/TextInjectionAccessibilityService.kt` |
| Groq and Gemini clients, cleanup prompt | `data/` |
| Settings screen (Material 3) | `ui/settings/` |
| Level metering and CAPS detection (unit-tested) | `domain/audio/` |

**Stack:** Kotlin 2.0, Jetpack Compose with Material 3, Android 8.0+ (minSdk 26, targetSdk 35), Retrofit + OkHttp, kotlinx.serialization, DataStore, AndroidX Security.

## Set up

### 1. Get the API keys (free)

- **Groq** (required): create a key at [console.groq.com/keys](https://console.groq.com/keys). It covers both transcription and cleanup.
- **Gemini** (optional): if you'd rather clean up with Gemini, create a key at [aistudio.google.com/apikey](https://aistudio.google.com/apikey).

Both have free tiers that are plenty for personal dictation.

### 2. Build and install

You need JDK 17 and the Android SDK (Android Studio installs both).

```bash
git clone https://github.com/danyskaaa/MurmurDrop.git
cd MurmurDrop
./gradlew assembleDebug          # Windows: gradlew.bat assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Or open the folder in Android Studio and press Run.

### 3. Turn it on

1. Open MurmurDrop, expand **Groq** under API keys, paste the key and press **Test**.
2. Allow **Microphone** and **Display over other apps**.
3. Turn on the **MurmurDrop text input** accessibility service. On Android 13+, if it's greyed out ("Restricted setting"), open App info → ⋮ → Allow restricted settings first.
4. Switch on **Floating mic**, tap into any text field, and tap the mic.

Run the unit tests with `./gradlew testDebugUnitTest`.

## Privacy

Audio is recorded to the app's cache, sent to Groq for transcription, and deleted. The transcript goes to the cleanup provider you chose. The accessibility service reads only the focused input field to insert text; it does not collect or store screen content.

## Website

The demo site lives in [`docs/`](docs/) and is served by GitHub Pages from the `main` branch, `/docs` folder.
