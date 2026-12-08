package com.voicescribe.data

import android.content.Context

/** Simple key/value store for settings, keys and the current model. */
class Prefs(ctx: Context) {

    private val sp = ctx.getSharedPreferences("voicescribe", Context.MODE_PRIVATE)

    var provider: String
        get() = sp.getString("provider", "groq") ?: "groq"
        set(v) = sp.edit().putString("provider", v).apply()

    var groqKey: String
        get() = sp.getString("groqKey", "") ?: ""
        set(v) = sp.edit().putString("groqKey", v).apply()

    var groqModel: String
        get() = sp.getString("groqModel", "llama-3.3-70b-versatile") ?: ""
        set(v) = sp.edit().putString("groqModel", v).apply()

    var openRouterKey: String
        get() = sp.getString("orKey", "") ?: ""
        set(v) = sp.edit().putString("orKey", v).apply()

    var openRouterModel: String
        get() = sp.getString("orModel", "google/gemini-2.0-flash-001") ?: ""
        set(v) = sp.edit().putString("orModel", v).apply()

    /** Enable the LLM cleanup pass (hallucinations, spelling, Hinglish). */
    var refine: Boolean
        get() = sp.getBoolean("refine", true)
        set(v) = sp.edit().putBoolean("refine", v).apply()

    /** auto | hinglish | devanagari */
    var script: String
        get() = sp.getString("script", "hinglish") ?: "hinglish"
        set(v) = sp.edit().putString("script", v).apply()

    /** auto | hi | en — whisper language hint */
    var language: String
        get() = sp.getString("language", "auto") ?: "auto"
        set(v) = sp.edit().putString("language", v).apply()

    var modelId: String
        get() = sp.getString("modelId", "") ?: ""
        set(v) = sp.edit().putString("modelId", v).apply()

    /** Word-by-word SRT instead of sentence cues. */
    var wordMode: Boolean
        get() = sp.getBoolean("wordMode", false)
        set(v) = sp.edit().putBoolean("wordMode", v).apply()

    fun activeKey(): String = if (provider == "groq") groqKey.trim() else openRouterKey.trim()

    fun activeModel(): String =
        if (provider == "groq") groqModel.trim().ifBlank { "llama-3.3-70b-versatile" }
        else openRouterModel.trim().ifBlank { "google/gemini-2.0-flash-001" }

    fun hasKey(): Boolean = activeKey().isNotBlank()
}
