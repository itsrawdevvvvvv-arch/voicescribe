package com.echotype.app.srt

import com.echotype.app.whisper.Word

data class Cue(var startMs: Long, var endMs: Long, var text: String)

object Srt {

    fun formatTime(ms: Long): String {
        val t = ms.coerceAtLeast(0)
        return String.format(
            "%02d:%02d:%02d,%03d",
            t / 3_600_000, (t / 60_000) % 60, (t / 1000) % 60, t % 1000
        )
    }

    fun formatVttTime(ms: Long): String = formatTime(ms).replace(',', '.')

    /** One cue per word — this is the whole point of the app. */
    fun fromWords(words: List<Word>): MutableList<Cue> {
        val cues = ArrayList<Cue>(words.size)
        var prevEnd = 0L
        for (w in words) {
            val text = w.text.trim()
            if (text.isEmpty()) continue
            var start = w.startMs.coerceAtLeast(prevEnd)
            var end = w.endMs
            if (end <= start) end = start + 60
            if (end > start + 2000) end = start + 2000
            cues.add(Cue(start, end, text))
            prevEnd = end
        }
        return cues
    }

    fun toSrt(cues: List<Cue>): String {
        val sb = StringBuilder()
        cues.forEachIndexed { i, c ->
            sb.append(i + 1).append('\n')
            sb.append(formatTime(c.startMs)).append(" --> ").append(formatTime(c.endMs)).append('\n')
            sb.append(c.text).append('\n')
            sb.append('\n')
        }
        return sb.toString()
    }

    fun toVtt(cues: List<Cue>): String {
        val sb = StringBuilder("WEBVTT\n\n")
        cues.forEach { c ->
            sb.append(formatVttTime(c.startMs)).append(" --> ").append(formatVttTime(c.endMs)).append('\n')
            sb.append(c.text).append('\n')
            sb.append('\n')
        }
        return sb.toString()
    }

    fun toPlain(cues: List<Cue>): String = cues.joinToString(" ") { it.text }

    fun parse(text: String): MutableList<Cue> {
        val cues = ArrayList<Cue>()
        val blocks = text.replace("\r\n", "\n").split(Regex("\n\\s*\n"))
        for (block in blocks) {
            val lines = block.trim().lines().filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val timeLine = lines.firstOrNull { it.contains("-->") } ?: continue
            val parts = timeLine.split("-->")
            if (parts.size != 2) continue
            val start = parseTime(parts[0].trim())
            val end = parseTime(parts[1].trim().split(" ").first())
            if (start < 0 || end < 0) continue
            val idx = lines.indexOf(timeLine)
            val body = lines.drop(idx + 1).joinToString("\n")
            if (body.isNotBlank()) cues.add(Cue(start, end, body.trim()))
        }
        return cues
    }

    private fun parseTime(s: String): Long {
        return try {
            val t = s.replace('.', ',')
            val main = t.split(',')
            val hms = main[0].split(':')
            val h = hms.getOrNull(0)?.toLong() ?: 0L
            val m = hms.getOrNull(1)?.toLong() ?: 0L
            val sec = hms.getOrNull(2)?.toLong() ?: 0L
            val ms = if (main.size > 1) main[1].padEnd(3, '0').take(3).toLong() else 0L
            h * 3_600_000 + m * 60_000 + sec * 1000 + ms
        } catch (e: Exception) {
            -1L
        }
    }
}
