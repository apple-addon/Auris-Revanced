// Minimal host-side JNI stub used only by paws_bridge_contract_test.cpp.
// The Android build compiles paws_pcm_bridge.cpp against the NDK jni.h; this
// stub exists so the contract test can compile and run on a plain C++17 host.
// See the build command in paws_bridge_contract_test.cpp's header comment.
#pragma once

#include <cstdint>
#include <cstring>
#include <string>
#include <vector>

typedef int32_t jint;
typedef int64_t jlong;
typedef int8_t jbyte;
typedef jint jsize;
typedef uint8_t jboolean;

#define JNIEXPORT __attribute__((visibility("default")))
#define JNICALL

struct _jobject {
    virtual ~_jobject() = default;
};
typedef _jobject *jobject;
typedef jobject jclass;

struct _jarray : _jobject {
    std::vector<jbyte> data;
    explicit _jarray(jsize length) : data(static_cast<size_t>(length), 0) {}
};
typedef _jarray *jbyteArray;

struct _jstring : _jobject {
    std::string value;
};
typedef _jstring *jstring;

// A fake direct java.nio.ByteBuffer handle: the test points it at its storage.
struct FakeDirectBuffer : _jobject {
    uint8_t *data;
    jlong capacity;
    FakeDirectBuffer(uint8_t *data, jlong capacity) : data(data), capacity(capacity) {}
};

struct JNIEnv {
    jbyteArray NewByteArray(jsize length) { return new _jarray(length); }
    jobject NewGlobalRef(jobject object) { return object; }
    void DeleteLocalRef(jobject) {}
    void DeleteGlobalRef(jobject) {}
    void *GetDirectBufferAddress(jobject buffer) {
        return buffer ? static_cast<void *>(static_cast<FakeDirectBuffer *>(buffer)->data) : nullptr;
    }
    jlong GetDirectBufferCapacity(jobject buffer) {
        return buffer ? static_cast<FakeDirectBuffer *>(buffer)->capacity : -1;
    }
    void GetByteArrayRegion(jbyteArray array, jsize start, jsize length, jbyte *destination) {
        if (!array || length <= 0) return;
        std::memcpy(destination, array->data.data() + start, static_cast<size_t>(length));
    }
    bool ExceptionCheck() { return false; }
    const char *GetStringUTFChars(jstring string, bool *) {
        return string ? string->value.c_str() : nullptr;
    }
    void ReleaseStringUTFChars(jstring, const char *) {}
    jstring NewStringUTF(const char *bytes) {
        auto *string = new _jstring;
        if (bytes) string->value = bytes;
        return string;
    }
};
