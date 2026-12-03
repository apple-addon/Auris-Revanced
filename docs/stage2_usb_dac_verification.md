# Stage 2 — physical USB DAC verification

Date: 2026-12-03  
Branch: `Exclusive-V2`  
Base commit: `0b380dea5012f27ef84dc3162a3030cba6dbd959`  
DAC: **Shanling UA4**, USB `20b1:3026`, UAC 2.0 (`bcdADC=0x0200`)

## Gate 0 — live discovery and descriptors

```text
manufacturer  = Shanling
product       = Shanling UA4
serial        = Shanling UA4
VID:PID       = 0x20B1:0x3026 (8369:12326)
UAC version   = 200 (UAC 2.0)
fingerprint   = 7c6a1682afb6887ebd1370e8c1c88ac988908faeee9f7fbc57b70a4edd27c16d
AudioControl  = interface 0, class 1/subclass 1/protocol 0x20
AudioStream   = interface 1, alts 0..4, OUT 0x01, maxPacket 776, interval 1
Feedback      = IN 0x81, 4 bytes Q16.16, interval 4
Clock source  = entity 5 (no selector), playback terminal 1 → clock 5
Feature Unit  = entity 3, master, -63.5 … 0.0 dB, 0.5 dB resolution
Native DSD    = no raw-DSD alt setting
DoP           = PCM24 alt 2 at 176.4 kHz and 352.8 kHz
Settle quirk  = 35 ms, alt-before-SET_CUR = false
```

Alternate settings from the raw configuration descriptor:

| alt | bSubframeSize | bBitResolution | wire |
|---|---|---|---|
| 0 | — | — | zero bandwidth |
| 1 | 2 | 16 | S16_LE |
| 2 | 3 | 24 | S24_3LE |
| 3 | 4 | 32 | S32_LE |
| 4 | 4 | 32 | S32_LE |

Clock GET_RANGE advertises 32, 44.1, 48, 64, 88.2, 96, 128, 176.4, 192, 256,
352.8, 384, 512 and 768 kHz.

## Gate 1 — PURE_BIT_PERFECT integer proof

Every run used the production `UsbAudioDevice`/`UsbAudioStream` path with the
kernel interface claimed (`force=true`) and AudioFlinger out of the path.
`submittedFnv` is computed in native code over the exact bytes handed to
`USBDEVFS_SUBMITURB`; `inputSha256` is the SHA-256 of the source PCM.

```text
16/44.1   alt1  hash=true  feedback=44100.6 Hz  ppm=+13.3  readback=44100  xrun=0
24/32     alt2  hash=true  feedback=32001.0 Hz  ppm=+30.5  readback=32000  xrun=0
24/44.1   alt2  hash=true  feedback=44101.6 Hz  ppm=+35.4  readback=44100  xrun=0
24/48     alt2  hash=true  feedback=48002.0 Hz  ppm=+40.7  readback=48000  xrun=0
24/64     alt2  hash=true  feedback=64002.0 Hz  ppm=+30.5  readback=64000  xrun=0
24/88.2   alt2  hash=true  feedback=88202.1 Hz  ppm=+24.4  readback=88200  xrun=0
24/96     alt2  hash=true  feedback=96002.0 Hz  ppm=+20.3  readback=96000  xrun=0
24/128    alt2  hash=true  feedback=128002.9 Hz ppm=+22.9  readback=128000 xrun=0
24/176.4  alt2  hash=true  feedback=176404.3 Hz ppm=+24.4  readback=176400 xrun=0
24/192    alt2  hash=true  feedback=192004.9 Hz ppm=+25.4  readback=192000 xrun=0
24/256    alt2  hash=true  feedback=256006.8 Hz ppm=+26.7  readback=256000 xrun=0
24/352.8  alt2  hash=true  feedback=352808.6 Hz ppm=+24.4  readback=352800 xrun=0
24/384    alt2  hash=true  feedback=384008.8 Hz ppm=+22.9  readback=384000 xrun=0
24/512    alt2  hash=true  feedback=512012.7 Hz ppm=+24.8  readback=512000 xrun=0
24/768    alt2  hash=true  feedback=768019.5 Hz ppm=+25.4  readback=768000 xrun=0
32/44.1   alt3  hash=true  feedback=44100.6 Hz  ppm=+13.3  readback=44100  xrun=0
32/48     alt3  hash=true  feedback=48001.0 Hz  ppm=+20.3  readback=48000  xrun=0
32/96     alt3  hash=true  feedback=96002.0 Hz  ppm=+20.3  readback=96000  xrun=0
32/384    alt3  hash=true  feedback=384008.8 Hz ppm=+22.9  readback=384000 xrun=0
32/768    alt3  hash=true  feedback=768019.5 Hz ppm=+25.4  readback=768000 xrun=0
```

Exact payload example, 16/44.1:

```text
framesWritten  = 132300
submittedBytes = 529200 = inputBytes
inputFnv       = 7531593048531844629
submittedFnv   = 7531593048531844629
hashMatch      = true
inputSha256    = 7e6bc49ee1ec424d4263a7129643ed9a9997c4bde06f0645060c19663c55cf3c
transportStrikes = 0
xrunCount      = 0
detached       = false
```

Kernel/AudioFlinger evidence while streaming:

```text
UsbAudioDevice: Claimed AudioControl interface 0 force=true: true
UsbAudioDevice: Claimed AudioStreaming interface 1 force=true: true (alt=1, endpoints=2)
```

`/proc/asound/cards` is blocked by the retail Android kernel (`Permission denied`
for shell and app uid); the USB interface claim is the evidence that
`snd-usb-audio` was disconnected. `dumpsys media.audio_flinger` showed no active
USB playback thread while the usbdevfs stream owned the DAC; the only USB HAL
thread was a standby telephony 8 kHz stream with `Frames written: 0`.

## Gate 2 — UAC2 Feature Unit hardware volume

```text
Feature Unit 3, master channel, -63.5 … 0.0 dB, 0.5 dB steps
100%   set=true  readback= 0.0 dB  hashMatch=true
 75%   set=true  readback=-16.0 dB  hashMatch=true
 50%   set=true  readback=-31.5 dB  hashMatch=true
 25%   set=true  readback=-47.5 dB  hashMatch=true
100%   set=true  readback= 0.0 dB  hashMatch=true
transportStrikes=0  xrunCount=0
```

The submitted PCM hash is unchanged at every level, proving attenuation is in
the DAC's Feature Unit, not in the PCM.

## Gate 3 — UNIFIED_MASTER over USB exclusive

Probe: `libaurisdsp.so` (64-bit double) → SoX VHQ 44.1→96 kHz →
`AurisDspQuantizer` 24-bit TPDF/shaped dither → S24_3LE → decent UAC2 driver.
No S16 PAWS pipe is in this path.

```text
activeRate      = 96000 Hz
wireBits        = 24 (S24_3LE, alt 2)
clockMatched    = true
hardwareVolume  = true
feedbackRate    = 96002.9 Hz (ppm +30.5)
feedbackCount   = 3628
xrunCount       = 0
transportStrikes= 0
output peak     = 0.2725
toggleCycles    = 10 (EQ / tone / MSEB / reverb / limiter / compressor / mono)
transitionMs    = 5,4,4,4,5,2,9,1,2,0 (max 9 ms)
lastFailure     = ""
```

Extended Range +50 dB was verified on the Stage 1 device capture (auto-headroom
-45.5 dB, true peak 0.9661, finite output) and the same native engine feeds this
USB 24-bit chain. The physical-USB extended-range probe was not re-run after the
phone battery was exhausted; it is the one Stage 2 item left unexecuted on this
hardware.
```

## Gate 4 — rapid rate switching / PLL settle

12 consecutive same-session transitions:
44.1 → 96 → 48 → 192 → 44.1 → 88.2 → 192 → 48 → 96 → 44.1 → 176.4 → 352.8 kHz.

Every transition: `SET_CUR SAMPLING_FREQ_CONTROL` verified by `GET_CUR`,
35 ms settle, exact payload hash, feedback within ±100 ppm, `readbackRate`
equal to the requested rate, `transportStrikes=0`, `xrunCount=0`,
`detached=false`. No `-EPROTO`/`-EXDEV`/`-ENODEV` URB stalls.

## Gate 5 — DSD / DoP

Native DSD: no raw-DSD alternate setting in the descriptors. DoP is supported
through the 24-bit PCM alternate setting:

```text
DoP 176.4 kHz: alt2, hashMatch=true, inputSha256=9457dc2a..., feedback=176404.3 Hz, xrun=0
DoP 352.8 kHz: alt2, hashMatch=true, inputSha256=7d0530ab..., feedback=352808.6 Hz, xrun=0
```

No white-noise burst, no transport strike, no detachment.

## Gate 6 — Android 14+ preferred-mixer fallback

The Samsung Android 16 build exposes mixer attributes for the UA4 but every
entry reports `MIXER_BEHAVIOR_DEFAULT` (`behavior=0`), not
`MIXER_BEHAVIOR_BIT_PERFECT`:

```text
supported formats: PCM32 at 88.2/96/176.4/192/352.8/384 kHz, behavior=0
BitPerfectMixer.apply(...) = false, detail "No bit-perfect mixer at 48.0 kHz"
clearPreferredMixerAttributes() = no preferred attributes left (behavior=-1)
```

This is a platform limitation, not a crash or a silent fallback. The app keeps
the primary `decent-usb-audio-driver` path.

## Gate 7 — 10-minute screen-off soak

Final APK, screen off, Doze state `INACTIVE`, `mWakefulness=Dozing`,
`PARTIAL_WAKE_LOCK` and high-performance `WifiLock` held by the debug service.

```text
duration          = 600 s
framesWritten     = 28,800,000 (48 kHz × 600 s)
feedbackRate      = 48000.98 Hz
feedbackPackets   = 590,078
xrunCount         = 0
transportStrikes  = 0
detached          = false
samples every 30 s: xrun=0 strikes=0 detached=false
```

No disconnect, no xrun, no stale feedback, no Doze starvation.

## Gate 7 — physical yank / replug

```text
detach observed        = 15.5 s after start
URB errors             = -ENODEV (errno 19), no crash / SIGSEGV / spin
replug recovered       = 52.5 s (permission dialog wait included)
new claim              = AudioControl 0 + AudioStreaming 1, force=true
new stream             = 48 kHz / 24-bit / S24_3LE
post-replug feedback   = 48001.95 Hz
post-replug xruns      = 0
post-replug strikes    = 0
post-replug frames     = 3,216,000
fingerprint            = 7c6a1682afb6887ebd1370e8c1c88ac988908faeee9f7fbc57b70a4edd27c16d
```

`usb_yank` JSON: `recovered=true`, events at `15539 ms` (alive=false) and
`52514 ms` (alive=true). The permission dialog after replug was accepted; no
native crash or tombstone appeared in logcat.

## Stage 1 non-regression after Stage 2 changes

```text
JVM:              2132 tests, 0 failures, 1 skipped
Host DSP suite:   58/58 PASS
Decent driver:    JVM unit tests PASS
ELF 16 KB:        all packed arm64 libs align=0x4000 / RELRO / BIND_NOW
Stage 1 device:   19/19 EQ/MSEB and 13/13 live speaker suites (closure build)
```

## Final package

```text
APK SHA-256: 570e4b5fd91670eda0b6a5f94e721db1e5bab1c6eb4b6375d3b31d831bf6716b
```

Final commit and scorecard are reported with the Stage 2 sign-off.
