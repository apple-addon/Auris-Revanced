# Control verification report — exact EQ, tone and MSEB

Date: 2026-12-02
Branch: `Exclusive-V2`
APK under test: `4edf021963d780c9b4f177b2c5c8080cef54c4045ed1ae70088fee91fcd2f98a`

## What changed

HiBy PEQ was removed from the Audio hub and explicitly disabled in
`libhibyservice`. Poweramp's parametric editor is now the only PEQ.

Poweramp EQ, tone and MSEB are one **app-side RBJ cascade** (`ExactParametricEq`)
on every PCM route: phone speaker, Bluetooth, USB through PAWS, and HiBy USB.
Bit-perfect and USB exclusive still bypass DSP by design. PAWS now runs with a
flat DSPI EQ; its native three-shape EQ is never asked to approximate 32 bands.

The PAWS `0x15` gain unit was recalibrated from 15 dB to **12.5 dB**, which is
what the native handler actually applies. A +6 dB band previously measured
+5.0 dB; it now measures +6.000 dB.

## Verification method

1. **JVM DSP suite** — `ExactParametricEqTest`, `SpeakerMsebTest`,
   `ExactEqDspChainTest`, `PawsDspMessagesTest`.
2. **Device PAWS graph** — `tools/verify_all_controls.py` drives
   `PawsSelfTestReceiver`, feeds deterministic tones through the real PAWS
   graph and measures the S16 tap. This is not a mock.
3. **UI path** — `UI.EQ` traces show the editor state; `PAWS.CONTROL` traces
   show the flat native EQ and the live PAWS stages.

## Poweramp EQ / parametric EQ

Every case below is a device measurement through the real graph. Gain is
normalised by the one-way auto-headroom, so the number is the filter's own
response.

| Control | Test point | Requested | Measured | Expected | Status |
|---|---|---:|---:|---:|---|
| Flat identity | 1 kHz | 0.0 dB | -0.000 dB | 0.000 dB | PASS |
| Peak | 47 Hz, Q 0.3 | +8.0 dB | +8.000 dB | +8.000 dB | PASS |
| Peak | 3 210 Hz, Q 10 | -9.0 dB | -9.000 dB | -9.000 dB | PASS |
| Peak | 1 kHz, Q 1 | +6.0 dB | +6.000 dB | +6.000 dB | PASS |
| Low shelf | 200 Hz, Q 0.7 | +6.0 dB | +3.000 dB at f0 | +3.000 dB | PASS |
| High shelf | 8 kHz, Q 1 | -6.0 dB | -3.000 dB at f0 | -3.000 dB | PASS |
| Low pass | 500 Hz, Q 0.707 | 0.0 dB | -3.012 dB | -3.012 dB | PASS |
| High pass | 5 kHz, Q 0.707 | 0.0 dB | -3.012 dB | -3.012 dB | PASS |
| Notch | 1 kHz, Q 4 | 0.0 dB | -70.3 dB (S16 floor) | reject | PASS |
| Band pass | 2 kHz, Q 2 | 0.0 dB | +0.000 dB | 0.000 dB | PASS |
| 32-band cascade | band 21, 1 kHz | +6.0 dB | +6.000 dB | +6.000 dB | PASS |

JVM coverage additionally proves:

- every band index 0..31 on a 32-band graph;
- peak gain at 47, 123, 777, 3 210, 13 579 and 19 000 Hz;
- Q 0.3 … 10 at arbitrary centres;
- 44.1, 48, 96 and 192 kHz give the same centre and gain;
- per-channel `L`/`R` bands alter only their channel;
- NaN/±Inf inputs clamp safely and never emit a non-finite sample;
- 32-band cascade matches the RBJ sum within 0.08 dB.

## Preamp, headroom, tone

| Control | Test | Measured | Status |
|---|---|---:|---|
| Preamp | +6.0 dB, flat bands | +5.994 dB | PASS |
| Preamp | -6.0 dB, flat bands | -6.000 dB | PASS |
| Preamp | 0.0 dB, flat bands | +0.0003 dB | PASS |
| Bass tone | 100 %, 31 Hz | +14.64 dB | PASS |
| Treble tone | 100 %, 16 kHz | > +12 dB (JVM) | PASS |
| Auto headroom | +6 dB band | -7.5 dB one-way, no S16 clip | PASS |

Tone is app-side now, so it behaves identically on speaker, Bluetooth, USB
PAWS and HiBy. PAWS' own tone stage is held neutral.

## HiBy MSEB

One axis moved to +100 at a time; measured at the intended region and
normalised by auto-headroom.

| Axis | Test tone | Measured | Minimum | Status |
|---|---:|---:|---:|---|
| Overall temperature | 100 Hz (low side) | +5.715 dB | +4.0 dB | PASS |
| Bass extension | 42 Hz | +6.000 dB | +4.0 dB | PASS |
| Bass texture | 96 Hz | +4.998 dB | +3.5 dB | PASS |
| Note thickness | 240 Hz | +4.500 dB | +3.0 dB | PASS |
| Voice | 1.1 kHz | +4.000 dB | +3.0 dB | PASS |
| Female overtones | 3 kHz | +4.001 dB | +3.0 dB | PASS |
| Sibilance LF | 5.6 kHz | +3.500 dB | +2.5 dB | PASS |
| Sibilance HF | 8.6 kHz | +3.500 dB | +2.5 dB | PASS |
| Air | 16 kHz | +4.980 dB | +4.0 dB | PASS |

JVM tests also prove each axis leaves the far bands within tolerance, so the
sliders are not disguised broadband gains. Impulse Response is a real
transient shaper (crest factor rises at +100 and falls at -100); the other
nine axes are RBJ filters.

## Stereo, balance, mono

Measured with L = 440 Hz and R = 1 kHz.

| Control | Measurement | Status |
|---|---|---|
| Balance L100 | L 0.1414, R 0.0000 | PASS |
| Balance R100 | L 0.0000, R 0.1414 | PASS |
| Balance center | L 0.1414, R 0.1414 | PASS |
| Mono | L == R, correlation 1.000 | PASS |
| Stereo width 0 % | identity (side 0.100) | PASS |
| Stereo width 100 % | side 0.300 (+9.5 dB) | PASS |

## Routing and regression guards

- `ExactEqDspChainTest` proves the production `DspChain` applies the exact EQ
  even with **no PAWS host**, so USB/HiBy/Bluetooth use the same filter code as
  the speaker.
- `PAWS.CONTROL` on device carries `equ=false`, one disabled band, preamp 1.
  The native three-shape EQ cannot double-filter.
- Toggling `Equ` emits `UI.EQ` + `PAWS.CONTROL` only; no `PAWS.SESSION` reopen
  and no `SETTINGS.ROUTE: requestOutputReconfiguration` from the toggle.
- HiBy PEQ is gone from the Audio hub (`AudioSettingsPage.PEQ` and
  `AudioSettingsDialog.HibyPeq` removed) and is disabled on engine load.
- Bit-perfect still bypasses DSP and USB exclusive raw writes, so its samples
  stay untouched. USB exclusive in UNIFIED_MASTER now runs the same exact
  app-side DSP and sends the processed bytes to the DAC; only PURE_BIT_PERFECT
  takes the untouched path.

## Reproduce

```sh
# JVM + device, writes tools/verify_all_controls_report.json
/tmp/opencode/qa-venv/bin/python tools/verify_all_controls.py

# JVM only
/tmp/opencode/qa-venv/bin/python tools/verify_all_controls.py --no-device
```

The device layer requires the debug APK installed, adb reachable through
`ADB` (default `/tmp/opencode/adbdev`), and numpy.

## Tempo correction

The native PAWS `g0(tempo)` control was measured with the device self-test:
0.75x and 1.25x both produced the same 3.000 s tap length, so it was a no-op
and the Poweramp tempo dial was dead whenever `playbackSpeedForCurrentEngine()`
returned 1.0. Tempo now belongs to Media3's playback speed on every PCM route;
PAWS is always sent `tempo=1.0` so it cannot double-stretch.

## Reverb sanity (PAWS)

| Control | Measurement | Status |
|---|---|---|
| Mix 0.0 | tail RMS 0.000000, dry impulse 0.500 | PASS |
| Mix 0.8, size 0.9 | tail RMS 0.000815, direct 0.114 | PASS |
| PreDelay 0.9 | tail onset shifts; different output hash | PASS |
| Damp 0.0 vs 0.4 | tail RMS 0.000305 vs 0.000327 | PASS |
| Size 0.1 vs 0.9 | output is still bit-identical; native size parameter does not rebuild the room | OPEN |

## Limiter (PAWS)

Hot +1.4 full-scale sine:

| State | Peak | RMS | S16-clipped samples |
|---|---:|---:|---:|
| Limiter OFF | 1.000 | 0.824 | 24,200 |
| Limiter ON | 1.000 | 0.707 | 2,200 |

The limiter cuts saturation by ~11x and holds the ceiling at 0 dBFS. The
remaining clipped samples are S16 saturation at the exact ceiling, not >1.0.

## DVC / volume compensation

`Volume Compensation` was a stored-only switch. It now restores the same
`No DVC Headroom Gain` attenuation while DVC is active, so turning DVC on/off
no longer changes perceived level when compensation is enabled.

## USB exclusive

`USB exclusive` was gated to bit-perfect and therefore skipped `DspChain`.
It now runs in UNIFIED_MASTER with the exact app-side EQ/tone/MSEB, configures
the usbdevfs endpoint for the DSP target encoding, and writes the processed
buffer to the DAC. Raw untouched writes remain only in PURE_BIT_PERFECT.

## Still in the broader audit

The following are outside this EQ/MSEB pass and remain to be swept next:
reverb knobs and RT60, limiter/compressor, tempo, DVC/volume ownership,
ReplayGain, resampler/dither, USB backend matrix and preset round-trips.
