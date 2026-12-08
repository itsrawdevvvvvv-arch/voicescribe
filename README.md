# VoiceScribe

On-device voice typing + audio → SRT subtitles, built around **OpenAI Whisper (whisper.cpp)**.
Dark glass UI, gradient bento cards and dot-matrix typography.

[![Build APK](https://github.com/itsrawdevvvvvv-arch/voicescribe/actions/workflows/android.yml/badge.svg)](https://github.com/itsrawdevvvvvv-arch/voicescribe/actions/workflows/android.yml)

## Download

**[⬇ app-debug.apk (25 MB)](https://github.com/itsrawdevvvvvv-arch/voicescribe/releases/latest/download/app-debug.apk)** · Android 9 (API 28)+ · arm64

1. Open the link on the phone and allow installing from unknown sources.
2. Launch VoiceScribe, tap the model banner and download a Whisper model.
   `Large v3 Turbo` (574 MB) is the default; `Small English` / `Base English` are the
   one-tap fallbacks for 3–4 GB phones.
3. Optional: Settings → paste a **Groq** or **OpenRouter** key to clean up hallucinations
   and force Hindi into Roman-script Hinglish.

No account, no audio upload. Only the transcript text is sent, and only if you add a key.

![Voice typing](docs/01-voice-typing.png)
![Audio to SRT](docs/02-audio-to-srt.png)
![Library](docs/03-library.png)

## What it does

| Screen | Purpose |
| --- | --- |
| **Voice typing** | Tap to dictate. Live dot-matrix timer, word count, model badge, copy transcript, auto-cleanup toggle. |
| **Audio → SRT** | Pick any audio/video file from the phone, choose **sentence captions** or **word-by-word** cues, convert on-device, share the `.srt`. |
| **Library** | Every generated `.srt` with duration, model, cue count. Re-share with one tap. |
| **Settings** | Groq/OpenRouter key + model, cleanup on/off, Hinglish vs Devanagari script, Whisper language hint, model manager. |

## How it works

- **Kotlin + Jetpack Compose**, min SDK 28, target SDK 35, single Activity, no navigation library.
- **whisper.cpp v1.7.4** compiled with the NDK (arm64, CPU only, `GGML_OPENMP=OFF`) and driven
  by a small JNI bridge.
- Live dictation: `AudioRecord` 16 kHz mono → float buffer → ~2.5 s windows → Whisper → text appended.
- File import: `MediaExtractor` + `MediaCodec` decode and resample to 16 kHz, then 45 s windows
  to keep RAM flat. Files over 25 minutes are truncated with a warning.
- **Word timings**: `token_timestamps = true`, so tokens come back with start/end times and are
  merged into words. Sentence mode groups words into ≤ 42-char / 2-line / ~6.5 s cues;
  word mode emits one cue per word.
- **AI cleanup** (optional): OpenAI-compatible chat completions, one numbered line per Whisper
  segment, timings preserved. Word counts are matched before replacements are accepted.
- Models are downloaded in-app to the files dir (mmap'ed), never bundled in the APK.

## Build

No Android toolchain is needed locally — GitHub Actions compiles everything:

```bash
git push origin master      # runs .github/workflows/android.yml
gh run watch                # follow the build
```

The workflow installs NDK `26.1.10909125` + CMake, fetches whisper.cpp v1.7.4 via CMake
`FetchContent`, builds `:app:assembleDebug` and uploads the APK artifact. Tag pushes
also publish it as a release asset.

`index.html` is the design prototype (also published on
[GitHub Pages](https://itsrawdevvvvvv-arch.github.io/voicescribe/)).

## Design language

- Background `#06050a` with soft violet/indigo glows.
- Glass cards: `rgba(255,255,255,.09) → .03` gradient + `1px` hairline + inner top highlight.
- Accent cards: violet→magenta hero, royal blue, ember orange.
- Dot-matrix numerals/waveforms (sampled glyphs, stable per-pixel jitter), drawn on Canvas.
- Rounded geometry: phone 49 px, hero 32 px, bento 24 px, pills 100 px.

## Status

- [x] UI prototype (approved)
- [x] Android project scaffold + CI APK build
- [x] whisper.cpp NDK integration (word-level timestamps)
- [x] Live dictation screen
- [x] Audio → SRT conversion (sentence + word-by-word)
- [x] Library + share/export
- [x] Model manager (turbo / small.en / base.en / tiny.en)
- [x] Groq + OpenRouter cleanup with Hinglish output
- [ ] Share-sheet / keyboard extension for system-wide voice typing

## Roadmap

- Quick Settings tile + share target so other apps can dictate into VoiceScribe.
- Word-level karaoke preview inside the app before exporting.
- Quantised `tiny.en` auto-fallback when a model fails to load on low-RAM devices.
