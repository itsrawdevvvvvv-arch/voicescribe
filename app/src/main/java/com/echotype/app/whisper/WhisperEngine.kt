package com.echotype.app.whisper

import android.content.Context
import com.echotype.app.Prefs
import org.json.JSONArray
import org.json.JSONObject

data class Word(val text: String, val startMs: Long, val endMs: Long)

class WhisperEngine(val modelPath: String, val threads: Int) {

    @Volatile
    private var ptr: Long = 0L
    private val lock = Any()

    fun isLoaded(): Boolean = ptr != 0L

    fun load(): Boolean = synchronized(lock) {
        if (ptr != 0L) return true
        ptr = WhisperBridge.nativeInit(modelPath, threads)
        ptr != 0L
    }

    fun close() = synchronized(lock) {
        if (ptr != 0L) {
            WhisperBridge.nativeFree(ptr)
            ptr = 0L
        }
    }

    /** Returns detected language plus the words with their own timings. */
    fun transcribe(samples: FloatArray, lang: String, translate: Boolean): Pair<String, List<Word>> {
        if (!load()) throw IllegalStateException("Could not load the Whisper model")
        val json = synchronized(lock) {
            WhisperBridge.nativeTranscribe(ptr, samples, lang, threads, translate)
        }
        val o = JSONObject(json)
        val err = o.optString("error", "")
        if (err.isNotEmpty()) throw IllegalStateException(err)
        val arr = o.optJSONArray("words") ?: JSONArray()
        val words = ArrayList<Word>(arr.length())
        for (i in 0 until arr.length()) {
            val w = arr.getJSONObject(i)
            words.add(Word(w.optString("w", ""), w.optLong("s", 0L), w.optLong("e", 0L)))
        }
        return o.optString("lang", "en") to words
    }
}

/** Keeps one model in memory across dictation sessions. */
object WhisperHolder {
    @Volatile
    private var engine: WhisperEngine? = null

    fun get(ctx: Context, threads: Int): WhisperEngine {
        val path = Prefs.modelPathFor(ctx)
        val cur = engine
        if (cur != null && cur.modelPath == path && cur.threads == threads) return cur
        cur?.close()
        val fresh = WhisperEngine(path, threads)
        engine = fresh
        return fresh
    }

    fun release() {
        engine?.close()
        engine = null
    }
}
