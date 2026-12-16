#include "aurisdsp_core.h"

#include <algorithm>
#include <cmath>
#include <cstring>
#include <limits>

#include <soxr.h>

namespace auris::dsp {
namespace {

constexpr double kPi = 3.14159265358979323846264338327950288;
constexpr double kDenormal = 2.2250738585072014e-308;  // DBL_MIN
constexpr double kSmoothingTauSeconds = 0.012;

double clamp(double value, double low, double high) {
    return value < low ? low : (value > high ? high : value);
}

double dbToLinear(double db) { return std::pow(10.0, db / 20.0); }

double onePoleCoefficient(double timeSeconds, double sampleRate) {
    if (timeSeconds <= 0.0) return 1.0;
    return 1.0 - std::exp(-1.0 / (timeSeconds * sampleRate));
}

double sanitize(double value) {
    return std::isfinite(value) ? value : 0.0;
}

// Modified Bessel function I0 (Abramowitz & Stegun 9.8.1/9.8.2), accurate
// enough for the Kaiser window and available on every NDK libc++.
double besselI0(double x) {
    const double ax = std::abs(x);
    if (ax < 3.75) {
        const double y = (x / 3.75) * (x / 3.75);
        return 1.0 + y * (3.5156229 + y * (3.0899424 + y * (1.2067492 +
            y * (0.2659732 + y * (0.0360768 + y * 0.0045813)))));
    }
    const double y = 3.75 / ax;
    return (std::exp(ax) / std::sqrt(ax)) * (0.39894228 + y * (0.01328592 +
        y * (0.00225319 + y * (-0.00157565 + y * (0.00916281 +
        y * (-0.02057706 + y * (0.02635537 + y * (-0.01647633 +
        y * 0.00392377))))))));
}

}  // namespace

Engine::Engine() = default;
Engine::~Engine() = default;

void Engine::configure(double sampleRate, int channels) {
    sampleRate_ = std::max(8000.0, sampleRate);
    channels_ = std::clamp(channels, 1, kMaxChannels);
    configured_ = true;
    resetState();
    configureReverb();
    configureLimiter();
    // 12 ms one-pole smoothing; coefficient is used once per 16-frame block.
    const double blockSeconds = 16.0 / sampleRate_;
    preampStep_ = 1.0 - std::exp(-blockSeconds / kSmoothingTauSeconds);
    controlStep_ = preampStep_;
    controlsInitialized_ = false;
}

bool Engine::pushConfig(const Config &config) {
    const std::uint32_t head = queueHead_.load(std::memory_order_relaxed);
    const std::uint32_t tail = queueTail_.load(std::memory_order_acquire);
    if (head - tail >= queue_.size()) return false;
    queue_[head % queue_.size()] = config;
    queueHead_.store(head + 1, std::memory_order_release);
    hasPending_.store(true, std::memory_order_release);
    return true;
}

void Engine::reset() {
    resetState();
    clearReverb();
    clearLimiter();
    telemetry_ = {};
}

void Engine::resetState() {
    for (auto &band : bands_) {
        band.z1[0] = band.z1[1] = 0.0;
        band.z2[0] = band.z2[1] = 0.0;
    }
    fastEnv_ = slowEnv_ = 0.0;
    compEnv_ = 0.0;
    compGainDb_ = 0.0;
    currentPreampLinear_ = 1.0;
    width_ = targetWidth_ = 1.0;
    balance_ = targetBalance_ = 0.0;
    transientAmount_ = targetTransient_ = 0.0;
    limiterGain_ = 1.0;
    ditherErrorL_ = ditherErrorR_ = 0.0;
    ditherError2L_ = ditherError2R_ = 0.0;
    ditherNoise1L_ = ditherNoise1R_ = 0.0;
    ditherNoise2L_ = ditherNoise2R_ = 0.0;
    // Effect targets survive a seek; the current values slide back to them
    // instead of jumping, so a flush cannot click either.
    monoAmount_ = 0.0;
    reverbAmount_ = 0.0;
    compAmount_ = 0.0;
    limiterAmount_ = 0.0;
}

Telemetry Engine::telemetry() const { return telemetry_; }

void Engine::applyConfig(const Config &config) {
    config_ = config;
    targetWidth_ = clamp(config.stereoWidth, 0.0, 2.0);
    targetBalance_ = clamp(config.balance, -1.0, 1.0);
    mono_ = config.mono != 0;
    targetMonoAmount_ = mono_ ? 1.0 : 0.0;
    targetReverbAmount_ = config.reverbEnabled ? 1.0 : 0.0;
    targetCompAmount_ = config.compressorEnabled ? 1.0 : 0.0;
    targetLimiterAmount_ = config.limiterEnabled ? 1.0 : 0.0;
    targetTransient_ = clamp(config.msebImpulse, -1.0, 1.0);
    preampLinear_ = dbToLinear(config.preampDb + config.headroomDb);
    if (!controlsInitialized_) {
        // The first config after configure()/reset is the start of a track,
        // not a live knob move. Snap the safety-critical controls instead of
        // gliding from identity: a +6 dB EQ needs its -7.5 dB headroom from
        // the very first sample, or the opening transient clips for the 12 ms
        // the smoother takes to catch up.
        currentPreampLinear_ = preampLinear_;
        width_ = targetWidth_;
        balance_ = targetBalance_;
        transientAmount_ = targetTransient_;
        monoAmount_ = targetMonoAmount_;
        reverbAmount_ = targetReverbAmount_;
        compAmount_ = targetCompAmount_;
        limiterAmount_ = targetLimiterAmount_;
        controlsInitialized_ = true;
    }

    const int previousBands = activeBands_;
    activeBands_ = std::clamp(config.bandCount, 0, kMaxBands);
    for (int i = 0; i < activeBands_; ++i) {
        const auto &band = config.bands[i];
        const double targetGain = band.gainDb;
        const double targetMix = band.enabled != 0 ? 1.0 : 0.0;
        const bool sameIdentity = i < previousBands &&
            bandFreq_[i] == band.frequencyHz &&
            bandQ_[i] == band.q &&
            bandShape_[i] == band.shape &&
            bandChannel_[i] == band.channel;
        if (!sameIdentity) {
            // New slot or a changed filter: snap, there is no meaningful
            // "previous gain" to interpolate from.
            bandGainDb_[i] = targetGain;
            bandMix_[i] = targetMix;
            bands_[i].enabled = targetMix > 0.0;
        } else if (targetMix > 0.0 && !bands_[i].enabled) {
            bands_[i].enabled = true;
            bandMix_[i] = 0.0;
        }
        bandTargetGainDb_[i] = targetGain;
        bandTargetMix_[i] = targetMix;
        bandFreq_[i] = band.frequencyHz;
        bandQ_[i] = band.q;
        bandShape_[i] = band.shape;
        bandChannel_[i] = band.channel;
        if (targetMix <= 0.0 && bandMix_[i] <= 0.0) bands_[i].enabled = false;
    }
    computeBandCoefficients();

    compAttack_ = onePoleCoefficient(config.compressorAttackMs / 1000.0, sampleRate_);
    compRelease_ = onePoleCoefficient(config.compressorReleaseMs / 1000.0, sampleRate_);
    limiterRelease_ = onePoleCoefficient(0.100, sampleRate_);
    // Reverb controls are applied live; no allocation here.
    // Tone is a real one-pole low-pass, 200 Hz (dark) to 12 kHz (open).
    // The old expression treated 0.02..0.22 as a time constant, which put
    // the tank's only filter below 8 Hz and buried every tail in DC.
    const double tone = clamp(config.reverbFilter, 0.0, 1.0);
    const double toneCutoffHz = 200.0 * std::pow(60.0, tone);
    reverbFilterL_.a = 1.0 - std::exp(-2.0 * kPi * toneCutoffHz / sampleRate_);
    reverbFilterR_.a = reverbFilterL_.a;
    // 20 Hz DC blocker on the tank input: an impulse has DC energy, and
    // without this the eight comb resonances pile it up into an inaudible
    // but measurable offset that dominates every tail spectrum.
    reverbDcCoeff_ = 1.0 - std::exp(-2.0 * kPi * 20.0 / sampleRate_);
    telemetry_.computedHeadroomDb = config.headroomDb;
    telemetry_.effectivePreAttenDb = config.preampDb + config.headroomDb;
}

void Engine::rbj(const BandConfig &band, double sampleRate, Biquad &out) {
    out.b0 = 1.0;
    out.b1 = out.b2 = out.a1 = out.a2 = 0.0;
    if (!band.enabled) return;
    const double frequency = clamp(std::isfinite(band.frequencyHz) ? band.frequencyHz : 1000.0,
                                   20.0, sampleRate * 0.49);
    const double gain = clamp(std::isfinite(band.gainDb) ? band.gainDb : 0.0, -60.0, 60.0);
    const double q = clamp(std::isfinite(band.q) ? band.q : 1.0, 0.05, 20.0);
    const double a = std::pow(10.0, gain / 40.0);
    const double w0 = 2.0 * kPi * frequency / sampleRate;
    const double cosW = std::cos(w0);
    const double sinW = std::sin(w0);
    const double alpha = sinW / (2.0 * q);
    const double twoSqrtAAlpha = 2.0 * std::sqrt(a) * alpha;

    double b0, b1, b2, a0, a1, a2;
    switch (band.shape) {
        case kLowShelf:
            b0 = a * ((a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha);
            b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW);
            b2 = a * ((a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha);
            a0 = (a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha;
            a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW);
            a2 = (a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha;
            break;
        case kHighShelf:
            b0 = a * ((a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha);
            b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW);
            b2 = a * ((a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha);
            a0 = (a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha;
            a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW);
            a2 = (a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha;
            break;
        case kLowPass:
            b0 = (1.0 - cosW) / 2.0;
            b1 = 1.0 - cosW;
            b2 = (1.0 - cosW) / 2.0;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW;
            a2 = 1.0 - alpha;
            break;
        case kHighPass:
            b0 = (1.0 + cosW) / 2.0;
            b1 = -(1.0 + cosW);
            b2 = (1.0 + cosW) / 2.0;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW;
            a2 = 1.0 - alpha;
            break;
        case kBandPass:
            b0 = alpha;
            b1 = 0.0;
            b2 = -alpha;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW;
            a2 = 1.0 - alpha;
            break;
        case kToneBass:
        case kToneTreble: {
            const bool bass = band.shape == kToneBass;
            const double add = dbToLinear(gain) - 1.0;
            const double side = add * (bass ? 1.0 - cosW : 1.0 + cosW) / 2.0;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW;
            a2 = 1.0 - alpha;
            b0 = a0 + side;
            b1 = a1 + (bass ? 2.0 : -2.0) * side;
            b2 = a2 + side;
            break;
        }
        case kNotch:
            b0 = 1.0;
            b1 = -2.0 * cosW;
            b2 = 1.0;
            a0 = 1.0 + alpha;
            a1 = -2.0 * cosW;
            a2 = 1.0 - alpha;
            break;
        case kPeak:
        default:
            b0 = 1.0 + alpha * a;
            b1 = -2.0 * cosW;
            b2 = 1.0 - alpha * a;
            a0 = 1.0 + alpha / a;
            a1 = -2.0 * cosW;
            a2 = 1.0 - alpha / a;
            break;
    }
    if (!std::isfinite(a0) || std::abs(a0) < 1e-18) return;
    out.b0 = b0 / a0;
    out.b1 = b1 / a0;
    out.b2 = b2 / a0;
    out.a1 = a1 / a0;
    out.a2 = a2 / a0;
    // Pole radius guard. For a normalized second-order denominator the pole
    // product is a2; clamp the radius just below 1 to avoid runaway.
    if (!std::isfinite(out.a1) || !std::isfinite(out.a2) || out.a2 >= 0.9996) {
        out.a1 = clamp(out.a1, -1.999, 1.999);
        out.a2 = 0.9996;
    }
    const double trim = (band.shape == kLowPass || band.shape == kHighPass ||
                         band.shape == kBandPass || band.shape == kNotch)
                            ? dbToLinear(gain)
                            : 1.0;
    out.b0 *= trim;
    out.b1 *= trim;
    out.b2 *= trim;
}

void Engine::computeBandCoefficients() {
    for (int i = 0; i < activeBands_; ++i) {
        if (!bands_[i].enabled) continue;
        BandConfig band = config_.bands[i];
        band.gainDb = bandGainDb_[i];
        rbj(band, sampleRate_, bands_[i]);
        bands_[i].channel = band.channel;
        bands_[i].enabled = true;
    }
}

void Engine::smoothControls() {
    // Glide, then land exactly on the target, so a control returned to
    // neutral is bit-exact again rather than 1e-12 away from it.
    const auto glide = [this](double &current, double target) {
        current += (target - current) * preampStep_;
        if (std::abs(target - current) < 1.0e-9) current = target;
    };
    glide(currentPreampLinear_, preampLinear_);
    glide(width_, targetWidth_);
    glide(balance_, targetBalance_);
    transientAmount_ += (targetTransient_ - transientAmount_) * preampStep_;
    const auto toward = [this](double &current, double target) {
        current += (target - current) * controlStep_;
        if (std::abs(target - current) < 1.0e-5) current = target;
    };
    toward(monoAmount_, targetMonoAmount_);
    toward(reverbAmount_, targetReverbAmount_);
    toward(compAmount_, targetCompAmount_);
    toward(limiterAmount_, targetLimiterAmount_);
    for (int i = 0; i < activeBands_; ++i) {
        if (!bands_[i].enabled) {
            if (bandTargetMix_[i] > 0.0) {
                bands_[i].enabled = true;
                bandMix_[i] = 0.0;
            } else {
                continue;
            }
        }
        bool changed = false;
        const double gainTarget = bandTargetGainDb_[i];
        if (std::abs(bandGainDb_[i] - gainTarget) > 1.0e-9) {
            bandGainDb_[i] += (gainTarget - bandGainDb_[i]) * controlStep_;
            changed = true;
        }
        const double mixTarget = bandTargetMix_[i];
        if (std::abs(bandMix_[i] - mixTarget) > 1.0e-6) {
            bandMix_[i] += (mixTarget - bandMix_[i]) * controlStep_;
            changed = true;
        }
        if (mixTarget <= 0.0 && bandMix_[i] < 1.0e-4) {
            bandMix_[i] = 0.0;
            bands_[i].enabled = false;
            continue;
        }
        if (changed) {
            BandConfig band = config_.bands[i];
            band.gainDb = bandGainDb_[i];
            rbj(band, sampleRate_, bands_[i]);
            bands_[i].channel = band.channel;
            bands_[i].enabled = true;
        }
    }
}

template <typename Real>
void Engine::processBands(double &leftIo, double &rightIo) {
    Real left = static_cast<Real>(leftIo);
    Real right = static_cast<Real>(rightIo);
    const auto run = [](Biquad &band, int channel, Real in, Real mix) -> Real {
        // The coefficients stay double in both modes: rounded to float, a
        // 30 Hz band on a 192 kHz song lands audibly off its frequency.
        const double x = in;
        const Real out = static_cast<Real>(band.b0 * x + band.z1[channel]);
        band.z1[channel] = static_cast<Real>(band.b1 * x - band.a1 * out + band.z2[channel]);
        band.z2[channel] = static_cast<Real>(band.b2 * x - band.a2 * out);
        return in + (out - in) * mix;
    };
    for (int i = 0; i < activeBands_; ++i) {
        auto &band = bands_[i];
        if (!band.enabled) continue;
        const Real mix = static_cast<Real>(bandMix_[i]);
        if (band.channel == 0 || band.channel == 1) left = run(band, 0, left, mix);
        if (band.channel == 0 || band.channel == 2) right = run(band, 1, right, mix);
    }
    leftIo = left;
    rightIo = right;
}

void Engine::processSample(double &left, double &right) {
    const double frameGain = currentPreampLinear_;
    left *= frameGain;
    right *= frameGain;

    // The 32-bit mode keeps the filters' memory in float and rounds the
    // signal to float between the stages.
    const bool wide = config_.precision64 != 0;
    const auto narrow = [&]() {
        if (wide) return;
        left = static_cast<float>(left);
        right = static_cast<float>(right);
    };
    if (wide) {
        processBands<double>(left, right);
    } else {
        processBands<float>(left, right);
    }

    if (std::abs(transientAmount_) > 1.0e-5) {
        const double envelope = std::max(std::abs(left), std::abs(right));
        fastEnv_ += (envelope - fastEnv_) * 0.046;   // ~1.5 ms at 48 kHz
        slowEnv_ += (envelope - slowEnv_) * 0.0021;  // ~35 ms at 48 kHz
        const double transient = clamp(fastEnv_ - slowEnv_, 0.0, 1.0);
        const double gain = clamp(1.0 + transientAmount_ * transient * 30.0, 0.2, 4.0);
        left *= gain;
        right *= gain;
    }

    narrow();
    if (monoAmount_ > 1.0e-6) {
        // Mono is the plain average: a centred (L = R) signal keeps its
        // level. The old extra 0.7071 made Mono 3 dB quieter.
        const double mid = 0.5 * (left + right);
        left += (mid - left) * monoAmount_;
        right += (mid - right) * monoAmount_;
    }
    if (width_ != 1.0) {
        // Skipped at exactly 1.0: mid/side and back is not bit-exact for
        // samples of very different size, and width 1 is the identity.
        const double mid = 0.5 * (left + right);
        const double side = 0.5 * (left - right);
        left = mid + width_ * side;
        right = mid - width_ * side;
    }
    {
        if (balance_ < -1.0e-6) {
            right *= 1.0 + balance_;
        } else if (balance_ > 1.0e-6) {
            left *= 1.0 - balance_;
        }
    }

    narrow();
    if (targetReverbAmount_ > 0.0 || reverbAmount_ > 1.0e-5) {
        const double dryL = left;
        const double dryR = right;
        processReverb(left, right);
        left = dryL + (left - dryL) * reverbAmount_;
        right = dryR + (right - dryR) * reverbAmount_;
    }
    narrow();
    if (targetCompAmount_ > 0.0 || compAmount_ > 1.0e-5) {
        const double dryL = left;
        const double dryR = right;
        processCompressor(left, right);
        left = dryL + (left - dryL) * compAmount_;
        right = dryR + (right - dryR) * compAmount_;
    }
    narrow();
    if (targetLimiterAmount_ > 0.0 || limiterAmount_ > 1.0e-5) {
        const double dryL = left;
        const double dryR = right;
        processLimiter(left, right);
        left = dryL + (left - dryL) * limiterAmount_;
        right = dryR + (right - dryR) * limiterAmount_;
    }

    narrow();
    const double peak = std::max(std::abs(left), std::abs(right));
    telemetry_.peakLeft = std::max(telemetry_.peakLeft, std::abs(left));
    telemetry_.peakRight = std::max(telemetry_.peakRight, std::abs(right));
    if (peak > 1.0) {
        ++telemetry_.limiterClipEvents;
    }
    if (!std::isfinite(left)) left = 0.0;
    if (!std::isfinite(right)) right = 0.0;
    // Flush only true double denormals. A tiny but normal float sample
    // (1e-30 is a valid float) must leave the engine unchanged.
    if (std::abs(left) < kDenormal) left = 0.0;
    if (std::abs(right) < kDenormal) right = 0.0;
}

void Engine::process(float *interleaved, int frames) {
    if (!configured_ || frames <= 0) return;
    if (hasPending_.exchange(false, std::memory_order_acquire)) {
        std::uint32_t tail = queueTail_.load(std::memory_order_relaxed);
        const std::uint32_t head = queueHead_.load(std::memory_order_acquire);
        if (head != tail) {
            const std::uint32_t latest = head - 1;
            applyConfig(queue_[latest % queue_.size()]);
            queueTail_.store(head, std::memory_order_release);
        }
    }
    const int block = 16;
    for (int start = 0; start < frames; start += block) {
        const int count = std::min(block, frames - start);
        smoothControls();
        for (int i = 0; i < count; ++i) {
            const int frame = start + i;
            double left = interleaved[frame * channels_];
            double right = channels_ > 1 ? interleaved[frame * channels_ + 1] : left;
            processSample(left, right);
            interleaved[frame * channels_] = static_cast<float>(left);
            if (channels_ > 1) interleaved[frame * channels_ + 1] = static_cast<float>(right);
        }
    }
    if (!std::isfinite(telemetry_.peakLeft) || !std::isfinite(telemetry_.peakRight)) {
        resetState();
        telemetry_.peakLeft = telemetry_.peakRight = 0.0;
    }
}

void Engine::processDouble(double *interleaved, int frames) {
    if (!configured_ || frames <= 0) return;
    if (hasPending_.exchange(false, std::memory_order_acquire)) {
        const std::uint32_t head = queueHead_.load(std::memory_order_acquire);
        if (head != 0) applyConfig(queue_[((head - 1) % queue_.size())]);
        queueTail_.store(head, std::memory_order_release);
    }
    const int block = 16;
    for (int start = 0; start < frames; start += block) {
        const int count = std::min(block, frames - start);
        smoothControls();
        for (int i = 0; i < count; ++i) {
            const int frame = start + i;
            double left = interleaved[frame * channels_];
            double right = channels_ > 1 ? interleaved[frame * channels_ + 1] : left;
            processSample(left, right);
            interleaved[frame * channels_] = left;
            if (channels_ > 1) interleaved[frame * channels_ + 1] = right;
        }
    }
}

void Engine::configureReverb() {
    // Freeverb tunings at 44.1 kHz; scaled to the active rate. Prime-ish
    // lengths avoid coincident nodes and keep the tail smooth.
    static const int combTuning[8] = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
    static const int allpassTuning[4] = {556, 441, 341, 225};
    const double scale = sampleRate_ / 44100.0;
    combsL_.resize(8);
    combsR_.resize(8);
    allpassL_.resize(4);
    allpassR_.resize(4);
    for (int i = 0; i < 8; ++i) {
        const int length = std::max(8, static_cast<int>(std::lround(combTuning[i] * scale)));
        combsL_[i].buffer.assign(length, 0.0);
        combsR_[i].buffer.assign(length + 23, 0.0);
        combsL_[i].index = combsR_[i].index = 0;
        combsL_[i].filterStore = combsR_[i].filterStore = 0.0;
    }
    for (int i = 0; i < 4; ++i) {
        const int length = std::max(4, static_cast<int>(std::lround(allpassTuning[i] * scale)));
        allpassL_[i].buffer.assign(length, 0.0);
        allpassR_[i].buffer.assign(length + 23, 0.0);
        allpassL_[i].index = allpassR_[i].index = 0;
    }
    const int preDelaySamples = std::max(1, static_cast<int>(sampleRate_ * 0.20));
    preDelayL_.assign(preDelaySamples, 0.0);
    preDelayR_.assign(preDelaySamples, 0.0);
    preDelayIndexL_ = preDelayIndexR_ = 0;
    reverbFilterL_ = reverbFilterR_ = {};
    reverbDcL_ = reverbDcR_ = 0.0;
}

void Engine::clearReverb() {
    for (auto &c : combsL_) std::fill(c.buffer.begin(), c.buffer.end(), 0.0);
    for (auto &c : combsR_) std::fill(c.buffer.begin(), c.buffer.end(), 0.0);
    for (auto &a : allpassL_) std::fill(a.buffer.begin(), a.buffer.end(), 0.0);
    for (auto &a : allpassR_) std::fill(a.buffer.begin(), a.buffer.end(), 0.0);
    std::fill(preDelayL_.begin(), preDelayL_.end(), 0.0);
    std::fill(preDelayR_.begin(), preDelayR_.end(), 0.0);
    preDelayIndexL_ = preDelayIndexR_ = 0;
    reverbFilterL_ = reverbFilterR_ = {};
    reverbDcL_ = reverbDcR_ = 0.0;
}

void Engine::processReverb(double &left, double &right) {
    if (combsL_.empty()) return;
    const double size = clamp(config_.reverbSize, 0.0, 1.0);
    const double damp = clamp(config_.reverbDamp, 0.0, 1.0);
    const double fade = clamp(config_.reverbFade, 0.0, 1.0);
    // Fade is the wet gain (0.4x .. 1.6x), not a second, hidden feedback
    // control: Room Size alone sets the decay time.
    const double wetGain = 0.4 + fade * 1.2;
    const double feedback = clamp(0.68 + size * 0.31, 0.0, 0.995);
    // Keep the damping time constant in real time, not in samples: the comb
    // loop is longer at higher rates, so the same per-sample coefficient
    // would eat more HF energy per pass and shorten RT60.
    // Damping is a real one-pole whose cutoff is held constant in Hz:
    // damp=0 is no filter, damp=1 is a 600 Hz loop. The old coefficient was
    // a per-sample constant, so its cutoff moved with the sample rate.
    double damp1 = 0.0;
    if (damp > 0.0) {
        const double cutoffHz = 12000.0 * std::pow(0.05, damp);
        damp1 = std::exp(-2.0 * kPi * cutoffHz / sampleRate_);
    }
    const double damp2 = 1.0 - damp1;
    const double input = 0.12;

    // Pre-delay: [preDelayMix] chooses pre-delayed vs direct feed.
    const int preDelaySamples = static_cast<int>(preDelayL_.size());
    int delay = static_cast<int>(clamp(config_.reverbPreDelay, 0.0, 1.0) * (preDelaySamples - 1));
    preDelayIndexL_ = (preDelayIndexL_ + 1) % preDelaySamples;
    preDelayIndexR_ = (preDelayIndexR_ + 1) % preDelaySamples;
    // Write before reading so delay=0 is genuinely zero samples, not one
    // full buffer wrap.
    preDelayL_[preDelayIndexL_] = left;
    preDelayR_[preDelayIndexR_] = right;
    const int delayedIndexL = (preDelayIndexL_ - delay + preDelaySamples) % preDelaySamples;
    const int delayedIndexR = (preDelayIndexR_ - delay + preDelaySamples) % preDelaySamples;
    const double delayedL = preDelayL_[delayedIndexL];
    const double delayedR = preDelayR_[delayedIndexR];
    const double pmix = clamp(config_.reverbPreDelayMix, 0.0, 1.0);
    double inL = left * (1.0 - pmix) + delayedL * pmix;
    double inR = right * (1.0 - pmix) + delayedR * pmix;

    // Simple tone filter before the tank.
    reverbFilterL_.z += (inL - reverbFilterL_.z) * reverbFilterL_.a;
    reverbFilterR_.z += (inR - reverbFilterR_.z) * reverbFilterR_.a;
    inL = reverbFilterL_.z;
    inR = reverbFilterR_.z;
    reverbDcL_ += (inL - reverbDcL_) * reverbDcCoeff_;
    reverbDcR_ += (inR - reverbDcR_) * reverbDcCoeff_;
    inL -= reverbDcL_;
    inR -= reverbDcR_;

    double wetL = 0.0;
    double wetR = 0.0;
    for (int i = 0; i < 8; ++i) {
        auto &cl = combsL_[i];
        auto &cr = combsR_[i];
        const double outL = cl.buffer[cl.index];
        const double outR = cr.buffer[cr.index];
        cl.filterStore = outL * damp2 + cl.filterStore * damp1;
        cr.filterStore = outR * damp2 + cr.filterStore * damp1;
        cl.buffer[cl.index] = inL + cl.filterStore * feedback;
        cr.buffer[cr.index] = inR + cr.filterStore * feedback;
        cl.index = (cl.index + 1) % static_cast<int>(cl.buffer.size());
        cr.index = (cr.index + 1) % static_cast<int>(cr.buffer.size());
        wetL += outL;
        wetR += outR;
    }
    for (int i = 0; i < 4; ++i) {
        auto &al = allpassL_[i];
        auto &ar = allpassR_[i];
        const double bufL = al.buffer[al.index];
        const double bufR = ar.buffer[ar.index];
        // Freeverb allpass: fixed 0.5 feedback. Scaling it per sample to keep
        // a constant per-pass gain turns four sections into a DC amplifier.
        const double outL = -wetL + bufL;
        const double outR = -wetR + bufR;
        al.buffer[al.index] = wetL + bufL * 0.5;
        ar.buffer[ar.index] = wetR + bufR * 0.5;
        al.index = (al.index + 1) % static_cast<int>(al.buffer.size());
        ar.index = (ar.index + 1) % static_cast<int>(ar.buffer.size());
        wetL = outL;
        wetR = outR;
    }
    // Pre-Delay Mix doubles as the stereo width of the tank: at 0 the two
    // comb banks collapse to their shared mid, at 1 the decorrelated sides
    // are kept. This is the only width control in the seven-knob contract.
    const double width = clamp(config_.reverbPreDelayMix, 0.0, 1.0);
    const double mid = (wetL + wetR) * 0.5;
    const double side = (wetL - wetR) * 0.5 * width;
    wetL = (mid + side) * wetGain;
    wetR = (mid - side) * wetGain;
    const double mix = clamp(config_.reverbMix, 0.0, 1.0);
    left = left * (1.0 - mix) + wetL * mix;
    right = right * (1.0 - mix) + wetR * mix;
}

void Engine::processCompressor(double &left, double &right) {
    const double threshold = config_.compressorThresholdDb;
    const double ratio = std::max(1.0, config_.compressorRatio);
    const double knee = std::max(0.0, config_.compressorKneeDb);
    const double detector = std::max(std::abs(left), std::abs(right));
    const double coefficient = detector > compEnv_ ? compAttack_ : compRelease_;
    compEnv_ += (detector - compEnv_) * coefficient;
    const double levelDb = 20.0 * std::log10(std::max(compEnv_, 1e-12));
    double over = levelDb - threshold;
    double reduction = 0.0;
    if (over > knee * 0.5) {
        reduction = over * (1.0 - 1.0 / ratio);
    } else if (over > -knee * 0.5) {
        const double x = over + knee * 0.5;
        reduction = (x * x) / (2.0 * knee) * (1.0 - 1.0 / ratio);
    }
    const double target = -reduction + config_.compressorMakeupDb;
    compGainDb_ += (target - compGainDb_) * (target < compGainDb_ ? compAttack_ : compRelease_);
    const double gain = dbToLinear(compGainDb_);
    left *= gain;
    right *= gain;
}

void Engine::configureLimiter() {
    lookaheadSize_ = std::max(8, static_cast<int>(sampleRate_ * 0.005));
    // 4 phases x 16 taps, Kaiser-windowed sinc. Phase 0 is the sample itself;
    // phases 1..3 estimate the inter-sample peaks at 1/4, 2/4, 3/4 sample.
    constexpr double kBeta = 8.0;
    const double i0Beta = besselI0(kBeta);
    for (int phase = 0; phase < 4; ++phase) {
        double sum = 0.0;
        for (int tap = 0; tap < 16; ++tap) {
            const double x = static_cast<double>(tap) - 7.5 + phase / 4.0;
            const double sinc = std::abs(x) < 1e-12 ? 1.0 : std::sin(kPi * x) / (kPi * x);
            const double r = (tap - 7.5) / 8.0;
            const double window = besselI0(kBeta * std::sqrt(std::max(0.0, 1.0 - r * r))) / i0Beta;
            truePeakCoefficients_[phase * 16 + tap] = sinc * window;
            sum += truePeakCoefficients_[phase * 16 + tap];
        }
        if (std::abs(sum) > 1e-12) {
            for (int tap = 0; tap < 16; ++tap) truePeakCoefficients_[phase * 16 + tap] /= sum;
        }
    }
    truePeakHistoryL_.fill(0.0);
    truePeakHistoryR_.fill(0.0);
    truePeakHistoryIndex_ = 0;
    lookaheadL_.assign(lookaheadSize_, 0.0);
    lookaheadR_.assign(lookaheadSize_, 0.0);
    lookaheadIndex_ = 0;
    limiterGain_ = 1.0;
    limiterClipEvents_ = 0;
}

void Engine::clearLimiter() {
    std::fill(lookaheadL_.begin(), lookaheadL_.end(), 0.0);
    std::fill(lookaheadR_.begin(), lookaheadR_.end(), 0.0);
    lookaheadIndex_ = 0;
    limiterGain_ = 1.0;
}

void Engine::processLimiter(double &left, double &right) {
    if (lookaheadSize_ <= 0) return;
    const double ceiling = dbToLinear(config_.limiterCeilingDb);
    lookaheadL_[lookaheadIndex_] = left;
    lookaheadR_[lookaheadIndex_] = right;
    lookaheadIndex_ = (lookaheadIndex_ + 1) % lookaheadSize_;

    truePeakHistoryL_[truePeakHistoryIndex_] = left;
    truePeakHistoryR_[truePeakHistoryIndex_] = right;
    truePeakHistoryIndex_ = (truePeakHistoryIndex_ + 1) % 16;
    double peak = 0.0;
    for (int i = 0; i < lookaheadSize_; ++i) {
        peak = std::max(peak, std::max(std::abs(lookaheadL_[i]), std::abs(lookaheadR_[i])));
    }
    if (config_.limiterTruePeak) {
        for (int phase = 0; phase < 4; ++phase) {
            double trueL = 0.0;
            double trueR = 0.0;
            for (int tap = 0; tap < 16; ++tap) {
                const int index = (truePeakHistoryIndex_ + tap) % 16;
                const double coefficient = truePeakCoefficients_[phase * 16 + tap];
                trueL += truePeakHistoryL_[index] * coefficient;
                trueR += truePeakHistoryR_[index] * coefficient;
            }
            peak = std::max(peak, std::max(std::abs(trueL), std::abs(trueR)));
        }
    }
    const double target = peak > ceiling ? ceiling / peak : 1.0;
    if (target < limiterGain_) {
        limiterGain_ = target;
        ++limiterClipEvents_;
    } else {
        limiterGain_ += (target - limiterGain_) * limiterRelease_;
    }
    left *= limiterGain_;
    right *= limiterGain_;
    telemetry_.truePeak = std::max(telemetry_.truePeak, peak * limiterGain_);
    telemetry_.gainReductionDb = 20.0 * std::log10(std::max(limiterGain_, 1e-9));
}

bool Engine::resample(const float *input, int inputFrames, double inputRate,
                      double outputRate, float *output, int outputCapacity,
                      int *outputFrames, int cutoffPermille, int phase) {
    if (!input || !output || !outputFrames || inputFrames <= 0 || inputRate <= 0 ||
        outputRate <= 0) {
        return false;
    }
    if (std::abs(inputRate - outputRate) < 1e-9) {
        if (outputCapacity < inputFrames * channels_) return false;
        std::memcpy(output, input, sizeof(float) * inputFrames * channels_);
        *outputFrames = inputFrames;
        return true;
    }
    soxr_quality_spec_t quality = soxr_quality_spec(
        SOXR_VHQ, phase == 1 ? SOXR_MINIMUM_PHASE : 0);
    quality.passband_end =
        static_cast<double>(std::clamp(cutoffPermille, 800, 997)) / 1000.0;
    quality.stopband_begin = 1.0;
    soxr_io_spec_t io = soxr_io_spec(SOXR_FLOAT32_I, SOXR_FLOAT32_I);
    size_t done = 0;
    const soxr_error_t error = soxr_oneshot(
        inputRate, outputRate, static_cast<unsigned>(channels_), input,
        static_cast<size_t>(inputFrames), nullptr, output,
        static_cast<size_t>(outputCapacity / channels_), &done, &io, &quality, nullptr);
    if (error) return false;
    *outputFrames = static_cast<int>(done);
    return true;
}

void Engine::processToInt16(const float *input, int frames, int16_t *output,
                            bool dither, int shaped) {
    if (!input || !output) return;
    for (int frame = 0; frame < frames; ++frame) {
        for (int channel = 0; channel < channels_; ++channel) {
            double value = input[frame * channels_ + channel];
            double shapedNoise = 0.0;
            if (dither) {
                const std::uint32_t r1 = ditherSeed_ = ditherSeed_ * 1664525u + 1013904223u;
                const std::uint32_t r2 = ditherSeed_ = ditherSeed_ * 1664525u + 1013904223u;
                double white = (static_cast<double>(r1) / 4294967296.0 -
                                static_cast<double>(r2) / 4294967296.0) / 32768.0;
                if (shaped >= 2) {
                    // 2nd-order high-pass on the TPDF noise plus a 2nd-order
                    // error-feedback loop. Measured on a -90 dBFS 1 kHz sine
                    // this drops the 1-5 kHz floor by >14 dB versus TPDF and
                    // moves that energy above 14 kHz.
                    const double n1 = channel == 0 ? ditherNoise1L_ : ditherNoise1R_;
                    const double n2 = channel == 0 ? ditherNoise2L_ : ditherNoise2R_;
                    shapedNoise = white - 2.0 * n1 + n2;
                    if (channel == 0) {
                        ditherNoise2L_ = n1;
                        ditherNoise1L_ = white;
                    } else {
                        ditherNoise2R_ = n1;
                        ditherNoise1R_ = white;
                    }
                    const double e1 = channel == 0 ? ditherErrorL_ : ditherErrorR_;
                    const double e2 = channel == 0 ? ditherError2L_ : ditherError2R_;
                    shapedNoise += 1.75 * e1 - 1.0 * e2;
                } else if (shaped == 1) {
                    // First-order high-pass plus error feedback for the
                    // F/E-weighted and high-pass modes.
                    const double n1 = channel == 0 ? ditherNoise1L_ : ditherNoise1R_;
                    shapedNoise = white - n1;
                    if (channel == 0) ditherNoise1L_ = white;
                    else ditherNoise1R_ = white;
                    const double e1 = channel == 0 ? ditherErrorL_ : ditherErrorR_;
                    shapedNoise += e1;
                } else {
                    shapedNoise = white;
                }
            }
            value = clamp(value + shapedNoise, -1.0, 1.0);
            const long quantized = std::lround(value * 32767.0);
            output[frame * channels_ + channel] = static_cast<int16_t>(quantized);
            const double reconstructed = static_cast<double>(quantized) / 32767.0;
            const double error = value - reconstructed;
            if (channel == 0) {
                ditherError2L_ = ditherErrorL_;
                ditherErrorL_ = error;
            } else {
                ditherError2R_ = ditherErrorR_;
                ditherErrorR_ = error;
            }
        }
    }
}

void Engine::processToInt24(const float *input, int frames, uint8_t *output,
                            bool dither, int shaped) {
    if (!input || !output) return;
    for (int frame = 0; frame < frames; ++frame) {
        for (int channel = 0; channel < channels_; ++channel) {
            double value = input[frame * channels_ + channel];
            double noise = 0.0;
            if (dither) {
                const std::uint32_t r1 = ditherSeed_ = ditherSeed_ * 1664525u + 1013904223u;
                const std::uint32_t r2 = ditherSeed_ = ditherSeed_ * 1664525u + 1013904223u;
                const double tpdf = (static_cast<double>(r1) / 4294967296.0 -
                                     static_cast<double>(r2) / 4294967296.0);
                noise = tpdf / 8388608.0;
                if (shaped) {
                    const double error = channel == 0 ? ditherErrorL_ : ditherErrorR_;
                    noise -= error * (shaped >= 2 ? 0.7 : 0.45);
                }
            }
            value = clamp(value + noise, -1.0, 1.0);
            const int32_t quantized = static_cast<int32_t>(std::lround(value * 8388607.0));
            output[(frame * channels_ + channel) * 3] = static_cast<uint8_t>(quantized & 0xff);
            output[(frame * channels_ + channel) * 3 + 1] = static_cast<uint8_t>((quantized >> 8) & 0xff);
            output[(frame * channels_ + channel) * 3 + 2] = static_cast<uint8_t>((quantized >> 16) & 0xff);
            const double reconstructed = static_cast<double>(quantized) / 8388607.0;
            const double error = value - reconstructed;
            if (channel == 0) ditherErrorL_ = error;
            else ditherErrorR_ = error;
        }
    }
}

}  // namespace auris::dsp
