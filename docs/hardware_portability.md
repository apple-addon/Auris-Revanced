# Hardware portability — changing phone or DAC

Date: 2026-12-03  
Verified pair: Samsung SM-S901E (Android 14) + Shanling UA4 `20b1:3026`  
Status: DSP accuracy is hardware-independent; the USB transport is
descriptor-driven, but only this pair has passed the full physical scorecard.

## Verdict

- **EQ/MSEB/DSP accuracy carries over.** The same APK runs the same
  `libaurisdsp.so` coefficients and dither/quantizer on any arm64 phone.
  Twelve randomized EQ cases matched the exact RBJ response within 0.20 dB.
- **PCM USB playback should carry over to other UAC1/UAC2 DACs.** Alternate
  settings, channel counts, bit depths, feedback endpoints and clock sources
  are read from descriptors; the code does not depend on the UA4's alt 4.
- **Native DSD does not automatically carry over.** It requires the DAC to
  advertise UAC2 `RAW_DATA` (`bmFormats` bit 31). The current raw packer emits
  `DSD_U32_BE` only. A DAC that uses `DSD_U32_LE` needs DoP or a code change.
- **Long-run clocking does not automatically carry over.** Async-feedback
  polling is enabled by a UA4-specific quirk. Unknown DACs use conservative
  nominal pacing, which can drift on a long soak.
- **Nothing is claimed for a new pair until the acceptance matrix below passes
  on that pair.** A clean failure is preferable to wrong-speed or wrong-bit
  playback.

## What is generic

| Layer | Implementation |
|---|---|
| UAC1/UAC2 parsing | Interface/AS_GENERAL/FORMAT_TYPE/endpoint descriptors, fail-closed |
| PCM alternate selection | By bits, rate and channels, not by fixed alt number |
| Rate support | Clock Source GET_RANGE plus descriptor rate tables, including 705.6/768 kHz |
| Clock topology | INPUT_TERMINAL → Clock Source/Selector graph, then bounded ID probing |
| Hardware volume | Feature Unit discovery with playback-path ordering and fallback IDs |
| Integer PCM | S16_LE / S24_3LE / S32_LE, exact payload hashes |
| DoP | 24-bit PCM carrier at 2× the DSD bit rate, exact payload hashes |
| DSP | EQ, MSEB, preamp, tone, balance, stereo/mono, compressor, limiter, reverb |
| Dither/quantizer | TPDF and shaped dither, quantizer to the wire depth |

## What is device-specific

| Area | Current behavior | Risk on new hardware |
|---|---|---|
| Async feedback | `Auto` enables continuous feedback for any UAC2 DAC with an explicit feedback IN endpoint; UA4 needs no VID:PID entry | A UAC1 async DAC or a DAC without a feedback endpoint still needs the explicit `Continuous` choice |
| Native DSD byte order | `U32_BE` is the verified default; `U32_LE` byte-swaps each four-byte slot; `DoP only` refuses raw slots | A DAC with a non-standard DSD container still needs DoP or a new profile |
| Native DSD availability | Only when `RAW_DATA` is advertised | Many DACs expose DoP only; Native Raw selection fails cleanly |
| DoP availability | Needs a 24-bit PCM alt at 176.4/352.8 kHz | DSD64-only DAC supports only 176.4 kHz |
| Clock readback | Fails closed if SET_CUR is untrusted and GET_CUR is absent | A DAC with unusual clock IDs may refuse bit-perfect rather than play at the wrong speed |
| Rate-change ordering | `Standard` or `Drop Alt-0 first`; PLL settle 0–100 ms, default 35 ms | Some DACs need the drop-ordering or a longer settle |
| USB host | Phone must supply OTG power and permit raw usbfs isochronous URBs | Bus-powered DACs can brown out on weak ports |
| Background life | Foreground service + wake lock | OEM battery managers can still kill long playback |
| Non-USB outputs | AudioTrack / AAudio / OpenSL ES / HiBy routes | Entirely phone-specific; unaffected by the DAC |
| USB System Bit-Perfect | OS mixer route | Not offered by this Samsung build; other vendors differ |

## Runtime compatibility controls

These are under **Audiophile → Advanced tweaks → USB audio** and need no
recompile or per-device build:

| Setting | Values | What it changes |
|---|---|---|
| Async feedback | Auto / Continuous / Nominal | Auto is descriptor-driven for UAC2; the UA4 resolves to Continuous exactly as before |
| Native DSD packing | U32_BE / U32_LE / DoP only | U32_LE swaps the four bytes in each channel slot; DoP only forces the 24-bit carrier instead of raw slots |
| Rate-switch sequence | Standard / Drop Alt-0 first | Drop Alt-0 first for DACs that reject SET_CUR while streaming |
| PLL settle delay | 0–100 ms, default 35 | Wait after SET_CUR before GET_CUR verification |

The first three are settings-only policies; the DSP chain, EQ coefficients and
DSD rate selection are unchanged.

### Source-faithful PCM

- **Auto sample rate** follows the track. A fixed rate is only used when the
  listener explicitly selects one.
- **Auto sample format** follows the source depth: 16-bit -> S16_LE, 24-bit ->
  S24_3LE, 32-bit -> S32_LE. A 16-bit track is not padded to 24-bit and a
  24-bit track is not narrowed to 16-bit.
- The app-side EQ/MSEB/limiter cascade runs in Float64 internally and is
  quantized back to the source depth at the USB wire. Bit-perfect bypasses the
  cascade entirely and writes the decoder's integer samples unchanged.
- The 64-bit pipeline switch names the app-side precision. The PAWS native tap
  is still limited to Float32 by its WAV pipe; it is not reported as Float64.

## Acceptance matrix for a new phone + DAC

Run in this order. Do not mark a row PASS from configuration alone; each audio
row must produce exact payload hashes and zero xruns.

| # | Gate | Pass criterion |
|---|---|---|
| 1 | Enumeration | DAC name/VID/PID read; UAC version, clock source(s), Feature Unit, raw-DSD bit and stated rates dumped |
| 2 | Integer PCM | Every DAC-stated PCM rate/bit depth: exact payload hash, correct readback, 0 xruns, 0 strikes |
| 3 | Hardware volume | FU levels change without changing the PCM payload; 0 xruns |
| 4 | Rate transitions | At least 10 rapid changes; no stuck clock, no wrong-speed playback |
| 5 | DoP | 176.4/352.8 kHz (if stated): exact DoP payload, 0 xruns, DAC locks |
| 6 | Native DSD | Only if `RAW_DATA` is advertised: DSD64/128/256/512 (as supported), exact payload, 0 xruns, DAC display confirms DSD |
| 7 | Processed USB | DSP → SoX → dither → wire depth at 44.1→96 kHz; 0 xruns |
| 8 | Extended Range | +50 dB path stays finite, limiter active, 0 xruns |
| 9 | Soak | 600 s screen-off: 0 xruns, 0 strikes, no detach, stable feedback |
| 10 | Reconnect | Physical unplug → `-ENODEV`, no crash; replug → fresh claim and stream |
| 11 | Controls | EQ/MSEB suite passes; 12 random EQ frequencies within 0.20 dB of RBJ |
| 12 | Phone outputs | Speaker/wired/Bluetooth routes still configure and play on the new phone |

### Commands

```bash
export ADB=/tmp/opencode/adbdev
/tmp/opencode/qa-venv/bin/python tools/verify_stage2_usb_dac.py --soak 600
/tmp/opencode/qa-venv/bin/python tools/verify_all_controls.py --no-jvm
```

The current Stage 2 scorecard was calibrated for the UA4. Its Gate 0 identity
row and Gate 5 `alt == 4` row are UA4 assertions and are expected to differ on
another DAC; re-baseline those two rows, but keep every payload-hash, readback
and xrun check.

## If a new DAC fails

1. **PCM fails at one rate** — check the descriptor rate table and GET_RANGE;
   do not force a rate the DAC did not state.
2. **Rate change fails** — add a `DacQuirkProfile` for that VID:PID with
   `altBeforeSetCur = true` and/or a longer `settleDelayMs`.
3. **Long soak drifts/xruns** — select `Continuous` for that async DAC, then
   rerun the 600 s soak; if it still drifts, add a per-device quirk profile.
4. **No GET_CUR readback** — keep fail-closed behavior unless the descriptor
   graph names the clock and the write is trusted; never play at an unverified
   rate.
5. **Native DSD is silent or noisy** — confirm `RAW_DATA` and the slot byte
   order. If the DAC is `DSD_U32_LE`, use DoP until an LE packer path is added
   and verified.
6. **Volume does nothing** — inspect Feature Unit discovery; some DACs use a
   vendor volume unit or no hardware volume. Fall back to software volume
   explicitly, not by pretending DVC worked.

## Bottom line

Changing the phone keeps the DSP math and the app-level features. Changing the
DAC keeps the generic UAC2 PCM/DoP path, but native DSD, 705.6 kHz, hardware
volume and long-run clocking are DAC-specific. Treat every new pair as a new
qualification run, not an assumed pass.
