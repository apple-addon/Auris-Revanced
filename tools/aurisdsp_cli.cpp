#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#include "aurisdsp_core.h"

using auris::dsp::BandConfig;
using auris::dsp::Config;
using auris::dsp::Engine;

namespace {
constexpr double kPi = 3.14159265358979323846;

double rms(const std::vector<double> &data, int channels, int from, int to) {
    double sum = 0.0;
    int count = 0;
    for (int i = from; i < to; ++i) {
        for (int c = 0; c < channels; ++c) {
            const double v = data[static_cast<size_t>(i) * channels + c];
            sum += v * v;
            ++count;
        }
    }
    return count ? std::sqrt(sum / count) : 0.0;
}

Config baseConfig(int rate, int channels) {
    Config config;
    config.sampleRate = rate;
    config.channels = channels;
    return config;
}

Config oneBand(int rate, double frequency, double gain, double q, int shape = 0) {
    Config config = baseConfig(rate, 2);
    config.bandCount = 1;
    auto &band = config.bands[0];
    band.frequencyHz = frequency;
    band.gainDb = gain;
    band.q = q;
    band.shape = shape;
    band.channel = 0;
    band.enabled = 1;
    return config;
}

std::vector<double> sine(int rate, double frequency, int frames, double amplitude = 0.1) {
    std::vector<double> data(static_cast<size_t>(frames) * 2);
    for (int i = 0; i < frames; ++i) {
        const double v = amplitude * std::sin(2.0 * kPi * frequency * i / rate);
        data[static_cast<size_t>(i) * 2] = v;
        data[static_cast<size_t>(i) * 2 + 1] = v;
    }
    return data;
}

void printKey(const char *key, double value) {
    std::printf("\"%s\": %.9f", key, value);
}
}  // namespace

int main(int argc, char **argv) {
    if (argc < 3) {
        std::fprintf(stderr, "usage: aurisdsp_cli <test> <rate> [args]\n");
        return 2;
    }
    const std::string test = argv[1];
    const int rate = std::atoi(argv[2]);
    Engine engine;
    engine.configure(rate, 2);

    if (test == "flat") {
        auto data = sine(rate, 1000.0, rate);
        auto input = data;
        Config config = baseConfig(rate, 2);
        engine.pushConfig(config);
        engine.processDouble(data.data(), rate);
        const double in = rms(input, 2, rate / 3, rate);
        const double out = rms(data, 2, rate / 3, rate);
        std::printf("{");
        printKey("inputRms", in);
        std::printf(", ");
        printKey("outputRms", out);
        std::printf(", ");
        printKey("residualDb", 20.0 * std::log10(std::max(out, 1e-15) / std::max(in, 1e-15)));
        std::printf("}\n");
        return 0;
    }
    if (test == "peak") {
        const double frequency = argc > 3 ? std::atof(argv[3]) : 1000.0;
        const double gain = argc > 4 ? std::atof(argv[4]) : 6.0;
        const double q = argc > 5 ? std::atof(argv[5]) : 1.0;
        const int shape = argc > 6 ? std::atoi(argv[6]) : 0;
        auto data = sine(rate, frequency, rate);
        auto input = data;
        engine.pushConfig(oneBand(rate, frequency, gain, q, shape));
        engine.processDouble(data.data(), rate);
        const double in = rms(input, 2, rate / 3, rate);
        const double out = rms(data, 2, rate / 3, rate);
        std::printf("{");
        printKey("gainDb", 20.0 * std::log10(std::max(out, 1e-15) / std::max(in, 1e-15)));
        std::printf(", ");
        printKey("peak", rms(data, 2, rate / 3, rate));
        std::printf("}\n");
        return 0;
    }
    if (test == "reverb") {
        const double size = argc > 3 ? std::atof(argv[3]) : 0.5;
        Config config = baseConfig(rate, 2);
        config.reverbEnabled = 1;
        config.reverbSize = size;
        config.reverbDamp = argc > 4 ? std::atof(argv[4]) : 0.2;
        config.reverbFilter = argc > 5 ? std::atof(argv[5]) : 0.8;
        config.reverbFade = argc > 6 ? std::atof(argv[6]) : 0.5;
        config.reverbPreDelay = argc > 7 ? std::atof(argv[7]) : 0.0;
        config.reverbPreDelayMix = argc > 8 ? std::atof(argv[8]) : 0.0;
        config.reverbMix = argc > 9 ? std::atof(argv[9]) : 1.0;
        engine.pushConfig(config);
        const int frames = rate * 3;
        std::vector<double> data(static_cast<size_t>(frames) * 2, 0.0);
        data[0] = 0.5;
        data[1] = 0.5;
        engine.processDouble(data.data(), frames);
        double peak = 0.0;
        for (int i = 0; i < frames; ++i) {
            peak = std::max(peak, std::abs(data[static_cast<size_t>(i) * 2]));
        }
        int lastAbove = 0;
        const double threshold = std::max(peak * 0.01, 1e-12);
        for (int i = 0; i < frames; ++i) {
            const double v = std::abs(data[static_cast<size_t>(i) * 2]);
            if (v > threshold) lastAbove = i;
        }
        std::printf("{");
        printKey("tailRms100_500", rms(data, 2, rate / 10, rate / 2));
        std::printf(", ");
        printKey("lastAbove40DbSeconds", static_cast<double>(lastAbove) / rate);
        std::printf(", ");
        printKey("peak", peak);
        std::printf("}\n");
        return 0;
    }
    if (test == "compressor") {
        const bool enabled = argc > 3 ? std::atoi(argv[3]) != 0 : true;
        Config config = baseConfig(rate, 2);
        config.compressorEnabled = enabled ? 1 : 0;
        config.compressorThresholdDb = -20.0;
        config.compressorRatio = 4.0;
        config.compressorAttackMs = 5.0;
        config.compressorReleaseMs = 100.0;
        config.compressorKneeDb = 0.0;
        engine.pushConfig(config);
        auto data = sine(rate, 1000.0, rate * 2, 0.7);
        engine.processDouble(data.data(), rate * 2);
        std::printf("{");
        printKey("rms", rms(data, 2, rate, rate * 2));
        std::printf("}\n");
        return 0;
    }
    if (test == "limiter") {
        const bool enabled = argc > 3 ? std::atoi(argv[3]) != 0 : true;
        Config config = baseConfig(rate, 2);
        config.limiterEnabled = enabled ? 1 : 0;
        config.limiterCeilingDb = -0.3;
        config.limiterTruePeak = 1;
        engine.pushConfig(config);
        auto data = sine(rate, 1000.0, rate, 4.0);
        engine.processDouble(data.data(), rate);
        double peak = 0.0;
        for (int i = rate / 3; i < rate; ++i) {
            peak = std::max(peak, std::abs(data[static_cast<size_t>(i) * 2]));
        }
        std::printf("{");
        printKey("peak", peak);
        std::printf(", ");
        printKey("rms", rms(data, 2, rate / 3, rate));
        std::printf(", ");
        printKey("truePeak", engine.telemetry().truePeak);
        std::printf("}\n");
        return 0;
    }
    if (test == "stress") {
        Config config = baseConfig(rate, 2);
        config.bandCount = 20;
        for (int i = 0; i < 20; ++i) {
            config.bands[i].frequencyHz = 30.0 * std::pow(700.0, i / 19.0);
            config.bands[i].gainDb = 50.0;
            config.bands[i].q = 1.0;
            config.bands[i].shape = 0;
            config.bands[i].enabled = 1;
        }
        config.limiterEnabled = 1;
        config.limiterTruePeak = 1;
        config.limiterCeilingDb = -0.3;
        engine.pushConfig(config);
        const int frames = rate * 60;
        std::vector<double> data(static_cast<size_t>(frames) * 2);
        std::uint32_t seed = 0x12345678u;
        for (int i = 0; i < frames; ++i) {
            seed = seed * 1664525u + 1013904223u;
            const double noise = (static_cast<double>(seed) / 4294967296.0 - 0.5) * 0.2;
            data[static_cast<size_t>(i) * 2] = noise;
            data[static_cast<size_t>(i) * 2 + 1] = -noise;
        }
        engine.processDouble(data.data(), frames);
        double peak = 0.0;
        bool finite = true;
        for (double v : data) {
            if (!std::isfinite(v)) finite = false;
            peak = std::max(peak, std::abs(v));
        }
        std::printf("{");
        printKey("finite", finite ? 1 : 0);
        std::printf(", ");
        printKey("peak", peak);
        std::printf(", ");
        printKey("truePeak", engine.telemetry().truePeak);
        std::printf("}\n");
        return 0;
    }
    if (test == "resample") {
        const double outRate = argc > 3 ? std::atof(argv[3]) : 48000.0;
        const int frames = rate;
        std::vector<float> input(static_cast<size_t>(frames) * 2);
        for (int i = 0; i < frames; ++i) {
            const float v = static_cast<float>(0.1 * std::sin(2.0 * kPi * 19000.0 * i / rate));
            input[static_cast<size_t>(i) * 2] = v;
            input[static_cast<size_t>(i) * 2 + 1] = v;
        }
        std::vector<float> output(static_cast<size_t>(frames * outRate / rate + 4096) * 2);
        int outFrames = 0;
        const bool ok = engine.resample(input.data(), frames, rate, outRate, output.data(),
                                        static_cast<int>(output.size()), &outFrames, 970, 0);
        std::printf("{");
        printKey("ok", ok ? 1 : 0);
        std::printf(", ");
        printKey("outFrames", outFrames);
        std::printf("}\n");
        return 0;
    }
    if (test == "dither") {
        const int shaped = argc > 3 ? std::atoi(argv[3]) : 0;
        std::vector<float> input(static_cast<size_t>(rate) * 2);
        for (int i = 0; i < rate; ++i) {
            const float v = static_cast<float>(0.0000316 * std::sin(2.0 * kPi * 1000.0 * i / rate));
            input[static_cast<size_t>(i) * 2] = v;
            input[static_cast<size_t>(i) * 2 + 1] = v;
        }
        std::vector<int16_t> output(static_cast<size_t>(rate) * 2);
        engine.processToInt16(input.data(), rate, output.data(), shaped != 0, shaped);
        double energy = 0.0;
        for (auto v : output) energy += static_cast<double>(v) * v;
        std::printf("{");
        printKey("rmsLsb", std::sqrt(energy / output.size()));
        std::printf("}\n");
        return 0;
    }
    if (test == "zipper") {
        Config config = oneBand(rate, 1000.0, 0.0, 1.0);
        config.preampDb = 0.0;
        engine.pushConfig(config);
        const int frames = rate * 3;
        std::vector<double> data(static_cast<size_t>(frames) * 2);
        for (int i = 0; i < frames; ++i) {
            const double v = 0.5 * std::sin(2.0 * kPi * 1000.0 * i / rate);
            data[static_cast<size_t>(i) * 2] = v;
            data[static_cast<size_t>(i) * 2 + 1] = v;
            if (i % 64 == 0) {
                config.bands[0].gainDb = -6.0 + 12.0 * static_cast<double>(i) / frames;
                engine.pushConfig(config);
            }
        }
        engine.processDouble(data.data(), frames);
        double peak = 0.0;
        for (int i = rate; i < frames; ++i) peak = std::max(peak, std::abs(data[static_cast<size_t>(i) * 2]));
        std::printf("{");
        printKey("peak", peak);
        std::printf("}\n");
        return 0;
    }
    std::fprintf(stderr, "unknown test %s\n", test.c_str());
    return 2;
}
