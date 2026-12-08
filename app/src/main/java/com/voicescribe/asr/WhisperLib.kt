package com.voicescribe.asr

/** Thin JNI bridge. All calls are blocking; run them off the main thread. */
object WhisperLib {

    /** false on devices without the packaged arm64 native library. */
    val available: Boolean

    init {
        available = runCatching { System.loadLibrary("whisper_jni") }.isSuccess
    }

    external fun nativeLoad(path: String, threads: Int): Boolean
    external fun nativeReady(): Boolean
    external fun nativeUnload()
    external fun nativeTranscribe(pcm: FloatArray, lang: String, translate: Boolean): Array<String>?
    external fun nativeCores(): Int
}
