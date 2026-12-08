package com.voicescribe.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.voicescribe.asr.WhisperEngine
import com.voicescribe.audio.AudioCapture
import com.voicescribe.audio.MediaDecoder
import com.voicescribe.data.Downloader
import com.voicescribe.data.Library
import com.voicescribe.data.Models
import com.voicescribe.data.Prefs
import com.voicescribe.data.Refiner
import com.voicescribe.data.SrtEntry
import com.voicescribe.data.WhModel
import com.voicescribe.srt.Srt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ScribeState(val ctx: Context, private val scope: CoroutineScope) {

    val prefs = Prefs(ctx)

    var tab by mutableIntStateOf(0)
    var settingsOpen by mutableStateOf(false)
    var modelSheetOpen by mutableStateOf(false)

    // ---- model -------------------------------------------------------------
    var model by mutableStateOf(Models.byId(prefs.modelId) ?: Models.turbo)
    var modelState by mutableStateOf("missing")      // missing | loading | ready | error
    var downloadProgress by mutableFloatStateOf(-1f) // -1 = idle
    var downloadingId by mutableStateOf<String?>(null)
    var modelError by mutableStateOf<String?>(null)

    val recommended = Models.recommended(ctx)
    val deviceSummary = Models.deviceSummary(ctx)

    // ---- live dictation ----------------------------------------------------
    var recording by mutableStateOf(false)
    var secs by mutableIntStateOf(0)
    var words by mutableIntStateOf(0)
    var transcript by mutableStateOf("")
    var liveBusy by mutableStateOf(false)

    // ---- audio -> srt ------------------------------------------------------
    var pickedUri by mutableStateOf<Uri?>(null)
    var pickedName by mutableStateOf("")
    var pickedMs by mutableLongStateOf(0L)
    var busy by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var stage by mutableStateOf("")
    var lastFile by mutableStateOf<File?>(null)
    var lastCues by mutableIntStateOf(0)

    var wordMode by mutableStateOf(prefs.wordMode)
    var refine by mutableStateOf(prefs.refine)

    var notice by mutableStateOf<String?>(null)
    var noticeJob: Job? = null

    val library = mutableStateListOf<SrtEntry>()

    private var capture: AudioCapture? = null
    private val buffer = AudioBuffer()
    private var timerJob: Job? = null
    private var liveJob: Job? = null

    // ------------------------------------------------------------------ boot
    fun boot() {
        library.clear()
        library.addAll(Library.load(ctx))
        scope.launch {
            val f = Models.file(ctx, model)
            if (Models.installed(ctx, model)) {
                load(f)
            } else {
                modelState = "missing"
            }
        }
    }

    private suspend fun load(file: File) {
        modelState = "loading"
        modelError = null
        val ok = withContext(Dispatchers.Default) { WhisperEngine.load(file.absolutePath) }
        modelState = if (ok) "ready" else "error"
        if (!ok) modelError = if (!WhisperEngine.available)
            "This build ships arm64-native code only. Reinstall a 64-bit ARM build."
        else
            "Couldn't load the model — not enough free memory. Try Base English."
    }

    fun install(m: WhModel) {
        if (downloadProgress >= 0f) return
        scope.launch {
            downloadProgress = 0f
            downloadingId = m.id
            modelError = null
            val dest = Models.file(ctx, m)
            val ok = Downloader.download(m.url, dest) { p -> downloadProgress = p }
            downloadProgress = -1f
            downloadingId = null
            if (ok) {
                model = m
                prefs.modelId = m.id
                modelSheetOpen = false
                load(dest)
            } else {
                modelError = "Download failed. Check the connection and try again."
            }
        }
    }

    fun selectModel(m: WhModel) {
        if (downloadProgress >= 0f) return
        if (Models.installed(ctx, m)) {
            model = m
            prefs.modelId = m.id
            modelSheetOpen = false
            scope.launch { load(Models.file(ctx, m)) }
        } else {
            install(m)
        }
    }

    // ------------------------------------------------------------- dictation
    fun startRecording(): Boolean {
        if (modelState != "ready") {
            say("Install a Whisper model first")
            modelSheetOpen = true
            return false
        }
        buffer.reset()
        transcript = ""
        words = 0
        secs = 0
        recording = true
        capture = AudioCapture { chunk -> buffer.write(chunk) }
        val started = capture?.start() ?: false
        if (!started) {
            recording = false
            capture = null
            say("Microphone unavailable")
            return false
        }
        timerJob = scope.launch {
            while (recording) {
                delay(500)
                secs = buffer.seconds
            }
        }
        liveJob = scope.launch {
            while (recording) {
                delay(2600)
                if (!liveBusy) flushLive()
            }
        }
        return true
    }

    fun stopRecording() {
        if (!recording) return
        recording = false
        capture?.stop()
        capture = null
        timerJob?.cancel()
        liveJob?.cancel()
        scope.launch {
            if (!liveBusy) flushLive()
        }
    }

    fun toggleRecording() {
        if (recording) stopRecording() else startRecording()
    }

    private suspend fun flushLive() {
        val chunk = buffer.pending() ?: return
        liveBusy = true
        try {
            val ws = WhisperEngine.words(chunk, prefs.language)
            val text = ws.joinToString(" ") { it.text }.trim()
            if (text.isNotEmpty()) {
                transcript = if (transcript.isBlank()) text else "$transcript $text"
                transcript = transcript.trim()
                words = transcript.split(Regex("\\s+")).count { it.isNotBlank() }
                buffer.compact()
            }
        } catch (_: Throwable) {
        } finally {
            liveBusy = false
        }
    }

    // ------------------------------------------------------------ audio→srt
    fun pickFile(uri: Uri) {
        pickedUri = uri
        pickedName = displayName(uri) ?: "audio.mp3"
        pickedMs = 0L
        lastFile = null
        notice = null
    }

    fun convert() {
        val uri = pickedUri
        if (uri == null) {
            say("Choose an audio or video file first")
            return
        }
        if (modelState != "ready") {
            say("Install a Whisper model first")
            modelSheetOpen = true
            return
        }
        if (busy) return

        busy = true
        progress = 0f
        stage = "Reading audio…"
        lastFile = null
        notice = null

        scope.launch {
            val pcmFile = File(ctx.cacheDir, "vs-${System.currentTimeMillis()}.pcm")
            try {
                val decoded = withContext(Dispatchers.IO) { MediaDecoder.decode(ctx, uri, pcmFile) }
                pickedMs = decoded.durationMs
                stage = "Transcribing on-device…"
                val raw = WhisperEngine.transcribeFile(pcmFile, prefs.language) { p ->
                    progress = p
                }
                if (raw.isEmpty()) {
                    say("No speech found in that file")
                    return@launch
                }

                val useAi = refine && prefs.hasKey()
                if (useAi) stage = "Cleaning up with AI…"
                progress = 0.97f
                val finalWords = if (useAi) (Refiner.refineWords(raw, prefs) ?: raw) else raw

                val cues = Srt.build(finalWords, wordMode)
                val dir = File(ctx.filesDir, "srt")
                val file = withContext(Dispatchers.IO) {
                    Srt.write(dir, pickedName.substringBeforeLast('.'), cues)
                }
                progress = 1f

                lastFile = file
                lastCues = cues.count { it.text.isNotBlank() }
                Library.add(
                    ctx,
                    SrtEntry(
                        name = file.name,
                        path = file.absolutePath,
                        ms = decoded.durationMs,
                        lines = lastCues,
                        model = model.name,
                        mode = if (wordMode) "word" else "sentence",
                        created = System.currentTimeMillis()
                    )
                )
                refreshLibrary()
                if (decoded.truncated) {
                    say("Long file: only the first ${MediaDecoder.MAX_MINUTES} minutes were transcribed")
                } else if (!useAi && refine && !prefs.hasKey()) {
                    say("Add a Groq or OpenRouter key in Settings to enable AI cleanup")
                }
            } catch (t: Throwable) {
                say(t.message ?: "Conversion failed")
            } finally {
                withContext(Dispatchers.IO) { pcmFile.delete() }
                busy = false
            }
        }
    }

    fun share(file: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/x-subrip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(intent, "Share subtitles"))
        }
    }

    fun deleteEntry(entry: SrtEntry) {
        Library.remove(ctx, entry)
        refreshLibrary()
    }

    fun refreshLibrary() {
        library.clear()
        library.addAll(Library.load(ctx))
    }

    fun applyWordMode(v: Boolean) {
        wordMode = v
        prefs.wordMode = v
    }

    fun applyRefine(v: Boolean) {
        refine = v
        prefs.refine = v
    }

    fun say(msg: String) {
        notice = msg
        noticeJob?.cancel()
        noticeJob = scope.launch {
            delay(4200)
            if (notice == msg) notice = null
        }
    }

    fun release() {
        recording = false
        capture?.stop()
        capture = null
        scope.launch { WhisperEngine.unload() }
    }

    private fun displayName(uri: Uri): String? =
        runCatching {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        }.getOrNull()

    // --------------------------------------------------------------- buffer
    private class AudioBuffer {
        private var data = FloatArray(16000 * 30)
        private var size = 0
        private var consumed = 0

        val seconds: Int get() = synchronized(this) { size / 16000 }

        @Synchronized
        fun write(chunk: FloatArray) {
            if (size + chunk.size > data.size) {
                data = data.copyOf(maxOf(size + chunk.size, data.size * 2))
            }
            chunk.copyInto(data, size)
            size += chunk.size
        }

        @Synchronized
        fun pending(minSamples: Int = 16000): FloatArray? {
            if (size - consumed < minSamples) return null
            val out = data.copyOfRange(consumed, size)
            consumed = size
            return out
        }

        @Synchronized
        fun compact() {
            if (consumed > 16000 * 90) {
                data.copyInto(data, 0, consumed, size)
                size -= consumed
                consumed = 0
            }
        }

        @Synchronized
        fun reset() {
            size = 0
            consumed = 0
        }
    }
}
