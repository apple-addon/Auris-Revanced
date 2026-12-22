# Stage 2 — physical Shanling UA4 verification

Date: 2026-12-03  
Branch: `Exclusive-V2`  
DAC: **Shanling UA4**, USB `20b1:3026`, UAC 2.0 (`bcdADC=0x0200`)

## Gate 0 — raw descriptors, clock range and Native DSD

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
Native DSD    = alt 4, AS_GENERAL bmFormats = 0x80000000 (RAW_DATA)
DoP fallback  = PCM24 alt 2 at 176.4 / 352.8 kHz
Settle quirk  = 35 ms, alt-before-SET_CUR = false
```

### Raw alternate-setting descriptors (Interface 1)

```text
alt1 AS_GENERAL   10 24 01 01 05 01 01 00 00 00 02 03 00 00 00 00   bmFormats=0x00000001
alt1 FORMAT_TYPE  06 24 02 01 02 10                               S16_LE, 16-bit
alt2 AS_GENERAL   10 24 01 01 05 01 01 00 00 00 02 03 00 00 00 00   bmFormats=0x00000001
alt2 FORMAT_TYPE  06 24 02 01 03 18                               S24_3LE, 24-bit
alt3 AS_GENERAL   10 24 01 01 05 01 01 00 00 00 02 03 00 00 00 00   bmFormats=0x00000001
alt3 FORMAT_TYPE  06 24 02 01 04 20                               S32_LE, 32-bit
alt4 AS_GENERAL   10 24 01 01 05 01 00 00 00 80 02 03 00 00 00 00   bmFormats=0x80000000
alt4 FORMAT_TYPE  06 24 02 01 04 20                               DSD_U32_BE, 32-bit slot
```

The raw-data bit is in **AS_GENERAL**, not FORMAT_TYPE. The parser now reads
`bmFormats` at AS_GENERAL offset 6; alt 4 is classified as `rawDsd=true`.
Because the descriptor already carries `0x80000000`, no duplicate-32-bit XMOS
heuristic was applied to this unit.

### Clock Source 5 GET_RANGE

`wNumSubRanges = 15`; the parser read the full 2048-byte response without a
fixed 258-byte ceiling.

```text
0f00 007d0000 007d0000 00000000 44ac0000 44ac0000 00000000
80bb0000 80bb0000 00000000 00fa0000 00fa0000 00000000
88580100 88580100 00000000 77010000 77010000 00000000
f4010000 f4010000 00000000 10b10200 10b10200 00000000
ee020000 ee020000 00000000 e8030000 e8030000 00000000
20620500 20620500 00000000 dc050000 dc050000 00000000
d0070000 d0070000 00000000 40c40a00 40c40a00 00000000
b80b0000 b80b0000 00000000
```

Rates: 32, 44.1, 48, 64, 88.2, 96, 128, 176.4, 192, 256, 352.8, 384, 512,
**705.6**, 768 kHz. The earlier missing 705.6 kHz was the single-clock
44.1-family pruning heuristic, not a truncated GET_RANGE buffer; the clock
range is now authoritative.

## Gate 1 — PURE_BIT_PERFECT integer proof

20/20 rate/depth cases exact; native FNV-1a over the exact `SUBMITURB` payload
equals the FNV of the source PCM, and SHA-256 is recorded per case.

```text
16/44.1   alt1  hash=true  feedback=44100.6 Hz  ppm=+13.3  xrun=0
24/48     alt2  hash=true  feedback=48002.0 Hz  ppm=+40.7  xrun=0
24/96     alt2  hash=true  feedback=96002.0 Hz  ppm=+20.3  xrun=0
24/176.4  alt2  hash=true  feedback=176404.3 Hz ppm=+24.4  xrun=0
24/192    alt2  hash=true  feedback=192004.9 Hz ppm=+25.4  xrun=0
24/352.8  alt2  hash=true  feedback=352808.6 Hz ppm=+24.4  xrun=0
24/705.6  alt2  hash=true  feedback=705617.2 Hz ppm=+24.4  xrun=0
24/768    alt2  hash=true  feedback=768019.5 Hz ppm=+25.4  xrun=0
32/44.1   alt3  hash=true  feedback=44100.6 Hz  ppm=+13.3  xrun=0
32/768    alt3  hash=true  feedback=768019.5 Hz ppm=+25.4  xrun=0
```

Exact example, 16/44.1:

```text
framesWritten  = 132300
submittedBytes = 529200 = inputBytes
inputFnv       = 7531593048531844629
submittedFnv   = 7531593048531844629
hashMatch      = true
inputSha256    = 7e6bc49ee1ec424d4263a7129643ed9a9997c4bde06f0645060c19663c55cf3c
```

The kernel interface was claimed with `force=true`; `dumpsys
media.audio_flinger` showed no active USB playback thread while the exclusive
stream owned the DAC.

## Gate 2 — UAC2 Feature Unit hardware volume

```text
Feature Unit 3, master, -63.5 … 0.0 dB, 0.5 dB steps
100%  readback  0.0 dB  hashMatch=true
 75%  readback -16.0 dB hashMatch=true
 50%  readback -31.5 dB hashMatch=true
 25%  readback -47.5 dB hashMatch=true
100%  readback  0.0 dB  hashMatch=true
xruns=0 strikes=0
```

## Gate 3 — UNIFIED_MASTER over USB exclusive

```text
activeRate       = 96000
wireBits         = 24 (S24_3LE, alt 2)
clockMatched     = true
hardwareVolume   = true
feedback         = 96002.9 Hz (+30.5 ppm)
feedbackCount    = 3628
xrunCount        = 0
transportStrikes = 0
outputPeak       = 0.2725
toggleCycles     = 10
transitionMs     = 5,4,4,4,5,2,9,1,2,0 (max 9 ms)
lastFailure      = ""
```

Extended Range `+50 dB`, same USB path, steady limiter:

```text
extended      = true
outputPeak    = 0.966050863 (-0.30 dBTP)
xrunCount     = 0
transportStrikes = 0
lastFailure   = ""
```

## Gate 4 — rapid rate switching / PLL settle

12 consecutive same-session transitions:

```text
44.1 → 96 → 48 → 192 → 44.1 → 88.2 → 192 → 48 → 96 → 44.1 → 176.4 → 352.8 kHz
12/12 exact readback, 12/12 hashMatch, transportStrikes=0, xrunCount=0
```

## Gate 5 — DSD / DoP

Native DSD (`DSD_U32_BE`, alt 4) and DoP fallback (PCM24, alt 2):

```text
DSD64   2.8224 MHz  carrier  88.2 kHz  alt4  hash=true  fb=88202.1 Hz  +24.4 ppm  xrun=0
DSD128  5.6448 MHz  carrier 176.4 kHz  alt4  hash=true  fb=176404.3 Hz +24.4 ppm  xrun=0
DSD256 11.2896 MHz  carrier 352.8 kHz  alt4  hash=true  fb=352808.6 Hz +24.4 ppm  xrun=0
DSD512 22.5792 MHz  carrier 705.6 kHz  alt4  hash=true  fb=705618.2 Hz +25.7 ppm  xrun=0
DoP 176.4 kHz  alt2  hash=true  inputSha256=9457dc2a...
DoP 352.8 kHz  alt2  hash=true  inputSha256=7d0530ab...
```

The Shanling UA4 OLED showed **DSD / DSD64** during the DSD64 stream, and the
user confirmed all DSD rates worked. No white-noise burst, transport strike or
detachment.

## Gate 6 — Android 14+ preferred-mixer fallback

```text
supported mixer attributes: PCM32 at 88.2/96/176.4/192/352.8/384 kHz, behavior=0
BitPerfectMixer.apply(...) = false, "No bit-perfect mixer at 48.0 kHz"
clearPreferredMixerAttributes() = no preferred attributes left (behavior=-1)
```

All framework entries use `MIXER_BEHAVIOR_DEFAULT`, so the platform cannot offer
its own bit-perfect mixer on this build. The primary decent-UAC2 driver remains
active; no crash or silent fallback.

## Gate 7 — 10-minute screen-off soak

Final Stage-2 APK, screen off, Doze state `INACTIVE`, `Dozing`, wake and Wi-Fi
locks held:

```text
duration          = 600 s
framesWritten     = 28,800,000 (48 kHz × 600 s)
feedbackRate      = 48000.98 Hz
feedbackPackets   = 590,488
xrunCount         = 0
transportStrikes  = 0
detached          = false
samples every 30 s: xrun=0 strikes=0 detached=false
```

## Gate 7 — physical yank / replug

```text
detach observed        = 15,539 ms
URB errors             = -ENODEV (errno 19), no crash / SIGSEGV / spin
replug recovered       = 52,514 ms (permission dialog wait included)
recovered              = true
new claim              = AudioControl 0 + AudioStreaming 1, force=true
new stream             = 48 kHz / 24-bit / S24_3LE
post-replug feedback   = 48001.95 Hz
post-replug xruns      = 0
post-replug strikes    = 0
post-replug frames     = 3,216,000
fingerprint            = 7c6a1682afb6887ebd1370e8c1c88ac988908faeee9f7fbc57b70a4edd27c16d
```

No native crash, SIGSEGV, tombstone or spin loop.

## Final gates

```text
JVM app:          2132 tests, 0 failures, 1 skipped
Decent driver:    44 tests, 0 failures
Host DSP:         58/58 PASS
Stage 2 script:   13/13 gates PASS (20/20 matrix; 24/705.6 spot-check exact)
ELF 16 KB:        all packed arm64 libs 0x4000 / RELRO / BIND_NOW
APK SHA-256:      7974ca8ab3979496101a922b3b575a283086cb874228b1ac43b011590ba17b9f
```

Commit and final sign-off hash are reported with the Stage 2 closure.
The DAC-attached control audit is in `docs/dac_ui_controls_verification.md`.
