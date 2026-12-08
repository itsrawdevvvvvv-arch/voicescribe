// EchoType — JNI bridge to whisper.cpp
// Returns word-level timings so the app can build a word-by-word SRT.
#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <sstream>
#include <cstdio>
#include "whisper.h"

#define LOG_TAG "EchoWhisper"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static void json_escape(std::string &out, const std::string &s) {
    for (unsigned char c : s) {
        switch (c) {
            case '"':  out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n";  break;
            case '\r': out += "\\r";  break;
            case '\t': out += "\\t";  break;
            default:
                if (c < 0x20) { char b[8]; snprintf(b, sizeof b, "\\u%04x", c); out += b; }
                else out += (char) c;
        }
    }
}

static bool is_special(const std::string &t) {
    return t.empty() || (t.size() > 2 && t[0] == '[' && t[1] == '_');
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_echotype_app_whisper_WhisperBridge_nativeInit(JNIEnv *env, jobject, jstring modelPath, jint threads) {
    const char *path = env->GetStringUTFChars(modelPath, nullptr);
    whisper_context_params cp = whisper_context_default_params();
    cp.use_gpu = false;
    cp.flash_attn = false;
    whisper_context *ctx = whisper_init_from_file_with_params(path, cp);
    env->ReleaseStringUTFChars(modelPath, path);
    if (!ctx) { LOGE("failed to load model"); return 0; }
    (void) threads;
    return (jlong) ctx;
}

extern "C" JNIEXPORT void JNICALL
Java_com_echotype_app_whisper_WhisperBridge_nativeFree(JNIEnv *, jobject, jlong ptr) {
    if (ptr) whisper_free((whisper_context *) ptr);
}

std::string transcribe_to_json(whisper_context *ctx, const float *buf, int n,
                               const std::string &langStr, int threads, bool translate) {

    whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.print_progress    = false;
    p.print_realtime    = false;
    p.print_timestamps  = false;
    p.print_special     = false;
    p.translate         = translate;
    p.token_timestamps  = true;      // <- gives per-token timings
    p.n_threads         = threads > 0 ? threads : 4;
    p.no_context        = true;
    p.single_segment    = false;
    p.suppress_blank    = true;
    p.temperature_inc   = -1.0f;

    // NOTE: whisper_full() with detect_language=true ONLY detects, it does not
    // transcribe. So an auto run needs a detect pass first, then a real pass.
    std::string detected = langStr;
    if (langStr == "auto") {
        whisper_full_params dp = p;
        dp.detect_language = true;
        detected = "en";
        if (whisper_full(ctx, dp, buf, n) == 0) {
            int lid = whisper_full_lang_id(ctx);
            if (lid >= 0) {
                const char *ls = whisper_lang_str(lid);
                if (ls) detected = ls;
            }
        }
    }
    p.detect_language = false;
    p.language = detected.c_str();

    int rc = whisper_full(ctx, p, buf, n);
    if (rc != 0) return "{\"error\":\"transcription failed\"}";

    // group tokens into words
    struct Word { std::string text; int64_t t0, t1; };
    std::vector<Word> words;
    std::string cur;
    int64_t cs = -1, ce = -1;

    auto flush = [&]() {
        if (!cur.empty()) {
            Word w; w.text = cur; w.t0 = cs; w.t1 = ce;
            words.push_back(w);
        }
        cur.clear(); cs = -1; ce = -1;
    };

    const int nseg = whisper_full_n_segments(ctx);
    for (int i = 0; i < nseg; i++) {
        const int ntok = whisper_full_n_tokens(ctx, i);
        for (int j = 0; j < ntok; j++) {
            whisper_token_data td = whisper_full_get_token_data(ctx, i, j);
            const char *raw = whisper_token_to_str(ctx, td.id);
            if (!raw) continue;
            std::string t(raw);
            if (is_special(t)) continue;

            bool starts_word = cur.empty() || t[0] == ' ';
            if (starts_word) {
                flush();
                size_t k = 0;
                while (k < t.size() && t[k] == ' ') k++;
                cur = t.substr(k);
                cs = td.t0; ce = td.t1;
            } else {
                cur += t;
                ce = td.t1;
            }
        }
        flush();
    }

    int lid = whisper_full_lang_id(ctx);
    const char *lstr = lid >= 0 ? whisper_lang_str(lid) : "en";

    std::string out = "{\"lang\":\"";
    json_escape(out, lstr ? lstr : "en");
    out += "\",\"words\":[";
    for (size_t i = 0; i < words.size(); i++) {
        if (i) out += ",";
        out += "{\"w\":\"";
        json_escape(out, words[i].text);
        out += "\",\"s\":";
        out += std::to_string((long long) (words[i].t0 * 10));   // cs -> ms
        out += ",\"e\":";
        out += std::to_string((long long) (words[i].t1 * 10));
        out += "}";
    }
    out += "]}";
    return out;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_echotype_app_whisper_WhisperBridge_nativeTranscribe(
        JNIEnv *env, jobject, jlong ptr, jfloatArray samples, jstring lang,
        jint threads, jboolean translate) {
    if (!ptr) return env->NewStringUTF("{\"error\":\"model not loaded\"}");
    jsize n = env->GetArrayLength(samples);
    jfloat *buf = env->GetFloatArrayElements(samples, nullptr);
    std::string langStr = "auto";
    if (lang) {
        const char *l = env->GetStringUTFChars(lang, nullptr);
        langStr = l;
        env->ReleaseStringUTFChars(lang, l);
    }
    std::string out = transcribe_to_json((whisper_context *) ptr, buf, n, langStr, threads, translate);
    env->ReleaseFloatArrayElements(samples, buf, JNI_ABORT);
    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_echotype_app_whisper_WhisperBridge_nativeVersion(JNIEnv *env, jobject) {
    std::ostringstream os;
    os << whisper_version();
    return env->NewStringUTF(os.str().c_str());
}
