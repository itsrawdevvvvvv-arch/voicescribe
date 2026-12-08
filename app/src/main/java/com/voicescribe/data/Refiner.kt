package com.voicescribe.data

import com.voicescribe.asr.Word
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Optional LLM cleanup pass (Groq or OpenRouter).
 *
 * Two jobs:
 *  1. fix hallucinated / misheard / misspelled words,
 *  2. force Hindi into Roman script (Hinglish) when asked.
 *
 * It works per whisper segment so word timings are preserved: if the cleaned
 * line has the same word count, the corrected words replace the originals;
 * otherwise the raw words are kept untouched.
 */
object Refiner {

    private const val BATCH = 30

    suspend fun refineWords(words: List<Word>, prefs: Prefs): List<Word>? = withContext(Dispatchers.IO) {
        if (!prefs.refine || !prefs.hasKey() || words.isEmpty()) return@withContext null

        val groups = LinkedHashMap<Int, MutableList<Word>>()
        words.forEach { w -> groups.getOrPut(w.seg) { mutableListOf() }.add(w) }
        if (groups.isEmpty()) return@withContext null

        val keys = groups.keys.toList()
        val lines = keys.map { k -> groups[k]!!.joinToString(" ") { it.text } }
        val fixed = ArrayList<String>(lines.size)

        for (batch in lines.chunked(BATCH)) {
            val res = call(batch, prefs) ?: return@withContext null
            fixed.addAll(res)
        }

        val out = ArrayList<Word>(words.size)
        keys.forEachIndexed { i, key ->
            val original = groups[key]!!
            val cleaned = fixed[i].trim()
            if (cleaned.isBlank()) return@forEachIndexed          // hallucination -> drop
            val parts = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
            if (parts.size == original.size) {
                original.forEachIndexed { j, w -> out.add(w.copy(text = parts[j])) }
            } else {
                out.addAll(original)
            }
        }
        out.sortBy { it.startMs }
        out
    }

    private fun call(batch: List<String>, prefs: Prefs): List<String>? {
        val endpoint = if (prefs.provider == "groq")
            "https://api.groq.com/openai/v1/chat/completions"
        else
            "https://openrouter.ai/api/v1/chat/completions"

        val payload = JSONObject().apply {
            put("model", prefs.activeModel())
            put("temperature", 0)
            put("max_tokens", 2048)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt(prefs))
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", batch.mapIndexed { i, s -> "${i + 1}| $s" }.joinToString("\n"))
                })
            })
        }

        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 60_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${prefs.activeKey()}")
                if (prefs.provider == "openrouter") {
                    setRequestProperty("HTTP-Referer", "https://github.com/itsrawdevvvvvv-arch/voicescribe")
                    setRequestProperty("X-Title", "VoiceScribe")
                }
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray()) }
            if (conn.responseCode !in 200..299) return null

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val content = JSONObject(body)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")

            parse(content, batch)
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun parse(content: String, batch: List<String>): List<String>? {
        val cleaned = content.replace("```", "").trim()
        val map = HashMap<Int, String>()
        val pattern = Regex("^\\s*(\\d{1,3})\\s*[|.):-]\\s?(.*)$")

        cleaned.lineSequence().forEach { raw ->
            val m = pattern.find(raw) ?: return@forEach
            val idx = m.groupValues[1].toIntOrNull() ?: return@forEach
            if (idx in 1..batch.size) map[idx] = m.groupValues[2].trim()
        }

        // Accept partial answers, keep original text for lines the model skipped.
        if (map.isEmpty()) return null
        return (1..batch.size).map { i -> map[i] ?: batch[i - 1] }
    }

    private fun systemPrompt(prefs: Prefs): String {
        val script = when (prefs.script) {
            "hinglish" -> "Hindi speech MUST be written in Roman letters (Hinglish), e.g. \"aaj hum baat karenge\". Never use Devanagari characters."
            "devanagari" -> "Hindi speech must be written in Devanagari script."
            else -> "If the speaker uses Hindi, write it in Roman letters (Hinglish); never mix scripts inside one line."
        }
        return """
            You are a subtitle editor cleaning up speech-to-text output.
            1. Reply with exactly one line per input line, keeping the same number: "n| text".
            2. Fix spelling, punctuation, misheard words and obvious hallucinations. Keep the speaker's meaning.
            3. Never merge, split or reorder lines.
            4. If a line is silence, noise or repeated junk, return "n|" with empty text.
            5. $script
            6. Keep English words in English, keep numbers as digits, no explanations.
        """.trimIndent()
    }
}
