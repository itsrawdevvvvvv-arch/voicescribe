package com.voicescribe.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object Downloader {

    suspend fun download(url: String, dest: File, onProgress: (Float) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            val tmp = File(dest.parentFile, dest.name + ".part")
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "VoiceScribe/0.1")
                }
                if (conn.responseCode !in 200..299) return@withContext false
                val total = conn.contentLengthLong
                var read = 0L
                conn.inputStream.use { input ->
                    tmp.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            read += n
                            if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                if (tmp.length() < 1_000_000L) return@withContext false
                dest.delete()
                tmp.renameTo(dest)
                true
            } catch (t: Throwable) {
                tmp.delete()
                false
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
}
