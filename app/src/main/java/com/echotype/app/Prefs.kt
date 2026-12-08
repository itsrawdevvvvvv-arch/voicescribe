package com.echotype.app

import android.content.Context
import java.io.File

class Prefs(ctx: Context) {
    private val app = ctx.applicationContext
    private val sp = app.getSharedPreferences("echotype", Context.MODE_PRIVATE)

    var groqKey: String
        get() = sp.getString("groq", "") ?: ""
        set(v) = sp.edit().putString("groq", v.trim()).apply()

    var openRouterKey: String
        get() = sp.getString("or", "") ?: ""
        set(v) = sp.edit().putString("or", v.trim()).apply()

    /** "auto" | "en" | "hi" */
    var language: String
        get() = sp.getString("lang", "auto") ?: "auto"
        set(v) = sp.edit().putString("lang", v).apply()

    var lowRam: Boolean
        get() = sp.getBoolean("lowram", true)
        set(v) = sp.edit().putBoolean("lowram", v).apply()

    var translate: Boolean
        get() = sp.getBoolean("translate", false)
        set(v) = sp.edit().putBoolean("translate", v).apply()

    var autoPunct: Boolean
        get() = sp.getBoolean("punct", true)
        set(v) = sp.edit().putBoolean("punct", v).apply()

    var overlayOn: Boolean
        get() = sp.getBoolean("overlay", false)
        set(v) = sp.edit().putBoolean("overlay", v).apply()

    val threads: Int
        get() = if (lowRam) 4 else 6

    fun modelFile(): File = File(modelPathFor(app))

    fun modelReady(): Boolean {
        val f = modelFile()
        return f.exists() && f.length() > 400_000_000L
    }

    companion object {
        const val MODEL_FILE = "ggml-large-v3-turbo-q5_0.bin"
        fun modelPathFor(ctx: Context): String =
            File(ctx.filesDir, "models/$MODEL_FILE").absolutePath
    }
}
