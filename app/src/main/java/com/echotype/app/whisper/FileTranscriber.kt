package com.echotype.app.whisper

import java.io.File
import java.io.RandomAccessFile

/**
 * Transcribes a long PCM16 file in 30 s windows so RAM stays small on cheap phones.
 */
object FileTranscriber {

    private const val CHUNK_SECONDS = 30
    private const val RATE = 16000

    fun transcribeFile(
        engine: WhisperEngine,
        pcmFile: File,
        lang: String,
        translate: Boolean,
        onProgress: (Int, String) -> Unit
    ): Pair<String, List<Word>> {
        val totalSamples = pcmFile.length() / 2
        val chunkSamples = CHUNK_SECONDS * RATE
        val words = ArrayList<Word>()
        var detected = "en"
        var effectiveLang = lang
        var offsetSamples = 0L

        RandomAccessFile(pcmFile, "r").use { raf ->
            val bytes = ByteArray(chunkSamples * 2)
            while (offsetSamples < totalSamples) {
                raf.seek(offsetSamples * 2)
                val want = minOf(chunkSamples.toLong(), totalSamples - offsetSamples).toInt()
                val need = want * 2
                var read = 0
                while (read < need) {
                    val n = raf.read(bytes, read, need - read)
                    if (n <= 0) break
                    read += n
                }
                if (read < 3200) break

                val samples = FloatArray(read / 2)
                for (i in samples.indices) {
                    val lo = bytes[2 * i].toInt() and 0xFF
                    val hi = bytes[2 * i + 1].toInt() and 0xFF
                    samples[i] = (((hi shl 8) or lo).toShort()) / 32768f
                }

                val (lg, chunkWords) = engine.transcribe(samples, effectiveLang, translate)
                detected = lg
                // Once we know the language, stop re-detecting on every chunk.
                if (effectiveLang == "auto" && lg.isNotBlank()) effectiveLang = lg
                val shiftMs = offsetSamples * 1000L / RATE
                for (w in chunkWords) {
                    words.add(Word(w.text, w.startMs + shiftMs, w.endMs + shiftMs))
                }

                offsetSamples += want
                val pct = if (totalSamples > 0) (offsetSamples * 100 / totalSamples).toInt() else 100
                onProgress(pct.coerceIn(0, 100), "${words.size} words")
            }
        }
        return detected to words
    }
}
