package com.voicescribe.asr

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

data class Token(val seg: Int, val startMs: Long, val endMs: Long, val piece: String)

data class Word(val seg: Int, val startMs: Long, val endMs: Long, val text: String)

/**
 * whisper.cpp wrapper.
 *
 * - Loads one model at a time (mmap'ed by whisper.cpp).
 * - Returns token timestamps, merged into words, so the SRT writer can emit
 *   sentence cues or true word-by-word cues.
 */
object WhisperEngine {

    private val mutex = Mutex()

    @Volatile
    var ready: Boolean = false
        private set

    @Volatile
    var loadedPath: String? = null
        private set

    val cores: Int by lazy { runCatching { WhisperLib.nativeCores() }.getOrDefault(4) }

    fun threadCount(): Int = when {
        cores >= 8 -> 4
        cores >= 6 -> 3
        else -> 2
    }

    suspend fun load(path: String, threads: Int = threadCount()): Boolean = mutex.withLock {
        val ok = withContext(Dispatchers.IO) { WhisperLib.nativeLoad(path, threads) }
        ready = ok
        loadedPath = if (ok) path else null
        ok
    }

    suspend fun unload() = mutex.withLock {
        withContext(Dispatchers.IO) { WhisperLib.nativeUnload() }
        ready = false
        loadedPath = null
    }

    private fun parseToken(line: String): Token? {
        val parts = line.split("\t", limit = 4)
        if (parts.size < 4) return null
        val seg = parts[0].toIntOrNull() ?: return null
        val t0 = parts[1].toLongOrNull() ?: return null
        val t1 = parts[2].toLongOrNull() ?: return null
        return Token(seg, t0 * 10L, t1 * 10L, parts[3])
    }

    private suspend fun tokens(pcm: FloatArray, lang: String): List<Token> = mutex.withLock {
        if (!ready) return emptyList()
        val raw = withContext(Dispatchers.Default) {
            WhisperLib.nativeTranscribe(pcm, lang, false)
        } ?: return emptyList()
        raw.mapNotNull { parseToken(it) }
    }

    /** Merge whisper tokens into words (whisper marks a new word with a leading space). */
    private fun mergeWords(tokens: List<Token>, offsetMs: Long, segBase: Int): List<Word> {
        val out = ArrayList<Word>(tokens.size / 2 + 8)
        var buf: StringBuilder? = null
        var start = 0L
        var end = 0L
        var seg = 0

        fun flush() {
            val b = buf ?: return
            val text = b.toString().trim()
            if (text.isNotEmpty()) out.add(Word(segBase + seg, start + offsetMs, end + offsetMs, text))
            buf = null
        }

        for (t in tokens) {
            val piece = t.piece
            if (piece.isEmpty()) continue
            val startsWord = piece[0] == ' ' || buf == null
            if (startsWord) {
                flush()
                buf = StringBuilder()
                start = t.startMs
                seg = t.seg
            }
            buf?.append(piece)
            end = max(end, t.endMs)
        }
        flush()
        return out
    }

    /** One short buffer (live dictation). */
    suspend fun words(pcm: FloatArray, lang: String): List<Word> {
        if (pcm.size < 1600) return emptyList()
        return mergeWords(tokens(pcm, lang), 0L, 0)
    }

    /**
     * Long file transcription in 45 s windows to keep memory flat and to report
     * progress. A 0.4 s guard drops duplicated words at the seams.
     */
    suspend fun transcribeWords(
        pcm: FloatArray,
        lang: String,
        onProgress: (Float) -> Unit = {}
    ): List<Word> {
        val sr = 16000
        val window = sr * 45
        if (pcm.size <= window + sr) {
            onProgress(1f)
            return words(pcm, lang)
        }
        val out = ArrayList<Word>(pcm.size / 8000)
        var pos = 0
        var chunkIndex = 0
        var lastEnd = -10_000L
        while (pos < pcm.size) {
            val end = min(pcm.size, pos + window)
            val slice = pcm.copyOfRange(pos, end)
            val offset = pos * 1000L / sr
            val ws = mergeWords(tokens(slice, lang), offset, chunkIndex * 1000)
            for (w in ws) {
                if (w.startMs + 250 >= lastEnd) out.add(w)
            }
            if (ws.isNotEmpty()) lastEnd = ws.last().endMs
            pos = end
            chunkIndex++
            onProgress(pos.toFloat() / pcm.size)
        }
        return out
    }
}
