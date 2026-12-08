# VoiceScribe

On-device voice typing + audio → SRT subtitles, built around **OpenAI Whisper (whisper.cpp)**.
The interface is a dark glass UI with gradient bento cards and dot-matrix typography.

![Voice typing](docs/01-voice-typing.png)
![Audio to SRT](docs/02-audio-to-srt.png)
![Library](docs/03-library.png)

## What it does

| Screen | Purpose |
| --- | --- |
| **Voice typing** | Hold/tap to dictate; live dot-matrix timer and word count, on-device model badge, auto-punctuation toggle. Text goes to any app through the keyboard or the share sheet. |
| **Audio → SRT** | Pick an audio/video file (MP3, WAV, M4A, MP4, FLAC), scrub, convert, and export a clean `.srt` with timestamps. |
| **Library** | Every generated `.srt`, grouped by week, with duration, model and line count. Batch export. |

Everything runs locally: no upload, no account, no server.

## Design language

- Background `#06050a` with soft violet/indigo glows.
- Glass cards: `rgba(255,255,255,.09) → .03` gradient + `1px` hairline + inner top highlight.
- Accent cards: violet→magenta hero, royal blue, ember orange.
- Dot-matrix numerals/waveforms drawn on `<canvas>` (sampled glyphs, stable per-pixel jitter).
- Type: system UI, 17 px semibold headers, 8.5–10 px uppercase labels at `letter-spacing .15em`.
- Rounded geometry: phone 49 px, hero 32 px, bento 24 px, pills 100 px.

## Prototype

Open `prototype/index.html` in any browser — it is a single self-contained file with three
switchable screens, a running timer, an animated dot waveform, a draggable scrubber and a
simulated conversion.

## App plan (Android)

- **Kotlin + Jetpack Compose**, min SDK 26, target SDK 35.
- **whisper.cpp** via NDK/JNI (`ggml` CPU backend), 16 kHz mono PCM.
- Live dictation: `AudioRecord` → ring buffer → chunked inference → partial text.
- File import: `MediaExtractor` + `MediaCodec` → PCM → VAD-split segments → SRT writer
  (`HH:MM:SS,mmm`), UTF-8, ≤ 42 chars/line, 2 lines max.
- Model manager: download once, verify SHA-256, store in app files dir, switch any time
  (tiny / base / small / medium / large-v3-turbo, English-only or multilingual).
- **Build:** GitHub Actions compiles the APK (no local Android toolchain), artifacts attached
  to each release.

## Roadmap

- [x] UI prototype (approved)
- [ ] Android project scaffold + CI APK build
- [ ] whisper.cpp NDK integration
- [ ] Live dictation screen
- [ ] Audio → SRT conversion
- [ ] Library + share/export
- [ ] Model download manager
