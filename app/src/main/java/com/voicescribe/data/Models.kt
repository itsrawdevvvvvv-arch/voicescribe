package com.voicescribe.data

import android.app.ActivityManager
import android.content.Context
import java.io.File

data class WhModel(
    val id: String,
    val name: String,
    val sizeMb: Int,
    val file: String,
    val url: String,
    val note: String,
    val languages: String,
    val minRamGb: Double
)

object Models {

    private const val HF = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/"

    val turbo = WhModel(
        id = "large-v3-turbo",
        name = "Large v3 Turbo",
        sizeMb = 574,
        file = "ggml-large-v3-turbo-q5_0.bin",
        url = HF + "ggml-large-v3-turbo-q5_0.bin",
        note = "Best accuracy, heavy on 4 GB phones",
        languages = "99 languages",
        minRamGb = 6.0
    )

    val smallEn = WhModel(
        id = "small.en",
        name = "Small English",
        sizeMb = 190,
        file = "ggml-small.en-q5_1.bin",
        url = HF + "ggml-small.en-q5_1.bin",
        note = "Balanced speed and accuracy",
        languages = "English",
        minRamGb = 3.0
    )

    val baseEn = WhModel(
        id = "base.en",
        name = "Base English",
        sizeMb = 60,
        file = "ggml-base.en-q5_1.bin",
        url = HF + "ggml-base.en-q5_1.bin",
        note = "Fastest usable on old devices",
        languages = "English",
        minRamGb = 2.0
    )

    val tinyEn = WhModel(
        id = "tiny.en",
        name = "Tiny English",
        sizeMb = 32,
        file = "ggml-tiny.en-q5_1.bin",
        url = HF + "ggml-tiny.en-q5_1.bin",
        note = "Emergency fallback, low accuracy",
        languages = "English",
        minRamGb = 1.5
    )

    val all = listOf(turbo, smallEn, baseEn, tinyEn)

    fun byId(id: String): WhModel? = all.firstOrNull { it.id == id }

    fun ramGb(ctx: Context): Double {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.totalMem / (1024.0 * 1024.0 * 1024.0)
    }

    fun recommended(ctx: Context): WhModel {
        val ram = ramGb(ctx)
        return when {
            ram >= 6.5 -> turbo
            ram >= 4.0 -> smallEn
            else -> baseEn
        }
    }

    fun dir(ctx: Context): File = File(ctx.filesDir, "models").apply { mkdirs() }

    fun file(ctx: Context, m: WhModel): File = File(dir(ctx), m.file)

    fun installed(ctx: Context, m: WhModel): Boolean {
        val f = file(ctx, m)
        return f.exists() && f.length() > m.sizeMb * 900_000L
    }

    fun deviceSummary(ctx: Context): String {
        val ram = ramGb(ctx)
        val cores = Runtime.getRuntime().availableProcessors()
        return "%.1f GB RAM · %d cores".format(ram, cores)
    }
}
