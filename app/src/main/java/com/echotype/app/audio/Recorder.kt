package com.echotype.app.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream

/** 16 kHz mono PCM16 capture, the format Whisper wants. */
class Recorder {

    private var record: AudioRecord? = null
    private var thread: Thread? = null
    private val buffer = ByteArrayOutputStream()

    @Volatile
    private var running = false

    val isRecording: Boolean get() = running

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        val min = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val size = if (min > 0) min * 2 else 8192
        val r = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                size
            )
        } catch (t: Throwable) {
            return false
        }
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            return false
        }
        synchronized(buffer) { buffer.reset() }
        record = r
        running = true
        r.startRecording()
        thread = Thread {
            val chunk = ByteArray(4096)
            while (running) {
                val n = try { r.read(chunk, 0, chunk.size) } catch (t: Throwable) { -1 }
                if (n > 0) synchronized(buffer) { buffer.write(chunk, 0, n) }
            }
        }.also { it.start() }
        return true
    }

    fun stop(): FloatArray {
        if (!running) return FloatArray(0)
        running = false
        try { thread?.join(2000) } catch (e: InterruptedException) { }
        thread = null
        record?.let {
            try { it.stop() } catch (e: Throwable) { }
            try { it.release() } catch (e: Throwable) { }
        }
        record = null
        val bytes = synchronized(buffer) { buffer.toByteArray() }
        synchronized(buffer) { buffer.reset() }
        return Pcm.toFloat(bytes)
    }

    companion object {
        const val SAMPLE_RATE = 16000
    }
}

object Pcm {
    fun toFloat(bytes: ByteArray): FloatArray {
        val n = bytes.size / 2
        val out = FloatArray(n)
        for (i in 0 until n) {
            val lo = bytes[2 * i].toInt() and 0xFF
            val hi = bytes[2 * i + 1].toInt() and 0xFF
            val s = ((hi shl 8) or lo).toShort()
            out[i] = s / 32768f
        }
        return out
    }
}
