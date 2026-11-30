// Host contract test for ../paws_pcm_bridge.cpp (Phase 3 Step 53 bridge API).
//
// The bridge translation unit is included directly so the anonymous-namespace
// internals (WAV header builder, SHA-256, VA table, ring, generation fence) are
// reachable. tests/stubs supplies host jni.h / android/log.h; the Android build
// is unaffected (CMakeLists lists sources explicitly).
//
// Build and run from the repo root (see the exact command below):
//   c++ -std=c++17 -O2 -pthread -Wall -Wextra
//     -Iapp/src/main/cpp/paws_reference/tests/stubs
//     app/src/main/cpp/paws_reference/tests/paws_bridge_contract_test.cpp
//     -ldl -o /tmp/opencode/paws_bridge_contract_test
//   /tmp/opencode/paws_bridge_contract_test
//
// No device or runtime claims: this covers the bridge contract only (codes,
// WAV variants, generation fence, ring, tap gating), not PAWS itself.

#include "../paws_pcm_bridge.cpp"

#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include <fcntl.h>
#include <poll.h>
#include <unistd.h>

namespace {

int failures = 0;

void check(bool condition, const char *message) {
    if (!condition) {
        std::fprintf(stderr, "FAIL: %s\n", message);
        ++failures;
    }
}

JNIEnv g_env;

jstring jstr(const std::string &value) {
    auto *string = new _jstring;
    string->value = value;
    return string;
}

// Short wrappers around the extern "C" bridge entry points.
jint callPrepareTap(jstring path, jstring sha) {
    return Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsPrepareTap(
            &g_env, nullptr, path, sha);
}
jint callOpen(jint sampleRate, jint channels, jint pcmFormat) {
    return Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsOpenInput(
            &g_env, nullptr, sampleRate, channels, pcmFormat);
}
jlong callGeneration() {
    return Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsCurrentGeneration(
            &g_env, nullptr);
}
jint callWrite(jobject buffer, jint offset, jint count, jlong generation) {
    return Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsWriteInput(
            &g_env, nullptr, buffer, offset, count, generation);
}
jint callPrepareOutput(jlong generation, jint frameBytes) {
    return Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsPrepareOutput(
            &g_env, nullptr, generation, frameBytes);
}
jint callRead(jlong generation, jlong nativeRef, jint frameBytes, jobject destination) {
    return Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsReadOutput(
            &g_env, nullptr, generation, nativeRef, frameBytes, destination);
}
void callClose(jlong generation) {
    Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsClose(
            &g_env, nullptr, generation);
}
std::string callErrorText(jint code) {
    jstring result =
            Java_com_music_bitchord_playback_reference_ReferenceNativeBridge_nativePawsErrorText(
                    &g_env, nullptr, code);
    std::string text = result->value;
    delete result;
    return text;
}

std::string toHex(const uint8_t *data, size_t length) {
    static const char *HEX = "0123456789abcdef";
    std::string hex;
    for (size_t i = 0; i < length; ++i) {
        hex += HEX[data[i] >> 4];
        hex += HEX[data[i] & 0xF];
    }
    return hex;
}

// Reads exactly length bytes with a timeout so a broken writer thread fails
// the test instead of hanging it.
bool readFully(int fd, uint8_t *out, size_t length) {
    size_t done = 0;
    while (done < length) {
        pollfd descriptor{fd, POLLIN, 0};
        if (::poll(&descriptor, 1, 2000) <= 0) return false;
        const ssize_t count = ::read(fd, out + done, length - done);
        if (count <= 0) return false;
        done += static_cast<size_t>(count);
    }
    return true;
}

uint16_t le16(const uint8_t *p) { return static_cast<uint16_t>(p[0] | (p[1] << 8)); }
uint32_t le32(const uint8_t *p) {
    return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) | (static_cast<uint32_t>(p[3]) << 24);
}

// Scripted replacement for CcPluginService.native_get_samples: the first call
// returns g_fakeResult, later calls return g_fakeRetryResult.
jint g_fakeResult = 0;
jint g_fakeRetryResult = 0;
int g_fakeCalls = 0;
jint fakeGetSamples(JNIEnv *, jclass, jlong, jbyteArray array) {
    ++g_fakeCalls;
    const jint value = g_fakeCalls == 1 ? g_fakeResult : g_fakeRetryResult;
    if (value > 0 && array) {
        const jint limit = static_cast<jint>(array->data.size());
        for (jint i = 0; i < value && i < limit; ++i) {
            array->data[static_cast<size_t>(i)] = static_cast<jbyte>(i & 0xFF);
        }
    }
    return value;
}

void testConstantsAndErrorText() {
    check(RING_BYTES == (1u << 22), "input ring is 4 MiB (1<<22)");
    check(OUTPUT_CAP_BYTES == (1u << 20), "output cap is 1 MiB (1<<20)");
    check(WRITE_POLL_MS == 1, "write poll is 1 ms");
    check(MAX_WRITE_STALL == std::chrono::milliseconds(2000), "write timeout is 2000 ms");

    check(callErrorText(-1) == "PAWS engine not loaded or invalid argument", "errorText(-1)");
    check(callErrorText(-2) == "PAWS pipe closed", "errorText(-2)");
    check(callErrorText(-6) == "PAWS output buffer overflow", "errorText(-6)");
    check(callErrorText(-30) == "PAWS stale generation", "errorText(-30)");
    check(callErrorText(-31) == "PAWS output is not a whole frame", "errorText(-31)");
    check(callErrorText(-40) == "PAWS native VA drift or SHA-256 mismatch", "errorText(-40)");
    check(callErrorText(-50) == "PAWS read timeout", "errorText(-50)");
    check(callErrorText(0) == "PAWS unknown error 0", "errorText(0) is unknown");
    check(callErrorText(-999) == "PAWS unknown error -999", "errorText(-999) is unknown");
}

void testSha256AndVaTable() {
    Sha256 sha;
    sha.init();
    const char *abc = "abc";
    sha.update(reinterpret_cast<const uint8_t *>(abc), 3);
    uint8_t digest[32];
    sha.final(digest);
    check(toHex(digest, 32) ==
          "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
          "sha256(\"abc\") known vector");

    // Multi-block file hashing must match the in-memory streaming hash.
    const std::string path = "/tmp/opencode/paws_bridge_sha256_input.bin";
    const std::string payload(100000, 'a');
    const int fd = ::open(path.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0644);
    check(fd >= 0, "create sha256 input file");
    size_t written = 0;
    while (written < payload.size()) {
        const ssize_t count = ::write(fd, payload.data() + written, payload.size() - written);
        if (count <= 0) break;
        written += static_cast<size_t>(count);
    }
    ::close(fd);
    check(written == payload.size(), "write sha256 input file");
    Sha256 memory;
    memory.init();
    memory.update(reinterpret_cast<const uint8_t *>(payload.data()), payload.size());
    uint8_t memoryDigest[32];
    memory.final(memoryDigest);
    check(sha256FileHex(path.c_str()) == toHex(memoryDigest, 32),
          "sha256FileHex matches in-memory hash over multiple blocks");
    ::unlink(path.c_str());

    const VaEntry *entry =
            findVaEntry("b48e094d1f2adb371e3d461b62fe75bfc21656a1157c29126ceebaa7ac5d1524");
    check(entry != nullptr && entry->getSamplesOffset == 0x31b488,
          "VA table maps the packaged hash to 0x31b488");
    check(findVaEntry(std::string(64, '0')) == nullptr, "VA table rejects an unknown hash");
}

void testWavHeaders() {
    struct Case { jint format; uint16_t tag; uint16_t bits; uint16_t blockAlign; };
    const Case cases[] = {
        {PCM_S16, 1, 16, 4},
        {PCM_S32, 1, 32, 8},
        {PCM_FLOAT32, 3, 32, 8},
        {PCM_S24_PACKED, 1, 24, 6},
    };
    for (const Case &c : cases) {
        uint8_t header[44];
        buildWavHeader(header, 48000, 2, c.format);
        check(std::memcmp(header, "RIFF", 4) == 0 &&
              std::memcmp(header + 8, "WAVEfmt ", 8) == 0 &&
              std::memcmp(header + 36, "data", 4) == 0, "wav chunk markers");
        check(le32(header + 4) == 0xFFFFFFFFU && le32(header + 40) == 0xFFFFFFFFU,
              "wav streaming sizes are 0xFFFFFFFF");
        check(le32(header + 16) == 16, "wav fmt chunk size is 16");
        check(le16(header + 20) == c.tag && le16(header + 34) == c.bits &&
              le16(header + 22) == 2 && le32(header + 24) == 48000 &&
              le16(header + 32) == c.blockAlign && le32(header + 28) == 48000u * c.blockAlign,
              "wav fmt fields match the requested PAWS format");
    }
    check(bytesPerSample(PCM_FLOAT64) == 0, "PCM_FLOAT64 has no tap bytes-per-sample");
}

void testPrepareTapHost() {
    jstring hash = jstr("B48E094D1F2ADB371E3D461B62FE75BFC21656A1157C29126CEEBAA7AC5D1524");
    check(callPrepareTap(nullptr, hash) == -1, "prepareTap rejects a null path");
    check(callPrepareTap(jstr(""), hash) == -1, "prepareTap rejects an empty path");
    check(callPrepareTap(jstr("relative/libauriscore.so"), hash) == -1,
          "prepareTap rejects a non-absolute path");
    // RTLD_NOLOAD on a path that is not loaded in this process fails with -1.
    check(callPrepareTap(jstr("/nonexistent/libauriscore.so"), hash) == -1,
          "prepareTap returns -1 when the engine is not loaded");
#if !defined(__aarch64__)
    // A library that IS loaded passes the NOLOAD probe; off arm64 the VA is
    // unverified, so the tap must fail closed with -40.
    Dl_info info{};
    check(dladdr(reinterpret_cast<void *>(&::read), &info) != 0 && info.dli_fname != nullptr,
          "dladdr resolves a loaded library path");
    const std::string loadedLib = info.dli_fname ? info.dli_fname : "";
    check(!loadedLib.empty() && loadedLib.front() == '/', "loaded library path is absolute");
    check(callPrepareTap(jstr(loadedLib), hash) == -40,
          "prepareTap returns -40 off arm64 (ARM64-only VA)");
#endif
    delete hash;
}

void testRingWraparound() {
    PawsInput input;
    check(input.start(48000, 2, PCM_FLOAT32), "standalone input starts");

    std::atomic<bool> stop{false};
    std::vector<uint8_t> drained;
    drained.reserve(RING_BYTES + 65536);
    std::thread drainer([&] {
        uint8_t chunk[65536];
        while (!stop.load(std::memory_order_acquire)) {
            pollfd descriptor{input.readFd, POLLIN, 0};
            if (::poll(&descriptor, 1, 100) <= 0) continue;
            const ssize_t count = ::read(input.readFd, chunk, sizeof(chunk));
            if (count > 0) drained.insert(drained.end(), chunk, chunk + count);
        }
    });

    // More than one full ring: the head cursor must wrap and stay ordered.
    const size_t total = RING_BYTES + 12345;
    std::vector<uint8_t> pattern(total);
    for (size_t i = 0; i < total; ++i) pattern[i] = static_cast<uint8_t>((i * 31 + 7) & 0xFF);
    size_t produced = 0;
    while (produced < total) {
        const int accepted = input.produce(pattern.data() + produced, total - produced);
        check(accepted >= 0, "produce never errors while draining");
        if (accepted == 0) {
            std::this_thread::yield();
            continue;
        }
        produced += static_cast<size_t>(accepted);
    }
    check(produced == total, "whole pattern accepted across ring wraparound");

    const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(5);
    while (drained.size() < 44 + total && std::chrono::steady_clock::now() < deadline) {
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
    }
    stop.store(true, std::memory_order_release);
    drainer.join();
    check(drained.size() == 44 + total, "every produced byte reached the pipe");
    check(std::memcmp(drained.data() + 44, pattern.data(), total) == 0,
          "wrapped ring preserves byte order");
    input.close();
}

void testGenerationFenceAndPcm() {
    // Format gate: float64 and raw DSD are rejected explicitly.
    check(callOpen(48000, 2, PCM_FLOAT64) == -1, "openInput rejects PCM_FLOAT64");
    check(callOpen(48000, 2, 4711) == -1, "openInput rejects raw DSD/unsupported format");
    check(callOpen(0, 2, PCM_FLOAT32) == -1, "openInput rejects a non-positive rate");
    check(callOpen(48000, 2, PCM_S16) == 0, "openInput accepts PCM_S16");
    const jlong gen1 = callGeneration();
    check(gen1 == 1, "first generation is 1");

    PawsInput *input1 = g_input.load();
    check(input1 != nullptr && input1->generation.load() == gen1, "input generation matches");
    uint8_t header[44];
    check(readFully(input1->readFd, header, sizeof(header)), "read the S16 WAV header");
    check(std::memcmp(header, "RIFF", 4) == 0 && le16(header + 20) == 1 &&
          le16(header + 34) == 16 && le16(header + 32) == 4, "S16 WAV header fields");

    std::vector<uint8_t> pcm(4096);
    for (size_t i = 0; i < pcm.size(); ++i) pcm[i] = static_cast<uint8_t>(i * 7 + 1);
    FakeDirectBuffer pcmBuffer{pcm.data(), static_cast<jlong>(pcm.size())};
    check(callWrite(&pcmBuffer, 0, 4096, gen1) == 4096, "writeInput accepts a full block");
    uint8_t echo[4096] = {};
    check(readFully(input1->readFd, echo, sizeof(echo)), "read the echoed PCM");
    check(std::memcmp(echo, pcm.data(), pcm.size()) == 0, "PCM round trip is bit exact");
    check(callWrite(&pcmBuffer, 0, 4, gen1 + 100) == -30, "stale writeInput is -30");
    check(callWrite(&pcmBuffer, -1, 4, gen1) == -1, "negative offset is -1");
    check(callWrite(&pcmBuffer, 0, 5000, gen1) == -1, "over-capacity write is -1");

    check(callPrepareOutput(gen1 + 1, 8192) == -30, "stale prepareOutput is -30");
    check(callPrepareOutput(gen1, 0) == -1, "zero frameBytes is -1");
    check(callPrepareOutput(gen1, 8192) == 0, "prepareOutput accepts 8192");
    check(g_output.load() != nullptr && g_output.load()->capacity.load() == 8192 &&
          g_output.load()->generation.load() == gen1, "output sized by frameBytes");
    check(callPrepareOutput(gen1, 1 << 21) == 0, "prepareOutput accepts oversized frameBytes");
    check(g_output.load()->capacity.load() == static_cast<jint>(1 << 20),
          "output capacity is capped at 1 MiB");

    std::vector<uint8_t> dest(8192, 0);
    FakeDirectBuffer destBuffer{dest.data(), static_cast<jlong>(dest.size())};
    check(callRead(gen1, 0x1234, 8, &destBuffer) == -40, "readOutput without a tap is -40");
    check(callRead(gen1 + 1, 0x1234, 8, &destBuffer) == -30, "stale readOutput is -30");

    g_get_samples.store(&fakeGetSamples);
    g_fakeResult = 16;
    g_fakeRetryResult = 16;
    g_fakeCalls = 0;
    check(callRead(gen1, 0x1234, 8, &destBuffer) == 16, "readOutput returns native bytes");
    check(dest[0] == 0 && dest[15] == 15, "readOutput copies native bytes to the destination");
    g_fakeResult = 12; // 12 % 8 != 0
    g_fakeRetryResult = 12;
    g_fakeCalls = 0;
    check(callRead(gen1, 0x1234, 8, &destBuffer) == -31, "unaligned positive read is -31");
    g_fakeResult = -50;
    g_fakeRetryResult = -50;
    g_fakeCalls = 0;
    check(callRead(gen1, 0x1234, 8, &destBuffer) == -50, "native timeout passes through as -50");

    // -6 at the 1 MiB cap: no room to grow, no retry, -6.
    g_fakeResult = -6;
    g_fakeRetryResult = -6;
    g_fakeCalls = 0;
    check(callRead(gen1, 0x1234, 8, &destBuffer) == -6, "overflow at the cap stays -6");
    check(g_fakeCalls == 1, "no retry when already at the 1 MiB cap");

    // Smaller output: one grow (1024 -> 2048), exactly one retry.
    check(callPrepareOutput(gen1, 1024) == 0, "re-prepare output at 1024 bytes");
    g_fakeResult = -6;
    g_fakeRetryResult = 2048;
    g_fakeCalls = 0;
    check(callRead(gen1, 0x1234, 8, &destBuffer) == 2048, "overflow grows once and retries once");
    check(g_fakeCalls == 2, "exactly one retry after one grow");
    check(g_output.load()->capacity.load() == 2048, "output grew to 2048");
    g_fakeResult = -6;
    g_fakeRetryResult = -6;
    g_fakeCalls = 0;
    check(callRead(gen1, 0x1234, 8, &destBuffer) == -6, "persistent overflow returns -6");
    check(g_fakeCalls == 2 && g_output.load()->capacity.load() == 4096,
          "one more grow + one more retry, then -6");

    // New generation: input swapped atomically, old one retired outside the
    // lock, output reset, stale calls fenced with -30.
    check(callOpen(44100, 2, PCM_FLOAT32) == 0, "second openInput ok");
    const jlong gen2 = callGeneration();
    check(gen2 == gen1 + 1, "generation increments per open");
    PawsInput *input2 = g_input.load();
    check(input2 != nullptr && input2 != input1 && input2->generation.load() == gen2,
          "input atomically swapped");
    check(g_output.load() == nullptr, "output array is reset on the new generation");
    check(readFully(input2->readFd, header, sizeof(header)), "read the Float32 WAV header");
    check(le16(header + 20) == 3 && le16(header + 34) == 32 && le32(header + 24) == 44100,
          "Float32 WAV header fields");
    check(callWrite(&pcmBuffer, 0, 16, gen1) == -30, "previous generation write is -30");
    check(callRead(gen1, 0x1234, 8, &destBuffer) == -30, "previous generation read is -30");
    callClose(gen1); // stale close: no-op
    check(g_input.load() == input2, "stale close leaves the current input alone");
    check(callWrite(&pcmBuffer, 0, 16, gen2) == 16, "current generation write ok");
    uint8_t echo2[16] = {};
    check(readFully(input2->readFd, echo2, sizeof(echo2)) &&
          std::memcmp(echo2, pcm.data(), 16) == 0, "generation-2 PCM round trip");

    // Close: matching generation only, single close, closed pipe afterwards.
    check(callPrepareOutput(gen2, 4096) == 0, "prepareOutput for generation 2");
    callClose(gen2);
    check(g_input.load() == nullptr && g_output.load() == nullptr,
          "close retires input and output");
    check(callWrite(&pcmBuffer, 0, 16, gen2) == -2, "write after close is -2 (closed pipe)");
    check(callRead(gen2, 0x1234, 8, &destBuffer) == -2, "read after close is -2");
    callClose(gen2); // repeated close of the same generation: no-op
    check(g_input.load() == nullptr && g_output.load() == nullptr, "single close semantics");
}

} // namespace

int main() {
    testConstantsAndErrorText();
    testSha256AndVaTable();
    testWavHeaders();
    testPrepareTapHost();
    testRingWraparound();
    testGenerationFenceAndPcm();
    if (failures != 0) {
        std::fprintf(stderr, "%d PAWS bridge contract check(s) failed\n", failures);
        return 1;
    }
    std::printf("PAWS bridge contract checks passed\n");
    return 0;
}
