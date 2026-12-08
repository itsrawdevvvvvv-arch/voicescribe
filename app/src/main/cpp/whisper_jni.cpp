#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <mutex>
#include <cstdio>
#include <unistd.h>

#include "whisper.h"

#define TAG "WhisperJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static whisper_context * g_ctx = nullptr;
static std::mutex      g_mutex;
static int             g_threads = 4;

static std::string to_string(JNIEnv * env, jstring s) {
    if (s == nullptr) return std::string();
    const char * c = env->GetStringUTFChars(s, nullptr);
    std::string out = c ? std::string(c) : std::string();
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_voicescribe_asr_WhisperLib_nativeLoad(JNIEnv * env, jclass, jstring jpath, jint threads) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_ctx) {
        whisper_free(g_ctx);
        g_ctx = nullptr;
    }
    const std::string path = to_string(env, jpath);
    if (path.empty()) return JNI_FALSE;

    g_threads = threads > 0 ? (int) threads : 4;

    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu    = false;
    cp.flash_attn = false;

    try {
        g_ctx = whisper_init_from_file_with_params(path.c_str(), cp);
    } catch (...) {
        g_ctx = nullptr;
    }
    LOGI("model load %s -> %s (threads=%d)", path.c_str(), g_ctx ? "ok" : "failed", g_threads);
    return g_ctx ? JNI_TRUE : JNI_FALSE;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_voicescribe_asr_WhisperLib_nativeReady(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return g_ctx ? JNI_TRUE : JNI_FALSE;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_voicescribe_asr_WhisperLib_nativeUnload(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_ctx) {
        whisper_free(g_ctx);
        g_ctx = nullptr;
    }
}

// Returns one entry per token:  "<segmentIndex>\t<t0cs>\t<t1cs>\t<piece>"
extern "C"
JNIEXPORT jobjectArray JNICALL
Java_com_voicescribe_asr_WhisperLib_nativeTranscribe(JNIEnv * env, jclass,
                                                    jfloatArray jpcm,
                                                    jstring jlang,
                                                    jboolean translate) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_ctx == nullptr) return nullptr;

    try {
    const jsize n = env->GetArrayLength(jpcm);
    if (n <= 0) return nullptr;

    std::vector<float> pcm((size_t) n);
    env->GetFloatArrayRegion(jpcm, 0, n, pcm.data());

    const std::string lang = to_string(env, jlang);

    whisper_full_params wp = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    wp.n_threads        = g_threads;
    wp.translate        = translate == JNI_TRUE;
    wp.language         = (lang.empty() || lang == "auto") ? nullptr : lang.c_str();
    wp.print_special    = false;
    wp.print_progress   = false;
    wp.print_realtime   = false;
    wp.print_timestamps = false;
    wp.token_timestamps = true;
    wp.no_context       = true;
    wp.single_segment   = false;
    wp.suppress_blank   = true;
    wp.suppress_nst     = true;
    wp.greedy.best_of   = 1;
    wp.temperature_inc  = 0.0f;

    if (whisper_full(g_ctx, wp, pcm.data(), (int) pcm.size()) != 0) {
        LOGE("whisper_full failed");
        return nullptr;
    }

    std::vector<std::string> rows;

    const int n_segments = whisper_full_n_segments(g_ctx);
    rows.reserve(1024);

    for (int i = 0; i < n_segments; i++) {
        const int n_tokens = whisper_full_n_tokens(g_ctx, i);
        for (int j = 0; j < n_tokens; j++) {
            const char * piece = whisper_full_get_token_text(g_ctx, i, j);
            if (piece == nullptr) continue;
            if (piece[0] == '[' || (piece[0] == '<' && piece[1] == '|')) continue;
            const whisper_token_data td = whisper_full_get_token_data(g_ctx, i, j);

            char head[64];
            snprintf(head, sizeof(head), "%d\t%lld\t%lld\t", i,
                     (long long) td.t0, (long long) td.t1);
            rows.push_back(std::string(head) + piece);
        }
    }

    jclass str_cls = env->FindClass("java/lang/String");
    jobjectArray out = env->NewObjectArray((jsize) rows.size(), str_cls, nullptr);
    for (size_t i = 0; i < rows.size(); i++) {
        jstring js = env->NewStringUTF(rows[i].c_str());
        env->SetObjectArrayElement(out, (jsize) i, js);
        env->DeleteLocalRef(js);
    }
    return out;
    } catch (...) {
        LOGE("nativeTranscribe: out of memory");
        return nullptr;
    }
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_voicescribe_asr_WhisperLib_nativeCores(JNIEnv *, jclass) {
    return (jint) sysconf(_SC_NPROCESSORS_ONLN);
}
