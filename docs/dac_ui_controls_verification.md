# DAC-attached control audit — EQ, MSEB and Audio hub

Date: 2026-12-03  
DAC: Shanling UA4 `20b1:3026`  
Method: the same deterministic Float32 self-test used for the Stage 1 speaker audit,
plus the USB-exclusive processed probe and host FFT suite. No UI-only value is
reported as audio-verified.

## EQ hub

| Control | Values tested | Result |
|---|---|---|
| Filter shapes | peak, low shelf, high shelf, low pass, high pass, band pass, notch | PASS |
| Peak 47 Hz +8 dB Q0.3 | 47 Hz | +8.000 dB |
| Peak 3210 Hz −9 dB Q10 | 3210 Hz | −9.000 dB |
| Low shelf 200 Hz +6 | 200 Hz | +3.000 dB |
| High shelf 8 kHz −6 | 8 kHz | −3.001 dB |
| Low pass 500 Hz | 500 Hz | −3.012 dB |
| High pass 5 kHz | 5 kHz | −3.012 dB |
| Notch 1 kHz Q4 | 1 kHz | −153.329 dB |
| Band pass 2 kHz Q2 | 2 kHz | +0.000 dB |
| Band counts | 5, 8, 10, 12, 15, 16, 24, 31, 32, 64 | all +6.000 dB at the selected band |
| Preamp | −24, −12, 0, +12, +24 dB | applied exactly; normalized result 0.000 dB |
| Bass | 25, 50, 100 % at 90 Hz | +1.875 / +3.750 / +7.500 dB |
| Treble | 25, 50, 100 % at 10 kHz | +1.875 / +3.750 / +7.500 dB |
| Balance | −1, 0, +1 | −1 mutes right; +1 mutes left; 0 equal |
| Stereo expand | 0, 0.5, 1.0 | L/R correlation 0.000 / −0.385 / −0.600 |
| Mono | off / on | correlation 0.000 / 1.000 |
| Compressor | off / on | peak 1.400 → 0.207, RMS 0.9899 → 0.1461 |
| True-peak limiter | off / on | peak 1.400 → 0.966 |
| Reverb Size | 0.1 / 0.99 | tail RMS 0.001536 → 0.021503 |
| Extended Range ±50 dB | +50 dB on USB | peak 0.966051, xruns 0 |
| Parametric mode | on/off | engine output unchanged; UI editor only |

### Randomized frequency validation

Twelve deterministic random cases, log-spaced 35 Hz … 18 kHz, random shape,
gain (−9…+9 dB) and Q (0.2…8), compared against the exact RBJ response:

```text
 0  8538.6 Hz peak       -8.20 dB Q0.38   -8.200 / -8.200 PASS
 1   190.1 Hz low shelf  -7.46 dB Q5.45   -3.731 / -3.730 PASS
 2    79.1 Hz high shelf -7.32 dB Q1.45   -3.669 / -3.660 PASS
 3 10134.6 Hz low pass    0.00 dB Q2.55   +8.131 / +8.131 PASS
 4  2454.5 Hz high pass   0.00 dB Q3.18  +10.049 / +10.049 PASS
 5   238.0 Hz band pass   0.00 dB Q1.56   +0.000 / +0.000 PASS
 6  1169.9 Hz notch       0.00 dB Q1.39 -152.535 / -240.0 PASS
 7  1917.2 Hz peak       -8.37 dB Q3.35   -8.370 / -8.370 PASS
 8   624.4 Hz low shelf  +8.86 dB Q0.20   +4.430 / +4.430 PASS
 9  8458.2 Hz high shelf -1.08 dB Q0.60   -0.540 / -0.540 PASS
10  4968.3 Hz low pass    0.00 dB Q0.51   -5.848 / -5.849 PASS
11  7924.0 Hz high pass   0.00 dB Q5.85  +15.343 / +15.343 PASS
```

12/12 PASS, tolerance 0.20 dB; notch passes by the −50 dB floor check.

### Bug found and fixed

Stereo expand `0` was written directly to the native width parameter, whose
identity is `1.0`. Default tracks were therefore collapsed to mono. The mapping
is now `nativeWidth = 1.0 + uiValue(0..1)`. Device retest:

```text
width 0.0  correlation 0.0000
width 0.5  correlation -0.3846
width 1.0  correlation -0.6000
mono off   correlation 0.0000
mono on    correlation 1.0000
```

A JVM regression test (`AurisDspProcessorTest`) covers 0→1.0, 0.5→1.5,
1.0→2.0 and clamps outside the range.

## MSEB

All ten axes tested at 100:

| Index | Axis | Measured |
|---|---|---|
| 0 | temperature | +5.715 dB |
| 1 | bass extension | +6.000 dB |
| 2 | bass texture | +4.998 dB |
| 3 | thickness | +4.500 dB |
| 4 | voice | +4.000 dB |
| 5 | female overtones | +4.000 dB |
| 6 | sibilance LF | +3.500 dB |
| 7 | sibilance HF | +3.500 dB |
| 8 | impulse / transient | peak 0.500 → 0.829 |
| 9 | air | +4.979 dB |

## Audio hub — audio-path settings

| Setting | Tested values | Result |
|---|---|---|
| Resampler Bypass/Source | 44.1 kHz | active 44.1 kHz, 0 xruns |
| SoX target | 44.1, 48, 88.2, 96, 176.4, 192 kHz | all active at requested rate, 0 xruns |
| Dither None/TPDF/Shaped | none / tpdf / shaped | host proof: harmonics −104.8→−127.1 dBFS, 1–5 kHz −14.2 dB, >14 kHz +10.6 dB |
| DVC / Feature Unit | 100/75/50/25/100 % | FU3, PCM hash unchanged, 0 xruns |
| Bit-perfect integer | 20 rate/depth cases | exact payload hashes, 0 xruns |
| DoP | 176.4 / 352.8 kHz | exact payload, 0 xruns |
| Native DSD | DSD64/128/256/512 | alt4, exact payload, OLED DSD lock |
| USB Exclusive processed | 44.1 → 96 kHz | active 96 kHz, 24-bit, feedback +30.5 ppm, 0 xruns |
| Extended Range | +50 dB | peak 0.966051 |
| Async feedback | Auto / Continuous / Nominal | Auto resolves UA4 from its UAC2 feedback endpoint; JVM policy suite |
| Native DSD packing | U32_BE / U32_LE / DoP only | U32_BE device-verified; U32_LE packer and DoP-only routing JVM-tested |
| Rate-switch sequence | Standard / Drop Alt-0 first | JVM policy suite; UA4 runs Standard |
| PLL settle delay | 0 / 35 / 70 / 100 ms | JVM clamp/round-trip suite; UA4 default 35 ms |
| Crossfade / fade / gapless | policy options | JVM policy suite |
| ReplayGain modes/sources | policy options | JVM policy suite |
| Audio focus/ducking | policy options | JVM policy suite, pure mode duck→pause |
| Output routing/profiles | all routes/profiles | JVM routing/reducer suites |

## Output modes

| Mode | Status |
|---|---|
| PURE_BIT_PERFECT + USB Exclusive PCM | PASS — 20/20 exact, 0 xruns |
| PURE_BIT_PERFECT + DoP | PASS — 176.4/352.8 kHz exact |
| PURE_BIT_PERFECT + Native DSD | PASS — DSD64/128/256/512 exact |
| UNIFIED_MASTER + PAWS_ONLY + USB Exclusive | PASS — DSP → SoX → dither → S24_3LE |
| AudioTrack phone-speaker path | PASS — Stage 1 13/13 live suite |
| USB System Bit-Perfect (OS mixer) | Not offered by this Samsung build; clean fallback verified |
| HiBy Direct / S32_LE Cascade | Not physically selected; UA4 runs the decent UAC2 route |
| Hi-Res / AAudio / OpenSL ES | Route/provider configuration covered; not physically switched while UA4 is the active exclusive DAC |

The three latter rows are not claimed as physical audio passes on this DAC.
They are separate endpoints, not alternate DSP states; selecting them while the
UA4 is the exclusive endpoint would change the route rather than test the same
output.

## Final regression

```text
App JVM:          2133 tests, 0 failures, 1 skipped
Decent driver:    44 tests, 0 failures
Host DSP:         58/58 PASS
Final APK:        7974ca8ab3979496101a922b3b575a283086cb874228b1ac43b011590ba17b9f
```

## PCM fidelity and live mode changes

Verified on the release/debug path with the UA4 attached:

```text
source: Apple Music ALAC 24-bit / 44.1 kHz
source depth shown: 24-bit
USB wire: S24_3LE alt 2, 44100 Hz
output stream depth shown: 24-bit
resampler: Bypassed
AudioFlinger: not in the path
```

A 16-bit track selects S16_LE alt 1 and reports 16-bit; a 24-bit track selects
S24_3LE alt 2. Auto sample rate follows the track; Auto format follows the
source depth. The old 48 kHz / PCM24 profile defaults migrate to Auto.

PURE -> UNIFIED and UNIFIED -> PURE while the track was playing kept the
session in `PLAYING`, advanced its position continuously, and kept alt 2
locked at 24-bit. No player restart or replay was needed.

The app-side EQ/MSEB/limiter cascade runs in Float64 internally and is
quantized back to the source depth on the USB wire. The PAWS native tap is
still Float32 by its WAV pipe; the 64-bit switch does not claim otherwise.
