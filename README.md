# EchoType — on-device voice typing + word-level SRT

Android app that runs Whisper (`whisper.cpp`, large-v3-turbo q5_0) fully on the phone.
It types what you say into any app, and turns audio files into **word-by-word SRT**
where every word has its own cue and its own start/end time.

## What works
- **Dictation** — tap the mic (or the floating bubble), speak, stop. The recognised text
  is inserted into the text field you were in, via an Accessibility service.
- **Audio → SRT** — pick any audio/video file. It is decoded to 16 kHz mono on disk,
  then transcribed in 30 s windows so RAM stays low on 4 GB phones. Output is one cue per word.
- **SRT editor** — every word is editable, with split / merge / ±80 ms shift, save and export.
- **Cleanup with your key** — Groq first, OpenRouter as fallback. Fixes casing, Devanagari
  and punctuation while keeping the word timings. Model names are discovered from the
  provider's `/models` endpoint, never hardcoded.
- **Model download** — 547 MB `ggml-large-v3-turbo-q5_0.bin` from Hugging Face, resumable.

## Permissions it asks for
| Permission | Why |
|---|---|
| Microphone | records while you dictate |
| Notifications | the listening notification |
| Display over other apps | the floating mic bubble |
| Accessibility service | inserts text into other apps' text fields |
| Foreground service (microphone, specialUse) | keeps the mic and bubble alive |

## Build
```bash
# native library (needs NDK r26b + SDK cmake)
./scripts/build-native.sh
# app
./gradlew :app:assembleDebug        # or: gradle :app:assembleDebug
```
APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

Only `arm64-v8a` is built. Every 4 GB Android phone from the last several years is arm64.

## Low-RAM choices
- q5_0 quantised model instead of f16
- 4 threads by default (6 in the fast profile)
- audio decoded to a temp PCM file, transcribed in 30 s chunks — never the whole file in RAM
- `largeHeap` on, but no big buffers held

## Honest limitations
- Word timings come from Whisper's token timestamps; a word made of several tokens gets
  the first token's start and the last token's end.
- large-v3-turbo q5 is heavy: on a 4 GB phone expect roughly real-time or slower for batch
  transcription. The small model is 3–4× faster if you prefer speed.
- The floating bubble needs the Accessibility service to actually type; without it the
  recognised text is shown in the app but not inserted elsewhere.
- Debug-signed: install with "install unknown apps" allowed.

## Layout
```
app/src/main/java/com/echotype/app/
  MainActivity.kt        all four screens
  WordAdapter.kt         the word-by-word SRT editor rows
  Prefs.kt               settings storage
  audio/Recorder.kt      16 kHz capture
  audio/AudioDecoder.kt  any file -> 16 kHz mono PCM on disk
  whisper/               JNI bridge, engine, 30 s chunked file transcriber
  srt/Srt.kt             word-level SRT build / parse / format
  service/               dictation, floating bubble, accessibility typing
  net/                   model download, Groq + OpenRouter cleanup
native/whisper_jni.cpp   JNI -> whisper.cpp, emits word timings as JSON
```
