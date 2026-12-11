#include "auris_dsd_modulator.h"

#include <cmath>

namespace aurisdsp {
namespace {
// NTF = B(z)/A(z): order 5, optimised zeros across 0..20 kHz, Hinf 1.5, one
// design per DSD multiple (64x, 128x, 256x, 512x the 44.1/48 kHz base), so
// the zeros always sit inside the audio band.
struct Ntf { double b[6]; double a[6]; };
constexpr Ntf kNtf[4] = {
    {{1, -4.997323065366885, 9.9919705781813732, -9.9919705781813715, 4.997323065366885, -1},
     {1, -4.190959248377184, 7.0815224769578711, -6.0243847720655967, 2.5783418484429768, -0.44384984542294376}},
    {{1, -4.9993306975475287, 9.9979921790370856, -9.9979921790370856, 4.9993306975475287, -1},
     {1, -4.1919514376221176, 7.0847240704106031, -6.0283014306873444, 2.5804911693201587, -0.44429572737313877}},
    {{1, -4.9998326700869979, 9.9994980156608761, -9.9994980156608797, 4.9998326700869988, -1},
     {1, -4.1921994735203434, 7.0855245724713765, -6.0292808765558341, 2.58102873111081, -0.44440726066397235}},
    {{1, -4.9999581672530029, 9.999874502096505, -9.999874502096505, 4.999958167253002, -0.99999999999999989},
     {1, -4.1922614817815287, 7.0857247044670508, -6.0295257556004476, 2.5811631360350651, -0.44443514791327116}},
};
// SACD reference: PCM full scale maps to 50 % modulation.
constexpr double kReference = 0.5;
// A healthy loop never gets near this; beyond it the loop has run away.
constexpr double kRunaway = 1.0e3;
}  // namespace

bool DsdModulator::configure(int channels, int upFactor, double gainDb) {
    if (channels < 1 || channels > 8) return false;
    // Input is at 8x the base rate, so upFactor 8/16/32/64 = DSD64/128/256/512.
    int index = -1;
    switch (upFactor) {
        case 8: index = 0; break;
        case 16: index = 1; break;
        case 32: index = 2; break;
        case 64: index = 3; break;
        default: return false;
    }
    for (int k = 0; k < kOrder; ++k) {
        fb_[k] = kNtf[index].b[k + 1] - kNtf[index].a[k + 1];
        fa_[k] = kNtf[index].a[k + 1];
    }
    if (!(gainDb >= -6.0 && gainDb <= 0.0)) gainDb = -2.0;
    channels_ = channels;
    up_ = upFactor;
    gain_ = kReference * std::pow(10.0, gainDb / 20.0);
    state_.assign(static_cast<size_t>(channels), Channel{});
    resets_ = 0;
    return true;
}

void DsdModulator::reset() {
    for (auto &c : state_) c = Channel{};
}

inline int DsdModulator::bit(Channel &c, double x) {
    // w = (B - A)/A applied to e: strictly causal, so it only uses the past.
    double w = 0.0;
    for (int k = 0; k < kOrder; ++k) w += fb_[k] * c.e[k] - fa_[k] * c.w[k];
    const double v = x + w;
    const double y = v >= 0.0 ? 1.0 : -1.0;
    const double err = y - v;
    for (int k = kOrder - 1; k > 0; --k) {
        c.e[k] = c.e[k - 1];
        c.w[k] = c.w[k - 1];
    }
    c.e[0] = err;
    c.w[0] = w;
    if (!(std::fabs(w) < kRunaway)) {
        // Instability: clear the loop rather than emit a full-scale tone.
        for (int k = 0; k < kOrder; ++k) c.e[k] = c.w[k] = 0.0;
        ++resets_;
    }
    return y > 0.0 ? 1 : 0;
}

int DsdModulator::process(const float *input, int frames, uint8_t *out, int outCapacity) {
    if (channels_ == 0 || frames <= 0 || !input || !out) return 0;
    const long long bitsPerChannel = static_cast<long long>(frames) * up_;
    if (bitsPerChannel % 8 != 0) return -1;
    const int bytes = static_cast<int>(bitsPerChannel / 8) * channels_;
    if (bytes > outCapacity) return -1;
    const double step = 1.0 / up_;
    for (int ch = 0; ch < channels_; ++ch) {
        Channel &c = state_[static_cast<size_t>(ch)];
        int byteIndex = 0;
        for (int f = 0; f < frames; ++f) {
            const double next = static_cast<double>(input[f * channels_ + ch]) * gain_;
            const double from = c.last;
            for (int i = 1; i <= up_; ++i) {
                // Linear interpolation from the previous input sample: images
                // of the 8x stream sit above 300 kHz and are sinc^2-attenuated.
                const double x = from + (next - from) * (i * step);
                c.acc = static_cast<uint8_t>((c.acc << 1) | bit(c, x));
                if (++c.bits == 8) {
                    out[byteIndex * channels_ + ch] = c.acc;
                    ++byteIndex;
                    c.acc = 0;
                    c.bits = 0;
                }
            }
            c.last = next;
        }
    }
    return bytes;
}

}  // namespace aurisdsp
