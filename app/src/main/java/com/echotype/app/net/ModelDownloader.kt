package com.echotype.app.net

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads the ggml model with resume support. 574,041,195 bytes for q5_0 large-v3-turbo.
 */
object ModelDownloader {

    const val MODEL_URL =
        "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-turbo-q5_0.bin"
    const val MODEL_BYTES = 574_041_195L

    fun download(dest: File, onProgress: (Int, Long) -> Unit): Boolean {
        dest.parentFile?.mkdirs()
        val part = File(dest.absolutePath + ".part")
        var existing = if (part.exists()) part.length() else 0L

        val conn = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
        }

        val code = conn.responseCode
        if (code !in 200..299) {
            conn.disconnect()
            throw IllegalStateException("Server returned $code")
        }
        if (code == 200 && existing > 0) existing = 0L   // server ignored the range

        val total = if (conn.contentLengthLong > 0) existing + conn.contentLengthLong else MODEL_BYTES
        var written = existing
        val buf = ByteArray(1 shl 16)

        conn.inputStream.use { input: InputStream ->
            FileOutputStream(part, existing > 0).use { out ->
                var lastPct = -1
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    written += n
                    val pct = if (total > 0) ((written * 100) / total).toInt() else 0
                    if (pct != lastPct) {
                        lastPct = pct
                        onProgress(pct.coerceIn(0, 100), written)
                    }
                }
                out.flush()
            }
        }
        conn.disconnect()

        if (part.length() < 400_000_000L) throw IllegalStateException("Download incomplete")
        if (dest.exists()) dest.delete()
        return part.renameTo(dest)
    }
}
