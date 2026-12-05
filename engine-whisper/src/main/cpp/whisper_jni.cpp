// JNI bridge for SubNexa. Wraps only documented whisper.cpp v1.9.6 C APIs
// from include/whisper.h (verified at the pinned submodule tag).
#include <jni.h>
#include <android/log.h>
#include <cstdlib>
#include <cstring>
#include <string>

#include "whisper.h"

#define LOG_TAG "SubNexaWhisper"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static JavaVM *g_vm = nullptr;

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *) {
    g_vm = vm;
    return JNI_VERSION_1_6;
}

static JNIEnv *callbackEnv() {
    JNIEnv *env = nullptr;
    if (g_vm == nullptr) return nullptr;
    if (g_vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) == JNI_OK) return env;
    if (g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return nullptr;
    return env;
}

struct CallbackContext {
    jobject callbacks = nullptr;
    jmethodID onProgress = nullptr;
    jmethodID onSegment = nullptr;
    jmethodID isCancelled = nullptr;
};

static void progressCallback(whisper_context *, whisper_state *, int progress, void *data) {
    auto *ctx = static_cast<CallbackContext *>(data);
    if (ctx == nullptr || ctx->callbacks == nullptr) return;
    JNIEnv *env = callbackEnv();
    if (env != nullptr) env->CallVoidMethod(ctx->callbacks, ctx->onProgress, static_cast<jint>(progress));
}

static void segmentCallback(whisper_context *context, whisper_state *, int nNew, void *data) {
    auto *ctx = static_cast<CallbackContext *>(data);
    if (ctx == nullptr || ctx->callbacks == nullptr) return;
    JNIEnv *env = callbackEnv();
    if (env == nullptr) return;
    const int total = whisper_full_n_segments(context);
    for (int i = total - nNew; i < total; ++i) {
        if (i < 0) continue;
        const int64_t t0 = whisper_full_get_segment_t0(context, i);
        const int64_t t1 = whisper_full_get_segment_t1(context, i);
        const char *text = whisper_full_get_segment_text(context, i);
        if (text == nullptr) continue;
        jstring jtext = env->NewStringUTF(text);
        env->CallVoidMethod(
            ctx->callbacks, ctx->onSegment,
            static_cast<jlong>(t0 * 10), static_cast<jlong>(t1 * 10), jtext
        );
        env->DeleteLocalRef(jtext);
    }
}

static bool abortCallback(void *data) {
    auto *ctx = static_cast<CallbackContext *>(data);
    if (ctx == nullptr || ctx->callbacks == nullptr) return false;
    JNIEnv *env = callbackEnv();
    if (env == nullptr) return false;
    return env->CallBooleanMethod(ctx->callbacks, ctx->isCancelled) == JNI_TRUE;
}

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeVersion(JNIEnv *env, jclass) {
    const char *version = whisper_version();
    return env->NewStringUTF(version != nullptr ? version : "unknown");
}

JNIEXPORT jint JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeLanguageCount(JNIEnv *, jclass) {
    return whisper_lang_max_id() + 1;
}

JNIEXPORT jstring JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeLanguageCode(JNIEnv *env, jclass, jint id) {
    const char *code = whisper_lang_str(static_cast<int>(id));
    return code != nullptr ? env->NewStringUTF(code) : nullptr;
}

JNIEXPORT jstring JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeLanguageName(JNIEnv *env, jclass, jint id) {
    const char *name = whisper_lang_str_full(static_cast<int>(id));
    return name != nullptr ? env->NewStringUTF(name) : nullptr;
}

JNIEXPORT jlong JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeInit(
        JNIEnv *env, jclass, jstring path, jint threads) {
    (void) threads; // n_threads is a parameter of whisper_full, not of the context.
    const char *chars = env->GetStringUTFChars(path, nullptr);
    if (chars == nullptr) return 0;
    whisper_context_params params = whisper_context_default_params();
    params.use_gpu = false;
    whisper_context *context = whisper_init_from_file_with_params(chars, params);
    env->ReleaseStringUTFChars(path, chars);
    if (context == nullptr) LOGE("Could not load the Whisper model");
    return reinterpret_cast<jlong>(context);
}

JNIEXPORT void JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeFree(JNIEnv *, jclass, jlong pointer) {
    whisper_free(reinterpret_cast<whisper_context *>(pointer));
}

JNIEXPORT jint JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeTranscribe(
        JNIEnv *env, jclass, jlong pointer, jfloatArray pcm,
        jstring language, jboolean translate, jint threads, jint offsetMs,
        jstring initialPrompt, jobject callbacks) {
    auto *context = reinterpret_cast<whisper_context *>(pointer);
    if (context == nullptr) return -1;
    const jsize count = env->GetArrayLength(pcm);
    jfloat *samples = env->GetFloatArrayElements(pcm, nullptr);
    if (samples == nullptr) return -1;

    CallbackContext contextForCallbacks;
    if (callbacks != nullptr) {
        jclass callbackClass = env->GetObjectClass(callbacks);
        contextForCallbacks.callbacks = env->NewGlobalRef(callbacks);
        contextForCallbacks.onProgress = env->GetMethodID(callbackClass, "onProgress", "(I)V");
        contextForCallbacks.onSegment = env->GetMethodID(callbackClass, "onSegment", "(JJLjava/lang/String;)V");
        contextForCallbacks.isCancelled = env->GetMethodID(callbackClass, "isCancelled", "()Z");
    }

    whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_realtime = false;
    params.print_progress = false;
    params.print_timestamps = false;
    params.print_special = false;
    params.n_threads = threads;
    params.offset_ms = static_cast<int>(offsetMs);
    params.translate = translate == JNI_TRUE;
    params.language = nullptr;
    params.detect_language = true;
    if (language != nullptr) {
        const char *langChars = env->GetStringUTFChars(language, nullptr);
        if (langChars != nullptr) {
            if (std::strcmp(langChars, "auto") != 0 && std::strlen(langChars) > 0) {
                params.language = langChars;
                params.detect_language = false;
            }
        }
    }
    const char *promptChars = nullptr;
    if (initialPrompt != nullptr) promptChars = env->GetStringUTFChars(initialPrompt, nullptr);
    params.initial_prompt = promptChars;
    params.new_segment_callback = &segmentCallback;
    params.new_segment_callback_user_data = &contextForCallbacks;
    params.progress_callback = &progressCallback;
    params.progress_callback_user_data = &contextForCallbacks;
    params.abort_callback = &abortCallback;
    params.abort_callback_user_data = &contextForCallbacks;

    const int result = whisper_full(context, params, samples, static_cast<int>(count));
    LOGE("whisper_full returned %d", result);

    if (promptChars != nullptr) env->ReleaseStringUTFChars(initialPrompt, promptChars);
    if (language != nullptr && params.language != nullptr) {
        env->ReleaseStringUTFChars(language, params.language);
    }
    if (callbacks != nullptr) {
        env->DeleteGlobalRef(contextForCallbacks.callbacks);
    }
    env->ReleaseFloatArrayElements(pcm, samples, JNI_ABORT);
    return static_cast<jint>(result);
}

JNIEXPORT jint JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeSegmentCount(JNIEnv *, jclass, jlong pointer) {
    return whisper_full_n_segments(reinterpret_cast<whisper_context *>(pointer));
}

JNIEXPORT jlong JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeSegmentStart(
        JNIEnv *, jclass, jlong pointer, jint index) {
    return whisper_full_get_segment_t0(reinterpret_cast<whisper_context *>(pointer), index) * 10;
}

JNIEXPORT jlong JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeSegmentEnd(
        JNIEnv *, jclass, jlong pointer, jint index) {
    return whisper_full_get_segment_t1(reinterpret_cast<whisper_context *>(pointer), index) * 10;
}

JNIEXPORT jstring JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeSegmentText(
        JNIEnv *env, jclass, jlong pointer, jint index) {
    const char *text = whisper_full_get_segment_text(reinterpret_cast<whisper_context *>(pointer), index);
    return text != nullptr ? env->NewStringUTF(text) : env->NewStringUTF("");
}

JNIEXPORT jint JNICALL
Java_com_subnexa_engine_whisper_WhisperNative_nativeDetectedLanguage(JNIEnv *, jclass, jlong pointer) {
    return whisper_full_lang_id(reinterpret_cast<whisper_context *>(pointer));
}

} // extern "C"
