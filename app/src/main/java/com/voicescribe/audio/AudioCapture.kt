package com.voicescribe.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.concurrent.thread

/**
 * 16 kHz mono recorder. Callback runs on a background thread and hands over
 * small float chunks (-1..1).
 */
class AudioCapture(private val onAudio: (FloatArray) -> Unit) {

    private var record: AudioRecord? = null
    private var worker: Thread? = null

    @Volatile
    private var running = false

    val isRunning: Boolean get() = running

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        val rate = 16000
        val min = AudioRecord.getMinBufferSize(
            rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val bufferSize = maxOf(min * 2, rate)          // ~1 s
        val r = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize
            )
        } catch (t: Throwable) {
            return false
        }
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            return false
        }
        record = r
        running = true
        r.startRecording()

        worker = thread(name = "voicescribe-capture", isDaemon = true) {
            val buf = ShortArray(1024)
            while (running) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) {
                    val f = FloatArray(n)
                    for (i in 0 until n) f[i] = buf[i] / 32768f
                    onAudio(f)
                }
            }
            runCatching { r.stop() }
            r.release()
        }
        return true
    }

    fun stop() {
        running = false
        runCatching { worker?.join(400) }
        worker = null
        record = null
    }
}
