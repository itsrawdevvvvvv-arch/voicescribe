package com.voicescribe.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

/**
 * Decodes any audio (or the audio track of a video) to 16 kHz mono float PCM and
 * writes it to a scratch file. Nothing large is kept on the Java heap, which is
 * what makes 25-minute files safe on a 3-4 GB phone.
 */
object MediaDecoder {

    const val TARGET_RATE = 16000
    const val MAX_MINUTES = 25

    data class Decoded(val durationMs: Long, val truncated: Boolean)

    /** Little-endian float32 sink. */
    private class FloatSink(file: File, private val maxSamples: Long) {
        private val out = BufferedOutputStream(FileOutputStream(file), 1 shl 16)
        private val bb = ByteBuffer.allocate(8192 * 4).order(ByteOrder.LITTLE_ENDIAN)

        var count = 0L
            private set
        var full = false
            private set

        fun add(v: Float) {
            if (full) return
            if (bb.remaining() < 4) drain()
            bb.putFloat(v)
            count++
            if (count >= maxSamples) {
                full = true
                drain()
            }
        }

        private fun drain() {
            if (bb.position() > 0) {
                out.write(bb.array(), 0, bb.position())
                bb.clear()
            }
        }

        fun close() {
            drain()
            runCatching { out.flush() }
            runCatching { out.close() }
        }
    }

    /** Linear resampler that carries its phase across buffers. */
    private class StreamResampler(private val srcRate: Int, private val dstRate: Int = TARGET_RATE) {
        private var frac = 0.0
        private var prev = 0f
        private var hasPrev = false

        fun process(input: FloatArray, sink: FloatSink) {
            if (input.isEmpty()) return
            if (!hasPrev) {
                prev = input[0]
                hasPrev = true
                frac = 0.0
            }
            val step = srcRate.toDouble() / dstRate.toDouble()
            var i = 0
            while (i < input.size) {
                val a = if (i == 0) prev else input[i - 1]
                val b = input[i]
                while (frac < 1.0) {
                    sink.add(a + (b - a) * frac.toFloat())
                    frac += step
                }
                frac -= 1.0
                i++
            }
            prev = input[input.size - 1]
        }
    }

    fun decode(ctx: Context, uri: Uri, dest: File): Decoded {
        val extractor = MediaExtractor()
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IllegalStateException("Cannot open this file")

        extractor.setDataSource(pfd.fileDescriptor)

        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }
        if (trackIndex < 0 || format == null) {
            extractor.release(); pfd.close()
            throw IllegalStateException("No audio track in this file")
        }
        extractor.selectTrack(trackIndex)

        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = max(1, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
        var floatPcm = false

        val maxSamples = MAX_MINUTES * 60L * TARGET_RATE
        val sink = FloatSink(dest, maxSamples)
        val resampler = StreamResampler(sampleRate)
        val info = MediaCodec.BufferInfo()
        var inDone = false
        var outDone = false

        try {
            while (!outDone) {
                if (!inDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        val size = if (buf != null) extractor.readSampleData(buf, 0) else -1
                        if (size < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = max(1, f.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
                    floatPcm = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (outIdx >= 0) {
                    val buf = codec.getOutputBuffer(outIdx)
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        buf.order(ByteOrder.LITTLE_ENDIAN)

                        val frames = if (floatPcm) {
                            val fb = buf.asFloatBuffer()
                            val count = fb.remaining() / channels
                            val chunk = FloatArray(count)
                            for (i in 0 until count) {
                                var acc = 0f
                                for (c in 0 until channels) acc += fb.get()
                                chunk[i] = acc / channels
                            }
                            chunk
                        } else {
                            val sb = buf.asShortBuffer()
                            val count = sb.remaining() / channels
                            val chunk = FloatArray(count)
                            for (i in 0 until count) {
                                var acc = 0f
                                for (c in 0 until channels) acc += sb.get() / 32768f
                                chunk[i] = acc / channels
                            }
                            chunk
                        }
                        resampler.process(frames, sink)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                }

                if (sink.full) outDone = true
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { extractor.release() }
            runCatching { pfd.close() }
            sink.close()
        }

        return Decoded(
            durationMs = sink.count * 1000L / TARGET_RATE,
            truncated = sink.full
        )
    }
}
