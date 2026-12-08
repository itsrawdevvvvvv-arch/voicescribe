package com.echotype.app.net

import com.echotype.app.Prefs
import com.echotype.app.srt.Cue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Uses the user's Groq key first, then OpenRouter, to fix casing, Devanagari and punctuation.
 * Model names are discovered from the provider, never hardcoded.
 */
object LlmCleanup {

    private data class Provider(val name: String, val base: String, val key: String)

    private fun providers(prefs: Prefs): List<Provider> {
        val list = ArrayList<Provider>()
        if (prefs.groqKey.isNotBlank()) list.add(Provider("Groq", "https://api.groq.com/openai/v1", prefs.groqKey))
        if (prefs.openRouterKey.isNotBlank()) list.add(Provider("OpenRouter", "https://openrouter.ai/api/v1", prefs.openRouterKey))
        return list
    }

    suspend fun cleanupText(prefs: Prefs, text: String): String? = withContext(Dispatchers.IO) {
        val prompt = "Fix spelling, casing and punctuation of this dictation. " +
            "Keep the same language (Hindi stays Hindi, Hinglish stays Hinglish). " +
            "Reply with the corrected text only.\n\n$text"
        for (p in providers(prefs)) {
            val model = pickModel(p) ?: continue
            val out = chat(p, model, prompt)
            if (!out.isNullOrBlank()) return@withContext out.trim()
        }
        null
    }

    suspend fun cleanupCues(prefs: Prefs, cues: List<Cue>): List<Cue>? = withContext(Dispatchers.IO) {
        if (cues.isEmpty()) return@withContext null
        val numbered = cues.mapIndexed { i, c -> "${i + 1}|${c.text}" }.joinToString("\n")
        val prompt = "You get subtitle words, one per line as number|word. " +
            "Fix spelling, casing and punctuation, and add Devanagari where the word is Hindi. " +
            "Do not add, remove or merge words. Reply with the same number of lines in the same " +
            "number|word format, nothing else.\n\n$numbered"

        for (p in providers(prefs)) {
            val model = pickModel(p) ?: continue
            val out = chat(p, model, prompt) ?: continue
            val map = HashMap<Int, String>()
            out.lines().forEach { line ->
                val idx = line.indexOf('|')
                if (idx > 0) {
                    val n = line.substring(0, idx).trim().toIntOrNull()
                    val w = line.substring(idx + 1).trim()
                    if (n != null && n >= 1) map[n] = w
                }
            }
            if (map.size >= (cues.size * 8 / 10)) {
                return@withContext cues.mapIndexed { i, c ->
                    Cue(c.startMs, c.endMs, map[i + 1] ?: c.text)
                }
            }
        }
        null
    }

    /** Verifies a key and returns a short status line. */
    suspend fun testKey(base: String, key: String): String = withContext(Dispatchers.IO) {
        try {
            val p = Provider("test", base, key)
            val ids = modelIds(p)
            if (ids.isEmpty()) "Key rejected" else "Key works · ${ids.size} models"
        } catch (t: Throwable) {
            "Failed: ${t.message ?: "network error"}"
        }
    }

    private fun modelIds(p: Provider): List<String> {
        val conn = (URL(p.base + "/models").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 20_000
            setRequestProperty("Authorization", "Bearer ${p.key}")
            if (p.name == "OpenRouter") {
                setRequestProperty("HTTP-Referer", "https://echotype.app")
                setRequestProperty("X-Title", "EchoType")
            }
        }
        val code = conn.responseCode
        val body = readAll(if (code in 200..299) conn.inputStream else conn.errorStream)
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("HTTP $code ${body.take(120)}")
        val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
        val ids = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val id = arr.optJSONObject(i)?.optString("id", "") ?: ""
            if (id.isNotEmpty()) ids.add(id)
        }
        return ids
    }

    private fun pickModel(p: Provider): String? {
        val ids = try { modelIds(p) } catch (t: Throwable) { return null }
        val usable = ids.filter { id ->
            val l = id.lowercase()
            !l.contains("whisper") && !l.contains("tts") && !l.contains("guard") &&
                !l.contains("embed") && !l.contains("vision")
        }
        return usable.firstOrNull { it.lowercase().contains("llama") }
            ?: usable.firstOrNull { it.lowercase().contains("gpt-oss") }
            ?: usable.firstOrNull()
    }

    private fun chat(p: Provider, model: String, prompt: String): String? {
        val payload = JSONObject().apply {
            put("model", model)
            put("temperature", 0.0)
            put("messages", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("content", prompt)
            }))
        }
        val conn = (URL(p.base + "/chat/completions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer ${p.key}")
            if (p.name == "OpenRouter") {
                setRequestProperty("HTTP-Referer", "https://echotype.app")
                setRequestProperty("X-Title", "EchoType")
            }
        }
        try {
            OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
            val code = conn.responseCode
            val body = readAll(if (code in 200..299) conn.inputStream else conn.errorStream)
            if (code !in 200..299) return null
            val choices = JSONObject(body).optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            return choices.optJSONObject(0)?.optJSONObject("message")?.optString("content")
        } catch (t: Throwable) {
            return null
        } finally {
            conn.disconnect()
        }
    }

    private fun readAll(s: java.io.InputStream?): String {
        if (s == null) return ""
        return BufferedReader(InputStreamReader(s)).use { r ->
            val sb = StringBuilder()
            var line = r.readLine()
            while (line != null) {
                sb.append(line).append('\n')
                line = r.readLine()
            }
            sb.toString()
        }
    }
}
