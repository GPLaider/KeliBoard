#include "whisper.h"
#include "ggml.h"

#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <atomic>
#include <mutex>
#include <string>
#include <vector>

struct WhisperHandle {
    struct whisper_context* ctx = nullptr;
    std::atomic<bool> abort{false};
};

static void whisperLogCallback(enum ggml_log_level level, const char* text, void* /*user_data*/) {
    if (level == GGML_LOG_LEVEL_ERROR) {
        __android_log_print(ANDROID_LOG_ERROR, "KeliWhisper", "%s", text);
    }
}

static void ensureLogCallbacks() {
    static std::once_flag once;
    std::call_once(once, []() {
        whisper_log_set(whisperLogCallback, nullptr);
        ggml_log_set(whisperLogCallback, nullptr);
    });
}

extern "C" JNIEXPORT jlong JNICALL
Java_helium314_keyboard_latin_WhisperNative_nativeInitContext(
        JNIEnv* env, jclass /*clazz*/, jstring modelPath) {
    try {
        ensureLogCallbacks();
        if (modelPath == nullptr) return 0;
        const char* pathChars = env->GetStringUTFChars(modelPath, nullptr);
        if (pathChars == nullptr) return 0;
        std::string path(pathChars);
        env->ReleaseStringUTFChars(modelPath, pathChars);

        whisper_context_params cparams = whisper_context_default_params();
        cparams.use_gpu = false;
        cparams.flash_attn = true;

        struct whisper_context* ctx = whisper_init_from_file_with_params(path.c_str(), cparams);
        if (ctx == nullptr) return 0;
        auto* handle = new WhisperHandle{ctx, {false}};
        return reinterpret_cast<jlong>(handle);
    } catch (...) {
        return 0;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_helium314_keyboard_latin_WhisperNative_nativeFreeContext(
        JNIEnv* /*env*/, jclass /*clazz*/, jlong handlePtr) {
    try {
        if (handlePtr == 0) return;
        auto* handle = reinterpret_cast<WhisperHandle*>(handlePtr);
        if (handle->ctx != nullptr) {
            whisper_free(handle->ctx);
            handle->ctx = nullptr;
        }
        delete handle;
    } catch (...) {
    }
}

extern "C" JNIEXPORT void JNICALL
Java_helium314_keyboard_latin_WhisperNative_nativeRequestAbort(
        JNIEnv* /*env*/, jclass /*clazz*/, jlong handlePtr) {
    try {
        if (handlePtr == 0) return;
        auto* handle = reinterpret_cast<WhisperHandle*>(handlePtr);
        handle->abort.store(true, std::memory_order_relaxed);
    } catch (...) {
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_helium314_keyboard_latin_WhisperNative_nativeTranscribe(
        JNIEnv* env, jclass /*clazz*/, jlong handlePtr, jfloatArray samples,
        jint sampleCount, jstring language, jint threads) {
    try {
        auto* handle = reinterpret_cast<WhisperHandle*>(handlePtr);
        if (handle == nullptr || handle->ctx == nullptr || samples == nullptr || sampleCount <= 0) {
            return env->NewStringUTF("");
        }
        handle->abort.store(false, std::memory_order_relaxed);

        const jsize count = std::min<jsize>(sampleCount, env->GetArrayLength(samples));
        std::vector<float> pcm(static_cast<size_t>(count));
        env->GetFloatArrayRegion(samples, 0, count, pcm.data());
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            return env->NewStringUTF("");
        }

        std::string lang;
        if (language != nullptr) {
            const char* langChars = env->GetStringUTFChars(language, nullptr);
            if (langChars != nullptr) {
                lang = langChars;
                env->ReleaseStringUTFChars(language, langChars);
            }
        }

        whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
        params.n_threads = std::clamp<int>(threads, 1, 8);
        params.translate = false;
        params.no_timestamps = true;
        params.single_segment = false;
        params.print_special = false;
        params.print_progress = false;
        params.print_realtime = false;
        params.print_timestamps = false;
        params.suppress_blank = true;
        params.suppress_nst = true;
        if (lang.empty() || lang == "auto") {
            params.language = "auto";
        } else {
            params.language = lang.c_str();
        }
        params.abort_callback = [](void* data) -> bool {
            return static_cast<const WhisperHandle*>(data)->abort.load(std::memory_order_relaxed);
        };
        params.abort_callback_user_data = handle;

        const int result = whisper_full(handle->ctx, params, pcm.data(), static_cast<int>(pcm.size()));
        if (result != 0 || handle->abort.load(std::memory_order_relaxed)) {
            return env->NewStringUTF("");
        }

        std::string out;
        const int nSegments = whisper_full_n_segments(handle->ctx);
        for (int i = 0; i < nSegments; ++i) {
            const char* seg = whisper_full_get_segment_text(handle->ctx, i);
            if (seg != nullptr) out += seg;
        }
        const char* ws = " \t\r\n";
        const size_t first = out.find_first_not_of(ws);
        if (first == std::string::npos) {
            out.clear();
        } else {
            const size_t last = out.find_last_not_of(ws);
            out = out.substr(first, last - first + 1);
        }
        return env->NewStringUTF(out.c_str());
    } catch (...) {
        return env->NewStringUTF("");
    }
}
