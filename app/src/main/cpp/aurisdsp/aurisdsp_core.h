#pragma once

#include <array>
#include <atomic>
#include <cstdint>
#include <vector>

namespace auris::dsp {

constexpr int kMaxBands = 128;
constexpr int kMaxChannels = 2;

enum FilterShape : int {
    kPeak = 0,
    kLowShelf = 1,
    kHighShelf = 2,
    kLowPass = 3,
    kHighPass = 4,
    kBandPass = 5,
    kNotch = 6,
    // PAWS tone knobs: the dry signal plus (10^(G/20) - 1) times a low-pass
    // (bass) or high-pass (treble) of it. Not a shelf: the added part is in
    // phase at the far end only, which gives the tighter PAWS bass.
    kToneBass = 7,
    kToneTreble = 8,
};

struct BandConfig {
    double frequencyHz = 1000.0;
    double gainDb = 0.0;
    double q = 1.0;
    int shape = kPeak;
    // 0 = both, 1 = left, 2 = right.
    int channel = 0;
    int enabled = 1;
};

struct Config {
    double sampleRate = 48000.0;
    int channels = 2;
    double preampDb = 0.0;
    double headroomDb = 0.0;
    double stereoWidth = 1.0;  // 0..2, 1 = identity
    double balance = 0.0;      // -1..1
    int mono = 0;
    int bandCount = 0;
    std::array<BandConfig, kMaxBands> bands{};

    int reverbEnabled = 0;
    double reverbSize = 0.5;
    double reverbDamp = 0.4;
    double reverbFilter = 0.5;
    double reverbFade = 0.5;
    double reverbPreDelay = 0.2;
    double reverbPreDelayMix = 0.4;
    double reverbMix = 0.5;

    int compressorEnabled = 0;
    double compressorThresholdDb = -18.0;
    double compressorRatio = 4.0;
    double compressorAttackMs = 10.0;
    double compressorReleaseMs = 120.0;
    double compressorKneeDb = 6.0;
    double compressorMakeupDb = 0.0;

    int limiterEnabled = 0;
    double limiterCeilingDb = 0.0;
    int limiterTruePeak = 0;

    double msebImpulse = 0.0;  // -1..1

    // 1 = every stage in 64-bit double. 0 = float filter memory, with the
    // signal rounded to float between stages.
    int precision64 = 1;
};

struct Telemetry {
    double peakLeft = 0.0;
    double peakRight = 0.0;
    double gainReductionDb = 0.0;
    double computedHeadroomDb = 0.0;
    double effectivePreAttenDb = 0.0;
    double truePeak = 0.0;
    std::uint64_t limiterClipEvents = 0;
};

class Engine {
public:
    Engine();
    ~Engine();

    void configure(double sampleRate, int channels);
    bool pushConfig(const Config &config);
    void process(float *interleaved, int frames);
    void reset();
    Telemetry telemetry() const;

    // Host / test helpers.
    void processDouble(double *interleaved, int frames);
    bool resample(const float *input, int inputFrames, double inputRate,
                  double outputRate, float *output, int outputCapacity,
                  int *outputFrames, int cutoffPermille, int phase);
    void processToInt16(const float *input, int frames, int16_t *output,
                        bool dither, int shaped);
    void processToInt24(const float *input, int frames, uint8_t *output,
                        bool dither, int shaped);

private:
    long quantizeSample(double input, int channel, int bits, bool dither, int mode);
    struct Biquad {
        double b0 = 1.0, b1 = 0.0, b2 = 0.0, a1 = 0.0, a2 = 0.0;
        double z1[2] = {0.0, 0.0};
        double z2[2] = {0.0, 0.0};
        int channel = 0;
        bool enabled = false;
    };

    struct OnePole {
        double z = 0.0;
        double a = 0.0;
    };

    struct Comb {
        std::vector<double> buffer;
        int index = 0;
        double filterStore = 0.0;
    };

    struct AllPass {
        std::vector<double> buffer;
        int index = 0;
    };

    void applyConfig(const Config &config);
    void computeBandCoefficients();
    void smoothControls();
    void processSample(double &left, double &right);
    template <typename Real>
    void processBands(double &left, double &right);
    void processReverb(double &left, double &right);
    void processCompressor(double &left, double &right);
    void processLimiter(double &left, double &right);
    void resetState();
    void clearReverb();
    void configureReverb();
    void clearLimiter();
    void configureLimiter();
    static double biquadMagnitudeDb(const BandConfig &band, double frequency, double sampleRate);
    static void rbj(const BandConfig &band, double sampleRate, Biquad &out);

    double sampleRate_ = 48000.0;
    int channels_ = 2;
    Config config_{};
    bool configured_ = false;

    std::array<Biquad, kMaxBands> bands_{};
    int activeBands_ = 0;
    double preampLinear_ = 1.0;
    double currentPreampLinear_ = 1.0;
    double preampStep_ = 1.0;

    double width_ = 1.0;
    double targetWidth_ = 1.0;
    double balance_ = 0.0;
    double targetBalance_ = 0.0;
    int mono_ = 0;
    double monoAmount_ = 0.0;
    double targetMonoAmount_ = 0.0;
    double reverbAmount_ = 0.0;
    double targetReverbAmount_ = 0.0;
    double compAmount_ = 0.0;
    double targetCompAmount_ = 0.0;
    double limiterAmount_ = 0.0;
    double targetLimiterAmount_ = 0.0;
    double controlStep_ = 0.0;
    bool controlsInitialized_ = false;

    // Per-band click-free gain / wet-mix smoothing.
    std::array<double, kMaxBands> bandGainDb_{};
    std::array<double, kMaxBands> bandTargetGainDb_{};
    std::array<double, kMaxBands> bandMix_{};
    std::array<double, kMaxBands> bandTargetMix_{};
    std::array<double, kMaxBands> bandFreq_{};
    std::array<double, kMaxBands> bandQ_{};
    std::array<int, kMaxBands> bandShape_{};
    std::array<int, kMaxBands> bandChannel_{};

    // Transient shaper state.
    double fastEnv_ = 0.0;
    double fastEnvStep_ = 0.046;
    double slowEnvStep_ = 0.0021;
    double slowEnv_ = 0.0;
    double transientAmount_ = 0.0;
    double targetTransient_ = 0.0;

    // Compressor state.
    double compEnv_ = 0.0;
    double compGainDb_ = 0.0;
    double compAttack_ = 0.0;
    double compRelease_ = 0.0;

    // Limiter state.
    std::vector<double> lookaheadL_;
    std::vector<double> lookaheadR_;
    std::array<double, 64> truePeakCoefficients_{};
    std::array<double, 16> truePeakHistoryL_{};
    std::array<double, 16> truePeakHistoryR_{};
    int truePeakHistoryIndex_ = 0;
    int lookaheadSize_ = 0;
    int lookaheadIndex_ = 0;
    double limiterGain_ = 1.0;
    double limiterRelease_ = 0.0;
    std::uint64_t limiterClipEvents_ = 0;
    Telemetry telemetry_{};

    // Reverb state.
    std::vector<Comb> combsL_;
    std::vector<Comb> combsR_;
    std::vector<AllPass> allpassL_;
    std::vector<AllPass> allpassR_;
    std::vector<double> preDelayL_;
    std::vector<double> preDelayR_;
    int preDelayIndexL_ = 0;
    int preDelayIndexR_ = 0;
    OnePole reverbFilterL_;
    OnePole reverbFilterR_;
    double reverbDcL_ = 0.0;
    double reverbDcR_ = 0.0;
    double reverbDcCoeff_ = 0.0;

    // Control queue: writer (UI/JNI) -> reader (audio thread).
    std::array<Config, 4> queue_{};
    std::atomic<std::uint32_t> queueHead_{0};
    std::atomic<std::uint32_t> queueTail_{0};
    std::atomic<bool> hasPending_{false};

    // Dither error feedback and the white-noise history for the 2nd-order
    // high-pass dither filter.
    static constexpr int kDitherTaps = 20;
    std::array<std::array<double, kDitherTaps>, 2> ditherHistory_{};
    std::array<double, 2> ditherNoise_{};
    std::array<int, 2> ditherPosition_{};
    std::uint32_t ditherSeed_ = 0x12345678u;
};

}  // namespace auris::dsp
