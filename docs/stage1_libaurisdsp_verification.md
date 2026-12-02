# Stage 1 — libaurisdsp / phone speaker verification

Date: 2026-12-03  
Branch: `Exclusive-V2`  
APK: `acb3d4c7dad6ea7997365576308b1b341b83468b41acf1605a9a17fdd0f314bf`

## Implemented

- `libaurisdsp.so` C++20, double-precision TDF-II engine:
  - 128-band RBJ EQ (7 shapes), per-channel L/R, click-free gain/wet smoothing
  - Poweramp tone shelves
  - 10-axis MSEB macros + dual-envelope transient shaper
  - Freeverb-style stereo reverb: 7 controls, sample-rate-scaled delay lines,
    rate-invariant damping, DC blocker, true per-pass allpass decay
  - stereo-linked compressor with smoothed enable/gain
  - lookahead limiter with genuine 4-phase × 16-tap Kaiser true-peak FIR and
    `-0.3 dBTP` ceiling
  - TPDF and 2nd-order high-pass/error-feedback integer dither
  - stateful libsoxr VHQ resampler (L6), reset on flush
- Speaker/Bluetooth `UNIFIED_MASTER` runs the native engine directly to
  Float32 AudioTrack. PAWS S16 is not in the processed speaker path.
- SoX placement is L6: EQ/Tone/MSEB/Stereo/Reverb/Compressor/True-Peak always
  run at source rate; resampling happens after DSP and before quantization.
- `AudioTrack` opens at the selected target rate with `encoding=4`
  (`ENCODING_PCM_FLOAT`); Bypass/Source/matching rate modifies zero bits.
- Extended Range ±50 dB, 64-band Poweramp UI and live headroom readout.
- USB-exclusive integer dither quantizer, used only on integer USB output.
- HiBy PEQ UI/state removed; native PEQ disable guard remains.

## Host verification (`tools/verify_dsp_suite.py`)

```text
58/58 PASS
Flat float identity               0.000000000 dB residual
Filter notch                     -250.6941 dB
1 kHz +6 dB @ 44.1/48/96/192      +6.0000 dB
Reverb Size 0.1 -> 0.99           0.409 s -> 4.000 s
Reverb RT60 44.1/48/96/192        0.993 / 0.969 / 0.965 / 0.995 s (worst 1.5%)
Compressor                        12.11 dB reduction
Limiter                           4.000 -> 0.966 peak, true peak 0.9661
100 dB / 60 s stress              finite, true peak 0.966
SoX VHQ 44.1 -> 48 stopband       167.0 dB rejection
SoX 48 -> 48 exact                0 LSB residual, 144000 frames
SoX flush tail                    0.0 peak
Dither TPDF harmonics             -104.8 -> -127.1 dBFS
Dither shaped 1-5 kHz floor        -137.8 -> -152.0 dBFS (-14.2 dB)
Dither shaped 14 kHz+ shift        +10.6 dB
Float32 path dither               0 residual
Zipper sweep sidebands            -82.0 dBFS
Full 7-knob x 4-rate reverb       Size/Damp/Tone/Stereo/Wet/Dry/Gain/PreDelay PASS
```

## Phone verification (final APK)

Direct Float32 capture, `PawsSelfTestReceiver --ez direct true`:

```text
19/19 PASS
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
```

Live production sink on phone speakers (`tools/verify_stage1_live.py`):

```text
13/13 PASS

live_bypass  AudioTrack 44100 Hz encoding=4 offload=false underruns=0
live_48      AudioTrack 48000 Hz encoding=4 offload=false underruns=0
live_96      AudioTrack 96000 Hz encoding=4 offload=false underruns=0
live_skip    SoX 44.1 -> 48, post-flush peak 0.0
live_extended preAtten -45.5 dB, true peak 0.9661, output peak 0.9661
toggle10     10 cycles, max transition 9 ms, max sample step 0.0382,
             underruns 0, requestOutputReconfiguration 0, AudioTrack underrun 0
```

All live captures were finite Float32; no NaN, no clipping above 1.0.

## Build / packaging gates

```text
JVM:                2132 tests, 0 failures, 1 skipped
Host DSP suite:     58/58 PASS
Device EQ/MSEB:     19/19 PASS
Device live suite:  13/13 PASS
ELF 16 KB check:    every packed arm64 .so align=0x4000 relro=1 bind_now=1
APK SHA-256:        acb3d4c7dad6ea7997365576308b1b341b83468b41acf1605a9a17fdd0f314bf
```

## Stage 1 exit

**Stage 1 is 100% PASS.** Stage 2 (USB DAC) starts only now, with
`scripts/verify_usb_dac.sh` on the plugged-in DAC.
