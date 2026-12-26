// JNI bridge for whisper.cpp v1.9.6 (CPU-only, Android NDK).
//
// Logging policy: whisper/ggml INFO, DEBUG and WARN messages are suppressed;
// only ERROR-level messages are forwarded to logcat. Transcription text is
// never logged.

#include "whisper.h"

#include <android/log.h>
#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cctype>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <new>
#include <string>
#include <vector>

struct WhisperHandle {
    struct whisper_context* ctx = nullptr;
    std::atomic<bool> abort{false};
};

namespace {

constexpr const char* kLogTag = "KeliWhisper";

void keli_whisper_log_callback(enum ggml_log_level level, const char* text, void* /*user_data*/) {
    if (level != GGML_LOG_LEVEL_ERROR || text == nullptr) {
        return;
    }
    __android_log_print(ANDROID_LOG_ERROR, kLogTag, "%s", text);
}

void ensure_log_callbacks_installed() {
    static std::once_flag once;
    std::call_once(once, []() {
        whisper_log_set(&keli_whisper_log_callback, nullptr);
        ggml_log_set(&keli_whisper_log_callback, nullptr);
    });
}

bool abort_callback(void* user_data) {
    const auto* handle = static_cast<const WhisperHandle*>(user_data);
    return handle != nullptr && handle->abort.load(std::memory_order_relaxed);
}

struct ScopedUtfChars {
    JNIEnv* env;
    jstring str;
    const char* chars;

    ScopedUtfChars(JNIEnv* env_, jstring str_) : env(env_), str(str_), chars(nullptr) {
        if (str != nullptr) {
            chars = env->GetStringUTFChars(str, nullptr);
        }
    }

    ~ScopedUtfChars() {
        if (chars != nullptr) {
            env->ReleaseStringUTFChars(str, chars);
        }
    }

    ScopedUtfChars(const ScopedUtfChars&) = delete;
    ScopedUtfChars& operator=(const ScopedUtfChars&) = delete;

    bool valid() const { return chars != nullptr; }
    std::string string() const { return chars != nullptr ? std::string(chars) : std::string(); }
};

jstring empty_jstring(JNIEnv* env) {
    return env->NewStringUTF("");
}

jstring utf8_to_jstring(JNIEnv* env, const std::string& input) {
    std::vector<jchar> utf16;
    utf16.reserve(input.size());

    size_t i = 0;
    while (i < input.size()) {
        const unsigned char c = static_cast<unsigned char>(input[i]);
        uint32_t cp = 0xFFFD;
        if (c < 0x80) {
            cp = c;
            i += 1;
        } else if ((c & 0xE0) == 0xC0 && i + 1 < input.size()) {
            cp = (static_cast<uint32_t>(c & 0x1F) << 6) |
                 (static_cast<uint32_t>(input[i + 1]) & 0x3F);
            i += 2;
            if (cp < 0x80) {
                cp = 0xFFFD;
            }
        } else if ((c & 0xF0) == 0xE0 && i + 2 < input.size()) {
            cp = (static_cast<uint32_t>(c & 0x0F) << 12) |
                 ((static_cast<uint32_t>(input[i + 1]) & 0x3F) << 6) |
                 (static_cast<uint32_t>(input[i + 2]) & 0x3F);
            i += 3;
            if (cp < 0x800) {
                cp = 0xFFFD;
            }
        } else if ((c & 0xF8) == 0xF0 && i + 3 < input.size()) {
            cp = (static_cast<uint32_t>(c & 0x07) << 18) |
                 ((static_cast<uint32_t>(input[i + 1]) & 0x3F) << 12) |
                 ((static_cast<uint32_t>(input[i + 2]) & 0x3F) << 6) |
                 (static_cast<uint32_t>(input[i + 3]) & 0x3F);
            i += 4;
            if (cp < 0x10000 || cp > 0x10FFFF) {
                cp = 0xFFFD;
            }
        } else {
            i += 1;
        }

        if (cp <= 0xFFFF) {
            utf16.push_back(static_cast<jchar>(cp));
        } else {
            cp -= 0x10000;
            utf16.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
            utf16.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
        }
    }

    return env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
}

std::string trim_ascii_whitespace(const std::string& value) {
    size_t start = 0;
    while (start < value.size() &&
           std::isspace(static_cast<unsigned char>(value[start])) != 0) {
        ++start;
    }
    size_t end = value.size();
    while (end > start &&
           std::isspace(static_cast<unsigned char>(value[end - 1])) != 0) {
        --end;
    }
    return value.substr(start, end - start);
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_helium314_keyboard_latin_WhisperNative_nativeInitContext(
        JNIEnv* env,
        jclass /*clazz*/,
        jstring model_path) {
    try {
        ensure_log_callbacks_installed();
        if (model_path == nullptr) {
            return 0L;
        }

        ScopedUtfChars path(env, model_path);
        if (!path.valid()) {
            return 0L;
        }

        struct whisper_context_params cparams = whisper_context_default_params();
        cparams.use_gpu = false;
        cparams.flash_attn = true;

        struct whisper_context* ctx =
                whisper_init_from_file_with_params(path.chars, cparams);
        if (ctx == nullptr) {
            return 0L;
        }

        auto* handle = new (std::nothrow) WhisperHandle();
        if (handle == nullptr) {
            whisper_free(ctx);
            return 0L;
        }
        handle->ctx = ctx;
        return reinterpret_cast<jlong>(handle);
    } catch (...) {
        return 0L;
    }
}

JNIEXPORT void JNICALL
Java_helium314_keyboard_latin_WhisperNative_nativeFreeContext(
        JNIEnv* /*env*/,
        jclass /*clazz*/,
        jlong handle_ptr) {
    try {
        auto* handle = reinterpret_cast<WhisperHandle*>(static_cast<intptr_t>(handle_ptr));
        if (handle == nullptr) {
            return;
        }
        if (handle->ctx != nullptr) {
            whisper_free(handle->ctx);
            handle->ctx = nullptr;
        }
        delete handle;
    } catch (...) {
        // Never let a C++ exception cross JNI.
    }
}

JNIEXPORT void JNICALL
Java_helium314_keyboard_latin_WhisperNative_nativeRequestAbort(
        JNIEnv* /*env*/,
        jclass /*clazz*/,
        jlong handle_ptr) {
    try {
        auto* handle = reinterpret_cast<WhisperHandle*>(static_cast<intptr_t>(handle_ptr));
        if (handle == nullptr) {
            return;
        }
        handle->abort.store(true, std::memory_order_relaxed);
    } catch (...) {
        // Never let a C++ exception cross JNI.
    }
}

JNIEXPORT jstring JNICALL
Java_helium314_keyboard_latin_WhisperNative_nativeTranscribe(
        JNIEnv* env,
        jclass /*clazz*/,
        jlong handle_ptr,
        jfloatArray samples,
        jint sample_count,
        jstring language,
        jint threads) {
    try {
        ensure_log_callbacks_installed();

        auto* handle = reinterpret_cast<WhisperHandle*>(static_cast<intptr_t>(handle_ptr));
        if (handle == nullptr || handle->ctx == nullptr || samples == nullptr || sample_count <= 0) {
            return empty_jstring(env);
        }

        const jsize array_length = env->GetArrayLength(samples);
        if (array_length <= 0) {
            return empty_jstring(env);
        }
        const int n_samples = std::min<int>(sample_count, static_cast<int>(array_length));

        handle->abort.store(false, std::memory_order_relaxed);

        std::vector<float> pcm(static_cast<size_t>(n_samples));
        env->GetFloatArrayRegion(samples, 0, n_samples, pcm.data());
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            return empty_jstring(env);
        }

        std::string language_code;
        if (language != nullptr) {
            ScopedUtfChars lang(env, language);
            if (lang.valid()) {
                language_code = lang.chars;
            }
        }
        if (language_code.empty() || language_code == "auto") {
            language_code = "auto";
        }

        auto params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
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
        params.language = language_code.c_str();
        params.detect_language = false;
        params.abort_callback = &abort_callback;
        params.abort_callback_user_data = handle;

        const int result = whisper_full(
                handle->ctx,
                params,
                pcm.data(),
                static_cast<int>(pcm.size()));

        if (result != 0 || handle->abort.load(std::memory_order_relaxed)) {
            return empty_jstring(env);
        }

        std::string text;
        const int n_segments = whisper_full_n_segments(handle->ctx);
        for (int i = 0; i < n_segments; ++i) {
            const char* segment = whisper_full_get_segment_text(handle->ctx, i);
            if (segment != nullptr) {
                text.append(segment);
            }
        }

        const std::string trimmed = trim_ascii_whitespace(text);
        return utf8_to_jstring(env, trimmed);
    } catch (...) {
        return empty_jstring(env);
    }
}

}  // extern "C"
