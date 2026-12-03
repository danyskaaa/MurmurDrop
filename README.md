<p align="center">
  <img src="docs/assets/hero-showcase.svg" alt="MurmurDrop: speak naturally, drop clean text anywhere. An Android phone shows the recording overlay with a timer strip and dots, and the cleaned-up sentence in the message box." width="100%">
</p>

<h1 align="center">MurmurDrop</h1>

<p align="center">
  <b>Speak naturally, drop clean text anywhere.</b><br>
  A floating voice overlay for Android: talk in any app, Groq Whisper transcribes,<br>
  and Groq or Gemini cleans it up into punctuated text in the field you're typing in.
</p>

<p align="center">
  <a href="https://danyskaaa.github.io/MurmurDrop/"><b>Live demo</b></a> ·
  <a href="#features">Features</a> ·
  <a href="#usage-stats">Usage stats</a> ·
  <a href="#getting-started">Getting started</a> ·
  <a href="#android">Android</a>
</p>

<p align="center">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.0-2563EB?logo=kotlin&logoColor=white">
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack_Compose-Material_3_Expressive-2563EB?logo=jetpackcompose&logoColor=white">
  <img alt="AccessibilityService" src="https://img.shields.io/badge/AccessibilityService-text_insertion-0F172A">
  <img alt="Groq" src="https://img.shields.io/badge/Groq-Whisper_STT_%2B_LLM-0F172A">
  <img alt="Gemini API" src="https://img.shields.io/badge/Gemini_API-cleanup-0F172A">
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-0E9F6E?logo=android&logoColor=white">
</p>

## Features

| | |
| --- | --- |
| **Works in any app** | In a text field the bubble is a mic button; everywhere else it shrinks to a dot you can ignore. |
| **Shows it's listening** | One clear drop of glass that bends the screen behind it, with a glowing horizon, with the timer under it, ripples with your voice, and parts into a few lobes that merge back when you drag it. Room noise keeps it calm. |
| **Cleans up what you said** | Ums go, punctuation appears, and your custom vocabulary is spelled right. |
| **Keeps your emphasis** | Say a word noticeably louder and it comes back in CAPS. |
| **Drops text in place** | The accessibility service inserts it into the focused field. If a field refuses, it's on your clipboard. |
| **Tap or hold** | Tap the mic and tap the sphere when you're done (5 seconds of silence also finishes), or hold the mic while you talk. Drag the sphere anywhere; pull it straight down until it turns red, or flick it down, to cancel. |
| **Moves out of the way** | Drag the mic anywhere; it springs to the nearest edge. |
| **Counts your progress** | Words spoken, time recorded and your streak of days in a row, for All time or This week. Stored only on your phone. |

<p align="center">
  <img src="docs/assets/overlay-states.svg" alt="Overlay states: docked dot, mic button, recording with the timer strip, dragging" width="100%">
</p>

Try all of these on the [live demo](https://danyskaaa.github.io/MurmurDrop/#tour): play the four-chapter tour, or take over with **Start recording**, **Loud voice (CAPS)**, **Drag / Morph** and **Confirm** to drop the text into the chat box.

## Usage stats

The main screen has a **Your dictation** card with an **All time / This week** toggle:

- **Words spoken** in finished dictations (cancelled recordings never count)
- **Recording time**, formatted like `42s`, `4m 15s` or `1h 12m`
- **Streak**: consecutive days with at least one dictation, with your best streak
- **This week**: the last 7 days, with a bar per day

Stats live in a local DataStore file, separate from settings and API keys. There is no analytics of any kind. ([See it on the site](https://danyskaaa.github.io/MurmurDrop/#stats).)

## How it works

```
 mic ──► MediaRecorder (m4a) ──► Groq Whisper ──────────► Groq or Gemini cleanup ──► accessibility service ──► focused field
            │                     whisper-large-v3-turbo    openai/gpt-oss-120b                           (clipboard fallback)
            │                                               gemini-flash-latest
            └─► level meter ──► water sphere + loud-word timeline ──► CAPS
```

| Part | Where |
| --- | --- |
| Floating overlay (Compose in a `WindowManager` window, spring physics, water sphere) | `ui/overlay/` |
| Foreground service: recording, pipeline, overlay state | `service/OverlayForegroundService.kt` |
| Text insertion and focused-field detection | `service/TextInjectionAccessibilityService.kt` |
| Groq and Gemini clients, cleanup prompt | `data/remote/`, `domain/prompt/` |
| Settings screen (own Drop design system) | `ui/settings/` |
| Level metering and CAPS detection (unit-tested) | `domain/audio/`, `domain/text/` |

## Android

<img align="right" src="docs/assets/settings-ui.svg" alt="MurmurDrop settings screen" width="270">

One calm settings page of grouped rows, each with a single line of status:

- **Floating mic** switch that tells you what's still missing
- **Permissions:** Microphone, Display over other apps, Accessibility service
- **API keys** for Groq and Gemini, each with a **Test** button
- **Speech & cleanup:** Whisper model, cleanup provider and model, cleanup style
- **Writing:** loud words in CAPS (with sensitivity), custom vocabulary
- **Overlay:** accent color for the mic and the visualizer

Keys are stored with `EncryptedSharedPreferences` (AES-256, master key in the Android Keystore) and are sent only to Groq or Google.

**Stack:** Kotlin 2.0, Jetpack Compose with Material 3, minSdk 26 / targetSdk 35, Retrofit + OkHttp, kotlinx.serialization, DataStore, AndroidX Security.

<br clear="right">

## Getting started

### 1. Get the API keys (free)

- **Groq** (required): create a key at [console.groq.com/keys](https://console.groq.com/keys). It covers both transcription and cleanup.
- **Gemini** (optional): to clean up with Gemini instead, create a key at [aistudio.google.com/apikey](https://aistudio.google.com/apikey).

Both free tiers are plenty for personal dictation.

### 2. Build and install

You need JDK 17 and the Android SDK (Android Studio installs both).

```bash
git clone https://github.com/danyskaaa/MurmurDrop.git
cd MurmurDrop
./gradlew assembleDebug          # Windows: gradlew.bat assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Or open the folder in Android Studio and press **Run**. Unit tests: `./gradlew testDebugUnitTest`.

### 3. Turn it on

1. Open MurmurDrop, expand **Groq** under API keys, paste the key and press **Test**.
2. Allow **Microphone** and **Display over other apps**.
3. Turn on the **MurmurDrop text input** accessibility service. On Android 13+, if it's greyed out ("Restricted setting"), open App info → ⋮ → Allow restricted settings first.
4. Switch on **Floating mic**, tap into any text field, and tap the mic.

## Privacy

Audio is recorded to the app's cache, sent to Groq for transcription, and deleted. The transcript goes to the cleanup provider you chose. The accessibility service reads only the focused input field to insert text. While you record, it also takes pictures of the screen so the glass sphere can bend what is behind it; they stay in memory and are never saved or sent. Windows that apps protect from screenshots are never captured.

## Website

The demo site lives in [`docs/`](docs/) and is served by GitHub Pages from the `main` branch, `/docs` folder: [danyskaaa.github.io/MurmurDrop](https://danyskaaa.github.io/MurmurDrop/).
