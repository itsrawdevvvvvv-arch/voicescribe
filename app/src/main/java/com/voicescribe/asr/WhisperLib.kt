package com.voicescribe.asr

/** Thin JNI bridge. All calls are blocking; run them off the main thread. */
object WhisperLib {
    init { System.loadLibrary("whisper_jni") }

    external fun nativeLoad(path: String, threads: Int): Boolean
    external fun nativeReady(): Boolean
    external fun nativeUnload()
    external fun nativeTranscribe(pcm: FloatArray, lang: String, translate: Boolean): Array<String>?
    external fun nativeCores(): Int
}
