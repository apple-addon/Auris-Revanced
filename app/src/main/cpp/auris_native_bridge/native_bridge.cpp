#include <jni.h>
#include <dlfcn.h>
#include <android/log.h>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

#include "loaded_image.h"

namespace {

constexpr const char *TAG = "AurisNativeBridge";
std::atomic<jbyteArray> g_pcm_array{nullptr};
std::atomic<jint> g_pcm_capacity{0};

void *open_engine(const char *name) {
    dlerror();
    return dlopen(name, RTLD_NOW | RTLD_LOCAL | RTLD_NOLOAD);
}

std::string take_dl_error(const char *fallback) {
    const char *error = dlerror();
    return error && *error ? error : fallback;
}

template<typename T>
T symbol(void *handle, const char *name) {
    if (!handle) {
        const char *error = dlerror();
        __android_log_print(ANDROID_LOG_ERROR, TAG, "dlopen before dlsym(%s): %s", name,
                error ? error : "dlopen failed");
        return nullptr;
    }
    dlerror();
    void *address = dlsym(handle, name);
    const char *error = dlerror();
    if (!address || error) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "dlsym(%s): %s", name,
                error ? error : "symbol not found");
    }
    return reinterpret_cast<T>(address);
}

std::string probe_core(const char *library, const std::vector<const char *> &symbols) {
    // Same-namespace path: HiBy and the legacy bare-name probe load through the
    // app class loader. RTLD_NOLOAD never loads anything here.
    void *handle = open_engine(library);
    if (handle) {
        for (const char *name : symbols) {
            dlerror();
            void *address = dlsym(handle, name);
            const char *error = dlerror();
            if (!address || error) {
                std::string message = std::string("dlsym(") + name + ") on " + library + ": " +
                        (error ? error : "symbol not found");
                dlclose(handle);
                return message;
            }
        }
        dlerror();
        if (dlclose(handle) != 0) {
            std::string error = take_dl_error("dlclose failed");
            return std::string("dlclose(") + library + "): " + error;
        }
        return {};
    }
    std::string dlopen_error = take_dl_error("dlopen failed");

    // The PAWS host loads its core through its own DexClassLoader linker
    // namespace. RTLD_NOLOAD only searches the caller's namespace, so resolve
    // the already-mapped image process-wide and read its dynamic symbols.
    auris::LoadedImage image;
    std::string image_error;
    if (!auris::findLoadedImage(library, &image, &image_error)) {
        return std::string("dlopen(") + library + ") with RTLD_NOLOAD: " + dlopen_error +
                "; loaded-image lookup: " + image_error;
    }
    for (const char *name : symbols) {
        uintptr_t address = 0;
        if (!auris::lookupDynamicSymbol(image, name, &address)) {
            return std::string("dlsym(") + name + ") in " + image.path +
                    ": symbol not found";
        }
    }
    __android_log_print(ANDROID_LOG_INFO, TAG,
            "probe %s via loaded-image lookup: %s base=%p", library, image.path.c_str(),
            reinterpret_cast<void *>(image.base));
    return {};
}

bool known_engine(const char *engine) {
    return std::strcmp(engine, "auriscore") == 0 || std::strcmp(engine, "hibyservice") == 0;
}

std::string probe_engine(const char *engine, const char *library) {
    if (std::strcmp(engine, "auriscore") == 0) {
        return probe_core(library, {
                "JNI_OnLoad", "pa_register_dsp", "pa_register_output", "pa_alloc_plugin_context"});
    }
    if (std::strcmp(engine, "hibyservice") == 0) {
        return probe_core(library, {
                "JNI_OnLoad",
                "Java_com_hiby_music_sdk_util_OtHiByTrackUtils_createTrack",
                "Java_com_hiby_music_sdk_util_OtHiByTrackUtils_write",
                "Java_com_hiby_music_sdk_util_DspUtil_OnDspAdd",
                "Java_com_hiby_music_sdk_util_DspUtil_SetDspInfoFloat"});
    }
    return "Unknown native engine probe";
}

using CreateTrack = jint (*)(JNIEnv *, jclass, jint, jint, jint, jint);
using WriteTrack = jint (*)(JNIEnv *, jclass, jbyteArray, jint);
using IntCall = jint (*)(JNIEnv *, jclass);
using ConsumedCall = jlong (*)(JNIEnv *, jclass, jlongArray);

CreateTrack create_track() {
    static auto fn = symbol<CreateTrack>(open_engine("libhibyservice.so"),
            "Java_com_hiby_music_sdk_util_OtHiByTrackUtils_createTrack");
    return fn;
}

WriteTrack write_track() {
    static auto fn = symbol<WriteTrack>(open_engine("libhibyservice.so"),
            "Java_com_hiby_music_sdk_util_OtHiByTrackUtils_write");
    return fn;
}

IntCall int_call(const char *name) {
    return symbol<IntCall>(open_engine("libhibyservice.so"), name);
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativeProbe(
        JNIEnv *env, jobject, jstring engine) {
    const char *name = env->GetStringUTFChars(engine, nullptr);
    if (!name) return nullptr;
    std::string error;
    if (std::strcmp(name, "auriscore") == 0) {
        error = probe_engine(name, "libauriscore.so");
    } else if (std::strcmp(name, "hibyservice") == 0) {
        error = probe_engine(name, "libhibyservice.so");
    } else {
        error = "Unknown native engine probe";
    }
    env->ReleaseStringUTFChars(engine, name);
    return env->NewStringUTF(error.empty() ? "OK" : error.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativeProbeLibrary(
        JNIEnv *env, jobject, jstring engine, jstring absolute_path) {
    const char *name = env->GetStringUTFChars(engine, nullptr);
    if (!name) return nullptr;
    if (!known_engine(name)) {
        std::string result = std::string("FAIL|") + name + "|Unknown native engine probe";
        env->ReleaseStringUTFChars(engine, name);
        return env->NewStringUTF(result.c_str());
    }
    if (!absolute_path) {
        std::string result = std::string("FAIL|") + name + "|absolutePath is null";
        env->ReleaseStringUTFChars(engine, name);
        return env->NewStringUTF(result.c_str());
    }
    const char *path = env->GetStringUTFChars(absolute_path, nullptr);
    if (!path) {
        env->ReleaseStringUTFChars(engine, name);
        return nullptr;
    }
    std::string path_copy(path);
    env->ReleaseStringUTFChars(absolute_path, path);

    std::string result;
    if (path_copy.empty() || path_copy.front() != '/') {
        result = std::string("FAIL|") + name + "|Expected a non-empty absolute path: " + path_copy;
    } else {
        std::string error = probe_engine(name, path_copy.c_str());
        if (error.empty()) {
            result = std::string("OK|") + name + "|handle_ready";
        } else {
            result = std::string("FAIL|") + name + "|" + error;
        }
    }
    env->ReleaseStringUTFChars(engine, name);
    return env->NewStringUTF(result.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativeProbeHibyPlugins(
        JNIEnv *env, jobject, jobjectArray plugin_absolute_paths) {
    auto fail = [env](const std::string &reason) {
        std::string result = "FAIL|hiby_plugins|" + reason;
        return env->NewStringUTF(result.c_str());
    };
    if (!plugin_absolute_paths) return fail("Plugin path array is null");
    jsize count = env->GetArrayLength(plugin_absolute_paths);
    if (count != 4) {
        return fail("Expected exactly 4 paths, got " + std::to_string(count));
    }
    for (jsize index = 0; index < count; ++index) {
        auto element = static_cast<jstring>(env->GetObjectArrayElement(plugin_absolute_paths, index));
        if (!element) return fail("Null path at index " + std::to_string(index));
        const char *path = env->GetStringUTFChars(element, nullptr);
        if (!path) {
            env->DeleteLocalRef(element);
            return nullptr;
        }
        std::string path_copy(path);
        env->ReleaseStringUTFChars(element, path);
        env->DeleteLocalRef(element);
        if (path_copy.empty()) return fail("Empty path at index " + std::to_string(index));
        if (path_copy.front() != '/') return fail(path_copy + ": not an absolute link path");

        dlerror();
        void *handle = dlopen(path_copy.c_str(), RTLD_NOW | RTLD_LOCAL);
        if (!handle) {
            std::string error = take_dl_error("dlopen failed");
            return fail(path_copy + ": dlopen(RTLD_NOW+RTLD_LOCAL): " + error);
        }
        dlerror();
        if (dlclose(handle) != 0) {
            std::string error = take_dl_error("dlclose failed");
            return fail(path_copy + ": dlclose: " + error);
        }
    }
    return env->NewStringUTF("OK|hiby_plugins|count=4");
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePrepareHibyBuffer(
        JNIEnv *env, jobject, jint capacity) {
    if (capacity <= 0) return -1;
    jbyteArray old = g_pcm_array.exchange(nullptr);
    if (old) env->DeleteGlobalRef(old);
    g_pcm_capacity.store(0);
    jbyteArray local = env->NewByteArray(capacity);
    if (!local) return -2;
    jbyteArray global = static_cast<jbyteArray>(env->NewGlobalRef(local));
    env->DeleteLocalRef(local);
    if (!global) return -3;
    g_pcm_array.store(global);
    g_pcm_capacity.store(capacity);
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativeCreateHibyTrack(
        JNIEnv *env, jobject, jint sample_rate, jint channels, jint sample_bits, jint format_type) {
    auto fn = create_track();
    return fn ? fn(env, nullptr, sample_rate, channels, sample_bits, format_type) : -1001;
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativeWriteHibyPcm(
        JNIEnv *env, jobject, jobject buffer, jint byte_count) {
    if (byte_count < 0 || byte_count > g_pcm_capacity.load()) return -1002;
    auto *input = static_cast<const uint8_t *>(env->GetDirectBufferAddress(buffer));
    if (!input || byte_count == 0) return byte_count == 0 ? 0 : -1003;
    jbyteArray array = g_pcm_array.load();
    if (!array) return -1004;
    auto fn = write_track();
    if (!fn) return -1005;
    auto *output = static_cast<jbyte *>(env->GetPrimitiveArrayCritical(array, nullptr));
    if (!output) return -1006;
    std::memcpy(output, input, static_cast<size_t>(byte_count));
    env->ReleasePrimitiveArrayCritical(array, output, 0);
    // One preallocated array, no heap allocation and no thread attach/detach.
    return fn(env, nullptr, array, byte_count);
}

#define HIBY_INT_METHOD(kotlin_name, native_name) \
JNIEXPORT jint JNICALL \
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_##kotlin_name( \
        JNIEnv *env, jobject) { \
    auto fn = int_call(native_name); \
    return fn ? fn(env, nullptr) : -1007; \
}

HIBY_INT_METHOD(nativeHibyStreamStart,
        "Java_com_hiby_music_sdk_util_OtHiByTrackUtils_streamStart")
HIBY_INT_METHOD(nativeHibyStreamEnd,
        "Java_com_hiby_music_sdk_util_OtHiByTrackUtils_streamEnd")
HIBY_INT_METHOD(nativeHibyRelease,
        "Java_com_hiby_music_sdk_util_OtHiByTrackUtils_release")
HIBY_INT_METHOD(nativeHibyDestruct,
        "Java_com_hiby_music_sdk_util_OtHiByTrackUtils_destruct")
HIBY_INT_METHOD(nativeHibyLatency,
        "Java_com_hiby_music_sdk_util_OtHiByTrackUtils_latency")

JNIEXPORT jlong JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativeHibyNowConsumed(
        JNIEnv *env, jobject, jlongArray output) {
    auto fn = symbol<ConsumedCall>(open_engine("libhibyservice.so"),
            "Java_com_hiby_music_sdk_util_OtHiByTrackUtils_nowConsumed");
    if (!fn) return -1008;
    // The packaged ARM64 and ARMv7 entry points return consumed frames and
    // mirror the same value into output. Zero is valid consumption and a
    // negative return is an error; never replace either with array contents.
    return fn(env, nullptr, output);
}

JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativeCloseHiby(
        JNIEnv *env, jobject) {
    jbyteArray old = g_pcm_array.exchange(nullptr);
    if (old) env->DeleteGlobalRef(old);
    g_pcm_capacity.store(0);
}

JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativeSetObjectField(
        JNIEnv *env, jobject, jobject target, jstring field_name, jstring field_signature,
        jobject value) {
    if (!target || !field_name || !field_signature || !value) return -1;
    const char *name = env->GetStringUTFChars(field_name, nullptr);
    if (!name) return -1;
    const char *signature = env->GetStringUTFChars(field_signature, nullptr);
    if (!signature) {
        env->ReleaseStringUTFChars(field_name, name);
        return -1;
    }
    jclass type = env->GetObjectClass(target);
    if (!type) {
        env->ReleaseStringUTFChars(field_signature, signature);
        env->ReleaseStringUTFChars(field_name, name);
        return -2;
    }
    jfieldID field = env->GetFieldID(type, name, signature);
    env->ReleaseStringUTFChars(field_signature, signature);
    env->ReleaseStringUTFChars(field_name, name);
    env->DeleteLocalRef(type);
    if (!field) {
        env->ExceptionClear();
        __android_log_print(ANDROID_LOG_ERROR, TAG,
                "nativeSetObjectField: java.lang.Object field lookup failed");
        return -3;
    }
    // JNI field writes intentionally skip ART's reflective final-field check.
    env->SetObjectField(target, field, value);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return -4;
    }
    return 0;
}

} // extern "C"
