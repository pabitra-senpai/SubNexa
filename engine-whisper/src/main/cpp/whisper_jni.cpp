// JNI bridge for SubNexa. All functions here are thin wrappers over the
// documented C API of whisper.cpp v1.9.6 (include/whisper.h).
#include <jni.h>
#include <android/log.h>
#include <cstdlib>
#include <cstring>

#include "whisper.h"

#define LOG_TAG "SubNexaWhisper"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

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

} // extern "C"
