package com.voicescribe.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SrtEntry(
    val name: String,
    val path: String,
    val ms: Long,
    val lines: Int,
    val model: String,
    val mode: String,
    val created: Long
)

object Library {

    private const val KEY = "library_v1"

    private fun sp(ctx: Context) = ctx.getSharedPreferences("voicescribe", Context.MODE_PRIVATE)

    fun load(ctx: Context): List<SrtEntry> {
        val raw = sp(ctx).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val path = o.optString("path")
                if (path.isBlank() || !File(path).exists()) return@mapNotNull null
                SrtEntry(
                    name = o.optString("name"),
                    path = path,
                    ms = o.optLong("ms"),
                    lines = o.optInt("lines"),
                    model = o.optString("model"),
                    mode = o.optString("mode"),
                    created = o.optLong("created")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun save(ctx: Context, items: List<SrtEntry>) {
        val arr = JSONArray()
        items.forEach { e ->
            arr.put(
                JSONObject()
                    .put("name", e.name)
                    .put("path", e.path)
                    .put("ms", e.ms)
                    .put("lines", e.lines)
                    .put("model", e.model)
                    .put("mode", e.mode)
                    .put("created", e.created)
            )
        }
        sp(ctx).edit().putString(KEY, arr.toString()).apply()
    }

    fun add(ctx: Context, entry: SrtEntry) {
        val items = load(ctx).toMutableList()
        items.removeAll { it.path == entry.path }
        items.add(0, entry)
        save(ctx, items.take(200))
    }

    fun remove(ctx: Context, entry: SrtEntry) {
        val items = load(ctx).toMutableList()
        items.removeAll { it.path == entry.path }
        save(ctx, items)
        runCatching { File(entry.path).delete() }
    }
}
