# Audio exactness and verification status

This document distinguishes source evidence, host-side tests, and physical-device
proof. A successful build, a native function registration, a settings readback,
or a written-byte counter is not bit-exact playback proof.

## Phase 0 baseline

- Project: `Exclusive-V2` at `2da3a15fd3bc05c0af7ee30f3371c9a199305afe`.
- Safety tag: `pre-v6-upgrade-baseline`.
- JVM baseline: 1,817 tests; 1,816 passed, 0 failed, 0 errored, 1 skipped.
- Test task: `:app:testDevDebugUnitTest` (the requested generic
  `:app:testDebugUnitTest` task does not exist for this flavored project).
- ARM64 source-package audit: 12 shared objects passed the existing alignment,
  RELRO, immediate-binding, dependency, and stale-`libstdc++.so` checks.
- Physical devices attached during Phase 0: none.

The complete native hashes and reference revisions are locked in
`docs/native_audit/provenance.json`.

## Required proof profiles

| Profile | Required comparison | Current status |
|---|---|---|
| A — `PURE_BIT_PERFECT` | Decoder integer PCM equals bytes submitted to USB; `maxAbsDiff == 0`, RMS difference `-Infinity`, and raw-PCM SHA-256 values match | **Not run; no implementation/device result claimed** |
| B — single real vendor engine | Ten deterministic renders; output differs from bypassed source and is run-stable | **Not run** |
| C — original vendor reference | Auris single-engine render SHA-256 equals the corresponding original Poweramp/HiBy render | **Not run** |
| D — serial cascade | Ten run-stable renders, distinct from each single engine, with no inter-stage or final clipping | **Not run** |

A Mode 1 badge may be shown as cryptographically verified only when the actual
source-to-submitted-payload comparison passes for the active stream. Static ELF
identity, integer format selection, disabled controls, and native telemetry are
necessary diagnostics but are not substitutes for that comparison.

## Static versus runtime gates

Static smali/ELF inspection can establish method signatures, native registration
offsets, constants, dependency names, and candidate routing behavior. It cannot
establish audible output, post-DSP tap content, USB single ownership, seek/detach
stability, touch-to-DAC latency, or Android-version SELinux behavior.

The following remain explicitly device-gated until captured on API 29–36 as
applicable:

1. PAWS post-DSP Float32 tap tone test and `READY -> ACTIVE` promotion.
2. HiBy MSEB/PEQ processing of written PCM and native response readback.
3. Gate H-OUT branch selection and exclusive USB ownership handoff.
4. Gate P-SCAN plugin loading through the actual vendor scanner.
5. Same-format seek, route change, detach/re-attach, and 50-cycle USB soak.
6. Profiles A/B/C/D and measured control smoothing/latency.

No zero-drop, audible-parity, or cryptographic exactness claim is made from the
Phase 0 host-side baseline alone.
