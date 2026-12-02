# Stage 1 — libaurisdsp / phone speaker verification

Date: 2026-12-02  
Branch: `Exclusive-V2`  
APK: `68fbcf58cb3ed0dc814dae769f00df1584bc7afd6a666c07f376dc51d8747c85`

## Implemented

- `libaurisdsp.so` C++20, double-precision TDF-II engine:
  - 128-band RBJ EQ (7 shapes), per-channel L/R
  - Poweramp tone shelves
  - 10-axis MSEB macros + dual-envelope transient shaper
  - Freeverb-style stereo reverb with 7 controls, sample-rate-scaled delay lines
  - stereo-linked compressor
  - lookahead limiter with true-peak interpolation and `-0.3 dBFS` ceiling
  - TPDF/2nd-order shaped integer dither
  - static libsoxr VHQ resampler (API; not yet default playback)
- Speaker/Bluetooth `UNIFIED_MASTER` now runs the native engine directly to
  Float32 AudioTrack. Device log: `sink configure pcm=4 ... AudioTrack 44100Hz encoding=4`.
  PAWS S16 tap is no longer in the speaker path.
- PAWS native EQ/tone/reverb/limiter/stereo/balance/mono held neutral.
- Compressor UI added; true-peak toggle added; compressor state persisted.
- HiBy PEQ UI files/state removed; native PEQ/MSEB disabled on engine load.

## Host verification (`tools/verify_dsp_suite.py`)

```text
Flat float identity                          PASS  residual=0.000000000 dB
Filter shape peak/low/high shelf             PASS
Low/high pass                                PASS  -3.0109 dB
Band pass                                    PASS   0.0000 dB
Notch                                        PASS  -250.6941 dB
1 kHz +6 dB @ 44.1/48/96/192 kHz              PASS  +6.0000 dB
Reverb Size 0.1 -> 0.99                      PASS  decay 0.114 s -> 2.119 s
Compressor                                   PASS  12.11 dB reduction
Limiter                                      PASS  1.400 -> 1.000 peak
SoX 48->48                                   PASS  exact 48000 frames
SoX 44.1->48                                 PASS  48000 frames
Dither 16-bit                                PASS
21/21 PASS
```

Added after this section: genuine 4-phase/16-tap true-peak FIR, 100 dB/60 s
stress (finite, truePeak 0.966), USB-exclusive native integer dither path,
64-band Poweramp UI and persistence, extended ±50 dB toggle/persistence and a
live headroom readout in the Poweramp hub.

Still not in the host CLI: SoX stopband FFT, dither spectral-shape proof,
full 7-knob × 4-rate RT60 matrix, 10-cycle toggle/zipper.

## Phone verification (direct Float32 capture)

`PawsSelfTestReceiver --ez direct true` captures libaurisdsp output as
`float32le`, bypassing the PAWS S16 tap.

```text
FLAT          -0.000 dB
PEAK 47Hz     +8.000 dB
PEAK 3210Hz   -9.000 dB
LOW SHELF     +3.000 dB
HIGH SHELF    -3.001 dB
LOW PASS      -3.012 dB
HIGH PASS     -3.012 dB
NOTCH         -153.329 dB
BAND PASS      0.000 dB
32-BAND       +6.000 dB
MSEB axes     +4.0 to +6.0 dB, all PASS
Compressor off/on: peak 1.400 -> 0.2066, RMS 0.9899 -> 0.1461
Reverb size 0.1/0.99: RMS 0.000275 -> 0.001700
```

## Not complete / not claimed

- SoX resampler is host/API verified; it is not wired into the default playback
  graph yet.
- Dither is implemented for integer output; the default speaker path is Float32,
  so it is bypassed there.
- 64-band UI, ±50 dB Extended Range, true 4x-FIR true-peak, compressor ratio
  accuracy sweep, full reverb 7-knob × 4-rate RT60, 100 dB stress, zipper and
  10-cycle live toggles are still outstanding.
- Offload is disabled by the custom `AudioOutputProvider`; the Media3 1.11
  builder rejects setting an offload provider together with that provider.
- USB exclusive DSP is code-wired but not hardware-tested.
- `HibyPeqModels.kt` and HiBy PEQ model types remain as the native safety
  contract; UI files and state are removed.

**Stage 1 is not 100% complete; do not start Stage 2.**

Remaining hard blockers:
- SoX resampler is still not wired into the live playback graph.
- Extended Range (±50/100 dB) and live headroom meter UI are not implemented.
- On-device final APK verification is blocked by the ADB transport dropping; the
  last successful device run was before the final APK.
