package com.echotype.app.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteOrder

/**
 * Decodes any audio file the system can read into a 16 kHz mono PCM16 file on disk,
 * so long recordings never sit in RAM on a 4 GB phone.
 */
object AudioDecoder {

    data class Result(val durationMs: Long, val samples: Long, val outFile: File)

    fun decodeToPcm16k(
        ctx: Context,
        uri: Uri,
        outFile: File,
        onProgress: (Int) -> Unit = {}
    ): Result {
        val extractor = MediaExtractor()
        ctx.contentResolver.openFileDescriptor(uri, "r").use { pfd ->
            requireNotNull(pfd) { "Cannot open this file" }
            extractor.setDataSource(pfd.fileDescriptor)
        }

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
        require(trackIndex >= 0 && format != null) { "This file has no audio track" }
        extractor.selectTrack(trackIndex)

        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val srcChannels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1
        val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION))
            format.getLong(MediaFormat.KEY_DURATION) else 0L

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        outFile.parentFile?.mkdirs()
        val out = BufferedOutputStream(FileOutputStream(outFile), 1 shl 16)
        val resampler = Resampler(srcRate)
        val info = MediaCodec.BufferInfo()
        var sawInputEos = false
        var sawOutputEos = false
        var outChannels = srcChannels
        var totalSamples = 0L

        try {
            while (!sawOutputEos) {
                if (!sawInputEos) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val n = extractor.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(
                                inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            sawInputEos = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    if (info.size > 2) {
                        val buf = codec.getOutputBuffer(outIdx)!!
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val shorts = ShortArray(info.size / 2)
                        buf.order(ByteOrder.nativeOrder()).asShortBuffer().get(shorts)
                        val mono = toMono(shorts, outChannels)
                        val res = resampler.process(mono)
                        for (s in res) {
                            val v = (s * 32767f).toInt().coerceIn(-32768, 32767)
                            out.write(v and 0xFF)
                            out.write((v shr 8) and 0xFF)
                        }
                        totalSamples += res.size
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) sawOutputEos = true
                    if (durationUs > 0) {
                        val p = ((info.presentationTimeUs * 100) / durationUs).toInt()
                        onProgress(p.coerceIn(0, 100))
                    }
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = codec.outputFormat
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        outChannels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                }
            }
        } finally {
            try { out.flush() } catch (e: Throwable) { }
            try { out.close() } catch (e: Throwable) { }
            try { codec.stop() } catch (e: Throwable) { }
            try { codec.release() } catch (e: Throwable) { }
            try { extractor.release() } catch (e: Throwable) { }
        }

        val durationMs = if (totalSamples > 0) totalSamples * 1000L / 16000L else durationUs / 1000L
        onProgress(100)
        return Result(durationMs, totalSamples, outFile)
    }

    private fun toMono(shorts: ShortArray, channels: Int): FloatArray {
        if (channels <= 1) return FloatArray(shorts.size) { shorts[it] / 32768f }
        val frames = shorts.size / channels
        val out = FloatArray(frames)
        for (i in 0 until frames) {
            var acc = 0f
            for (c in 0 until channels) acc += shorts[i * channels + c] / 32768f
            out[i] = acc / channels
        }
        return out
    }

    private class Resampler(private val srcRate: Int) {
        private val ratio = srcRate.toDouble() / 16000.0

        fun process(input: FloatArray): FloatArray {
            if (srcRate == 16000 || input.isEmpty()) return input
            val out = FloatArray((input.size / ratio).toInt() + 2)
            var k = 0
            var pos = 0.0
            while (true) {
                val i = pos.toInt()
                if (i + 1 >= input.size) break
                val f = (pos - i).toFloat()
                out[k++] = input[i] * (1 - f) + input[i + 1] * f
                pos += ratio
            }
            return if (k == out.size) out else out.copyOf(k)
        }
    }
}
