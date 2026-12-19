// PCM -> 1-bit DSD remastering (Settings › Audio › Bit Perfect › DSD Remastering).
//
// Float PCM at an 8x base rate (352.8 kHz / 384 kHz, produced by SoX upstream)
// is linearly interpolated up to the DSD rate and fed to a 5th-order
// error-feedback sigma-delta modulator. Its noise transfer function has five
// optimised zeros across 0..20 kHz (OSR 64) and an out-of-band gain of 1.5,
// (one design per DSD rate), so it stays stable for inputs up to the SACD reference level (50 %
// modulation = 0 dB). Everything runs in double precision.
//
// Output: interleaved, MSB-first DSD bytes (oldest bit in bit 7), exactly
// what the existing DoP / raw UAC2 packers take for DSD files.
#pragma once

#include <cstdint>
#include <vector>

namespace aurisdsp {

class DsdModulator {
public:
    // channels 1..8; upFactor = DSD rate / input rate (8 for DSD64 from 352.8 k,
    // 16 for DSD128, ...); gainDb is DSD Remaster Gain (-6..0).
    bool configure(int channels, int upFactor, double gainDb);
    void reset();

    // input: interleaved float frames at the input rate. Writes
    // frames * upFactor / 8 bytes per channel, interleaved, to out.
    // frames * upFactor must be a multiple of 8. Returns bytes written.
    int process(const float *input, int frames, uint8_t *out, int outCapacity);

    // Times a channel's loop filter ran away and was reset (should stay 0).
    int64_t resets() const { return resets_; }

private:
    static constexpr int kOrder = 5;
    struct Channel {
        double e[kOrder] = {};   // past quantiser errors, e[0] newest
        double w[kOrder] = {};   // past filter outputs
        double last = 0.0;       // previous input sample (for interpolation)
        uint8_t acc = 0;         // bits being assembled
        int bits = 0;
    };
    int bit(Channel &c, double x);

    double fb_[kOrder] = {};  // B - A (past errors)
    double fa_[kOrder] = {};  // A (past filter outputs)
    int channels_ = 0;
    int up_ = 0;
    double gain_ = 1.0;
    std::vector<Channel> state_;
    int64_t resets_ = 0;
};

}  // namespace aurisdsp
