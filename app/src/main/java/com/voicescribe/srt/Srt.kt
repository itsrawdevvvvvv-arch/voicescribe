package com.voicescribe.srt

import com.voicescribe.asr.Word
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class Cue(val startMs: Long, val endMs: Long, val text: String)

object Srt {

    fun stamp(ms: Long): String {
        val m = ms.coerceAtLeast(0)
        return String.format(
            Locale.US, "%02d:%02d:%02d,%03d",
            m / 3_600_000, (m % 3_600_000) / 60_000, (m % 60_000) / 1000, m % 1000
        )
    }

    fun build(words: List<Word>, wordMode: Boolean): List<Cue> =
        if (words.isEmpty()) emptyList() else if (wordMode) buildWordCues(words) else buildSentenceCues(words)

    /** One caption per word — karaoke style, word-by-word timing. */
    private fun buildWordCues(words: List<Word>): List<Cue> {
        val out = ArrayList<Cue>(words.size)
        for (i in words.indices) {
            val w = words[i]
            val start = w.startMs
            var end = max(w.endMs, start + 140)
            val next = words.getOrNull(i + 1)
            if (next != null && next.startMs > start) end = min(end, next.startMs)
            if (end <= start) end = start + 140
            out.add(Cue(start, end, w.text))
        }
        return out
    }

    /** Readable sentence cues: max 2 lines / 42 chars / ~6.5 s. */
    private fun buildSentenceCues(words: List<Word>): List<Cue> {
        val out = ArrayList<Cue>(words.size / 6 + 4)
        val sb = StringBuilder()
        var start = 0L
        var end = 0L
        var seg = -1

        fun flush() {
            if (sb.isNotBlank()) {
                out.add(Cue(start, max(end, start + 320), wrap(sb.toString().trim())))
            }
            sb.setLength(0)
        }

        for (w in words) {
            val gap = if (sb.isEmpty()) 0L else w.startMs - end
            val tooLong = sb.length + 1 + w.text.length > 84
            val tooSlow = sb.isNotEmpty() && (w.endMs - start) > 6500
            val newSeg = sb.isNotEmpty() && w.seg != seg
            val pause = sb.isNotEmpty() && gap > 900
            if (sb.isNotEmpty() && (tooLong || tooSlow || newSeg || pause)) flush()

            if (sb.isEmpty()) {
                start = w.startMs
                seg = w.seg
            }
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(w.text)
            end = max(end, w.endMs)

            val last = w.text.lastOrNull()
            if (last == '.' || last == '!' || last == '?' || last == '।') flush()
        }
        flush()
        return out
    }

    private fun wrap(text: String, maxChars: Int = 42): String {
        if (text.length <= maxChars) return text
        var cut = text.lastIndexOf(' ', maxChars)
        if (cut <= 0) cut = maxChars
        val a = text.substring(0, cut).trim()
        val b = text.substring(cut).trim()
        return if (b.isEmpty()) a else "$a\n$b"
    }

    fun render(cues: List<Cue>): String {
        val sb = StringBuilder(cues.size * 48)
        var index = 0
        for (c in cues) {
            if (c.text.isBlank()) continue
            index++
            sb.append(index).append('\n')
            sb.append(stamp(c.startMs)).append(" --> ").append(stamp(c.endMs)).append('\n')
            sb.append(c.text.trim()).append("\n\n")
        }
        return sb.toString()
    }

    fun write(dir: File, baseName: String, cues: List<Cue>): File {
        dir.mkdirs()
        val safe = baseName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60).ifBlank { "transcript" }
        var f = File(dir, "$safe.srt")
        var n = 2
        while (f.exists()) {
            f = File(dir, "${safe}_$n.srt")
            n++
        }
        f.writeText(render(cues), Charsets.UTF_8)
        return f
    }
}
