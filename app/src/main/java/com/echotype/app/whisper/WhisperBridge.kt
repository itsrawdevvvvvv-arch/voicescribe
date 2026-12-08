package com.echotype.app.whisper

object WhisperBridge {
    init {
        System.loadLibrary("echotype_whisper")
    }

    external fun nativeInit(modelPath: String, threads: Int): Long
    external fun nativeFree(ptr: Long)
    external fun nativeTranscribe(
        ptr: Long,
        samples: FloatArray,
        lang: String,
        threads: Int,
        translate: Boolean
    ): String

    external fun nativeVersion(): String
}
