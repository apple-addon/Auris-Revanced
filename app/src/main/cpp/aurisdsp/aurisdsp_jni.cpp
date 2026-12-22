#include <algorithm>
#include <jni.h>

#include <cmath>
#include <cstdint>
#include <memory>

#include <soxr.h>

#include "aurisdsp_core.h"
#include "auris_dsd_modulator.h"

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
    config->precision64 = static_cast<int>(next());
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

struct SoxrStream {
    soxr_t handle = nullptr;
    int inRate = 0;
    int outRate = 0;
    int channels = 0;
};

extern "C" JNIEXPORT jlong JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeResamplerCreate(
        JNIEnv *, jobject, jint inRate, jint outRate, jint channels,
        jint cutoffPermille, jint phase, jboolean steep) {
    if (inRate <= 0 || outRate <= 0 || channels < 1 || channels > 2) return 0;
    // Phase and steepness belong to the recipe, the first argument. In the
    // second (flags) the same numbers mean double precision and variable rate.
    soxr_quality_spec_t quality = soxr_quality_spec(
        SOXR_VHQ | (phase == 1 ? SOXR_MINIMUM_PHASE : phase == 2 ? SOXR_INTERMEDIATE_PHASE : SOXR_LINEAR_PHASE) |
            (steep ? SOXR_STEEP_FILTER : 0), 0);
    // Steep is soxr's own pass band, which the cutoff may widen but not undo.
    const double cutoff = static_cast<double>(std::clamp<int>(cutoffPermille, 800, 997)) / 1000.0;
    quality.passband_end = steep ? std::max(cutoff, quality.passband_end) : cutoff;
    quality.stopband_begin = 1.0;
    soxr_io_spec_t io = soxr_io_spec(SOXR_FLOAT32_I, SOXR_FLOAT32_I);
    soxr_error_t error = nullptr;
    auto *stream = new SoxrStream();
    stream->inRate = inRate;
    stream->outRate = outRate;
    stream->channels = channels;
    stream->handle = soxr_create(inRate, outRate, channels, &error, &io, &quality, nullptr);
    if (!stream->handle || error) {
        delete stream;
        return 0;
    }
    return reinterpret_cast<jlong>(stream);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeResamplerProcess(
        JNIEnv *env, jobject, jlong handle, jfloatArray input, jint inputFrames,
        jfloatArray output, jint outputCapacityFrames) {
    auto *stream = reinterpret_cast<SoxrStream *>(handle);
    if (!stream || !input || !output) return -1;
    auto *source = env->GetFloatArrayElements(input, nullptr);
    auto *target = env->GetFloatArrayElements(output, nullptr);
    if (!source || !target) {
        if (source) env->ReleaseFloatArrayElements(input, source, JNI_ABORT);
        if (target) env->ReleaseFloatArrayElements(output, target, JNI_ABORT);
        return -1;
    }
    size_t inputDone = 0;
    size_t outputDone = 0;
    soxr_error_t error = soxr_process(
        stream->handle, source, static_cast<size_t>(inputFrames), &inputDone,
        target, static_cast<size_t>(outputCapacityFrames), &outputDone);
    env->ReleaseFloatArrayElements(input, source, JNI_ABORT);
    env->ReleaseFloatArrayElements(output, target, 0);
    if (error) return -1;
    return static_cast<jint>(outputDone);
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeResamplerReset(
        JNIEnv *, jobject, jlong handle) {
    auto *stream = reinterpret_cast<SoxrStream *>(handle);
    if (stream && stream->handle) soxr_clear(stream->handle);
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeResamplerDestroy(
        JNIEnv *, jobject, jlong handle) {
    auto *stream = reinterpret_cast<SoxrStream *>(handle);
    if (!stream) return;
    if (stream->handle) soxr_delete(stream->handle);
    delete stream;
}

// ---- DSD Remastering: PCM (8x base rate) -> 1-bit DSD bytes ----

extern "C" JNIEXPORT jlong JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeDsdCreate(
        JNIEnv *, jobject, jint channels, jint upFactor, jdouble gainDb) {
    auto *m = new aurisdsp::DsdModulator();
    if (!m->configure(channels, upFactor, gainDb)) {
        delete m;
        return 0;
    }
    return reinterpret_cast<jlong>(m);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeDsdProcess(
        JNIEnv *env, jobject, jlong handle, jfloatArray input, jint frames, jbyteArray output) {
    auto *m = reinterpret_cast<aurisdsp::DsdModulator *>(handle);
    if (!m || !input || !output || frames <= 0) return -1;
    const jsize outLen = env->GetArrayLength(output);
    auto *in = static_cast<float *>(env->GetPrimitiveArrayCritical(input, nullptr));
    auto *out = static_cast<uint8_t *>(env->GetPrimitiveArrayCritical(output, nullptr));
    int written = -1;
    if (in && out) written = m->process(in, frames, out, outLen);
    if (out) env->ReleasePrimitiveArrayCritical(output, out, 0);
    if (in) env->ReleasePrimitiveArrayCritical(input, in, JNI_ABORT);
    return written;
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeDsdReset(
        JNIEnv *, jobject, jlong handle) {
    auto *m = reinterpret_cast<aurisdsp::DsdModulator *>(handle);
    if (m) m->reset();
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeDsdLoopResets(
        JNIEnv *, jobject, jlong handle) {
    auto *m = reinterpret_cast<aurisdsp::DsdModulator *>(handle);
    return m ? static_cast<jlong>(m->resets()) : 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_music_bitchord_playback_audio_AurisDspNative_nativeDsdDestroy(
        JNIEnv *, jobject, jlong handle) {
    delete reinterpret_cast<aurisdsp::DsdModulator *>(handle);
}
