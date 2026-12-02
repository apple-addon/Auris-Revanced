#include <jni.h>

#include <cmath>
#include <cstdint>
#include <memory>

#include "aurisdsp_core.h"

namespace {

using auris::dsp::BandConfig;
using auris::dsp::Config;
using auris::dsp::Engine;

Engine *fromHandle(jlong handle) {
    return reinterpret_cast<Engine *>(handle);
}

void readConfig(JNIEnv *env, jdoubleArray array, Config *config) {
    const jsize size = env->GetArrayLength(array);
    jdouble *values = env->GetDoubleArrayElements(array, nullptr);
    if (!values) return;
    int index = 0;
    auto next = [&]() -> double { return index < size ? values[index++] : 0.0; };
    config->sampleRate = next();
    config->channels = static_cast<int>(next());
    config->preampDb = next();
    config->headroomDb = next();
    config->stereoWidth = next();
    config->balance = next();
    config->mono = static_cast<int>(next());
    config->reverbEnabled = static_cast<int>(next());
    config->reverbSize = next();
    config->reverbDamp = next();
    config->reverbFilter = next();
    config->reverbFade = next();
    config->reverbPreDelay = next();
    config->reverbPreDelayMix = next();
    config->reverbMix = next();
    config->compressorEnabled = static_cast<int>(next());
    config->compressorThresholdDb = next();
    config->compressorRatio = next();
    config->compressorAttackMs = next();
    config->compressorReleaseMs = next();
    config->compressorKneeDb = next();
    config->compressorMakeupDb = next();
    config->limiterEnabled = static_cast<int>(next());
    config->limiterCeilingDb = next();
    config->limiterTruePeak = static_cast<int>(next());
    config->msebImpulse = next();
    const int bandCount = static_cast<int>(next());
    config->bandCount = bandCount < 0 ? 0 : (bandCount > auris::dsp::kMaxBands
                                                     ? auris::dsp::kMaxBands
                                                     : bandCount);
    for (int band = 0; band < config->bandCount; ++band) {
        config->bands[band].frequencyHz = next();
        config->bands[band].gainDb = next();
        config->bands[band].q = next();
        config->bands[band].shape = static_cast<int>(next());
        config->bands[band].channel = static_cast<int>(next());
        config->bands[band].enabled = static_cast<int>(next());
    }
    env->ReleaseDoubleArrayElements(array, values, JNI_ABORT);
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeCreate(JNIEnv *, jobject,
                                                                  jint sampleRate,
                                                                  jint channels) {
    auto *engine = new Engine();
    engine->configure(sampleRate, channels);
    return reinterpret_cast<jlong>(engine);
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeDestroy(JNIEnv *, jobject,
                                                                   jlong handle) {
    delete fromHandle(handle);
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeConfigure(JNIEnv *, jobject,
                                                                     jlong handle,
                                                                     jint sampleRate,
                                                                     jint channels) {
    if (auto *engine = fromHandle(handle)) engine->configure(sampleRate, channels);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeSetConfig(JNIEnv *env, jobject,
                                                                     jlong handle,
                                                                     jdoubleArray array) {
    auto *engine = fromHandle(handle);
    if (!engine || !array) return JNI_FALSE;
    Config config;
    readConfig(env, array, &config);
    return engine->pushConfig(config) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeProcess(JNIEnv *env, jobject,
                                                                   jlong handle,
                                                                   jfloatArray samples,
                                                                   jint frames) {
    auto *engine = fromHandle(handle);
    if (!engine || !samples || frames <= 0) return;
    auto *data = env->GetFloatArrayElements(samples, nullptr);
    if (!data) return;
    engine->process(data, frames);
    env->ReleaseFloatArrayElements(samples, data, 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeReset(JNIEnv *, jobject,
                                                                 jlong handle) {
    if (auto *engine = fromHandle(handle)) engine->reset();
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeTelemetry(JNIEnv *env, jobject,
                                                                     jlong handle,
                                                                     jdoubleArray out) {
    auto *engine = fromHandle(handle);
    if (!engine || !out) return;
    const auto telemetry = engine->telemetry();
    const jsize size = env->GetArrayLength(out);
    jdouble values[7] = {telemetry.peakLeft, telemetry.peakRight, telemetry.gainReductionDb,
                         telemetry.computedHeadroomDb, telemetry.effectivePreAttenDb,
                         static_cast<double>(telemetry.limiterClipEvents), telemetry.truePeak};
    env->SetDoubleArrayRegion(out, 0, std::min<jsize>(size, 7), values);
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeQuantize16(
        JNIEnv *env, jobject, jlong handle, jfloatArray input, jint frames,
        jbyteArray output, jboolean dither, jint shaped) {
    auto *engine = reinterpret_cast<Engine *>(handle);
    if (!engine || !input || !output || frames <= 0) return;
    auto *samples = env->GetFloatArrayElements(input, nullptr);
    auto *bytes = env->GetByteArrayElements(output, nullptr);
    if (!samples || !bytes) {
        if (samples) env->ReleaseFloatArrayElements(input, samples, JNI_ABORT);
        if (bytes) env->ReleaseByteArrayElements(output, bytes, JNI_ABORT);
        return;
    }
    auto *target = reinterpret_cast<int16_t *>(bytes);
    engine->processToInt16(samples, frames, target, dither == JNI_TRUE, shaped);
    env->ReleaseFloatArrayElements(input, samples, JNI_ABORT);
    env->ReleaseByteArrayElements(output, bytes, 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeQuantize24(
        JNIEnv *env, jobject, jlong handle, jfloatArray input, jint frames,
        jbyteArray output, jboolean dither, jint shaped) {
    auto *engine = reinterpret_cast<Engine *>(handle);
    if (!engine || !input || !output || frames <= 0) return;
    auto *samples = env->GetFloatArrayElements(input, nullptr);
    auto *bytes = env->GetByteArrayElements(output, nullptr);
    if (!samples || !bytes) {
        if (samples) env->ReleaseFloatArrayElements(input, samples, JNI_ABORT);
        if (bytes) env->ReleaseByteArrayElements(output, bytes, JNI_ABORT);
        return;
    }
    engine->processToInt24(samples, frames, reinterpret_cast<uint8_t *>(bytes),
                           dither == JNI_TRUE, shaped);
    env->ReleaseFloatArrayElements(input, samples, JNI_ABORT);
    env->ReleaseByteArrayElements(output, bytes, 0);
}
