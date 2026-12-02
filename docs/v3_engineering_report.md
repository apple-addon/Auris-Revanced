# Auris-Revanced Exclusive-V2 — v3 Engineering Progress, Changelog & Root-Cause Report

Generated: 2026-12-02  
Repository: `/root/Auris Revanced`  
Branch: `Exclusive-V2`  
Report scope: everything after the earliest available pre-upgrade baseline, including the PAWS/UNIFIED_MASTER work, the exact-EQ/MSEB rewrite, USB-exclusive DSP routing, and the control QA.

> **Baseline caveat:** this repository has no `pre-v3-upgrade-baseline` tag. The only available pre-upgrade tag is `pre-v6-upgrade-baseline` at `2da3a15fd3bc05c0af7ee30f3371c9a199305afe` (2026-11-29). This report uses that commit as the auditable baseline. If the v3.0 prompt started at a different commit, only the baseline hash changes; every commit and artifact below is from this branch.

---

## 1. Git, Branch & Build Snapshot

### 1.1 Working tree

```text
$ git status --short
(no output)
$ git branch --show-current
Exclusive-V2
$ git rev-parse pre-v6-upgrade-baseline
2da3a15fd3bc05c0af7ee30f3371c9a199305afe
$ git rev-parse HEAD
79235521...
```

- Active branch: **`Exclusive-V2`**
- Baseline: **`2da3a15fd3bc05c0af7ee30f3371c9a199305afe`** (`pre-v6-upgrade-baseline`)
- Code HEAD at verification: **`79235521`**. This report file was committed immediately after the snapshot; it adds no production code.
- Working tree at verification: **clean**.

### 1.2 Commits since baseline (chronological, oldest first)

| Commit | Date (UTC) | Subject |
|---|---|---|
| `4e21c4ea` | 2026-11-29 21:25 | docs(audio): record v6 native contracts |
| `b382df14` | 2026-11-30 07:17 | feat(audio): harden native bootstrap and packaging |
| `5991b0a1` | 2026-11-30 10:02 | feat(audio): wire exact HiBy native controls |
| `22aae006` | 2026-11-30 15:48 | feat(audio): add PAWS bridge, USB core, and proof harness |
| `05b9bb69` | 2026-11-30 16:01 | feat(audio): freeze unified 2-mode UI contract |
| `8757e075` | 2026-11-30 19:22 | feat(audio): wire 2-mode graph and unified hub |
| `8965590c` | 2026-11-30 20:09 | ci(android): use valid draft signing key alias |
| `b8d24373` | 2026-11-30 20:14 | ci(android): preinstall NDK before parallel build |
| `62b00f4e` | 2026-12-01 11:45 | feat(audio): 2-mode PAWS/HiBy/USB engine and reference host hardening |
| `dcf9a3d4` | 2026-12-01 15:03 | feat(paws): real output.cc DSP tap on the PawsPipeline thread |
| `69efafef` | 2026-12-01 17:42 | fix(paws): apply real EQ gains and trace every stage |
| `75ccf941` | 2026-12-01 18:06 | feat(ui): remove first-run and startup prompts |
| `b7e9397a` | 2026-12-01 19:06 | feat(ui): give every Audiophile row its own page |
| `6c22e624` | 2026-12-01 19:31 | fix(ui): full-screen Audiophile pages and diagnostics |
| `e850b014` | 2026-12-01 21:32 | fix(paws): remove start/seek prebuffer and handoff churn |
| `926664b5` | 2026-12-01 21:43 | fix(paws): prime two tap packets before starting AudioTrack |
| `1111706e` | 2026-12-02 03:34 | feat(sources): default installs to the Apple Music addon |
| `57b709e3` | 2026-12-02 05:30 | fix(audio): make HiBy MSEB/PEQ audible on phone speaker |
| `5c6092fb` | 2026-12-02 06:06 | fix(audio): show Poweramp controls live with PAWS on speaker |
| `dc4db8af` | 2026-12-02 06:11 | fix(audio): honor seek fade and explain PAWS crossfade limits |
| `5f16a2ac` | 2026-12-02 10:19 | feat(audio): exact Poweramp EQ and MSEB on every PCM route |
| `a0f5861e` | 2026-12-02 11:16 | fix(audio): unify tempo and keep native PAWS stages neutral |
| `9f0d2f35` | 2026-12-02 12:12 | fix(usb): run exact DSP on USB exclusive unless bit-perfect |
| `79235521` | 2026-12-02 12:19 | fix(volume): wire DVC compensation and verify limiter |

### 1.3 Diff totals

```text
$ git diff --shortstat pre-v6-upgrade-baseline..HEAD
222 files changed, 31083 insertions(+), 2332 deletions(-)
```

Action breakdown from `git diff --name-status`:

| Action | Count |
|---|---:|
| Added (`A`) | 127 |
| Modified (`M`) | 87 |
| Deleted (`D`) | 4 |
| Renamed (`R100`) | 4 |
| **Total** | **222** |

### 1.4 Build artifacts

```text
APK: app/build/outputs/apk/dev/debug/app-dev-arm64-v8a-debug.apk
Variant: devDebug
ABI packaged: arm64-v8a
Size: 197,144,123 bytes
SHA-256: 4edf021963d780c9b4f177b2c5c8080cef54c4045ed1ae70088fee91fcd2f98a
Gradle: BUILD SUCCESSFUL
```

Native libraries in the APK (`app/src/main/jniLibs/arm64-v8a/`, SHA-256 prefix):

| Library | SHA-256 prefix | 16 KB LOAD align | BIND_NOW |
|---|---|---:|---|
| `libauriscore.so` | `9998171ca962aca5` | `0x4000` | yes |
| `libffmpegJNI.so` | `1842d2b3c6c7ca03` | `0x4000` | yes |
| `libffmpeg_neon.so` | `207a33359e2358e9` | `0x4000` | yes |
| `libhibyaudioutils.so` | `4d742f45b0076686` | `0x4000` | yes |
| `libhiby_plugin_balance.so` | `96422655a31d8fc5` | `0x4000` | yes |
| `libhiby_plugin_efos_spatializer.so` | `d78e105bcd6e5182` | `0x4000` | yes |
| `libhiby_plugin_efos_virtualizer.so` | `d53e084032c132a8` | `0x4000` | yes |
| `libhiby_plugin_sound_field.so` | `1f8b83198bbdecb1` | `0x4000` | yes |
| `libhibyservice.so` | `dce9a1a682dfc76b` | `0x4000` | yes |
| `liblhdc.so` | `f0982785f10e145d` | `0x4000` | yes |
| `libsmartusb_jni.so` | `09f4a4b3fd7e1a74` | `0x4000` | yes |
| `libusb.so` | `a6f280c7c0c5034d` | `0x4000` | yes |

`libauriscore.so` is the rebranded vendor PAWS core. Its full SHA-256 is
`9998171ca962aca5a4f28ccdcd6b63186af6cb849cae9a5b3c7540018a502dfa`.
There is **no `libaurisdsp.so`** in this build.

---

## 2. Phase-by-Phase Scorecard Against the v3.0 Prompt

**Important architectural fact:** this branch implements a **2-mode** engine
(`AudioEngineMode.PURE_BIT_PERFECT` and `UNIFIED_MASTER`) with three
UNIFIED_MASTER topologies (`PAWS_ONLY`, `HIBY_ONLY`, `CASCADE`). It does **not**
contain the v3.0 four-mode selector (`POWERAMP_PARITY`, `HIBY_NATIVE`,
`AURIS_HYBRID_MASTER`) or a `libaurisdsp.so` L0–L6 stack. The table below marks
those deliverables honestly.

| v3.0 Phase / Deliverable | Status | Exact implementation summary | Proof / artifacts | Remaining work |
|---|---|---|---|---|
| **Phase 0 — Audit & Ground Truth** | **PARTIAL** | Native audit files exist: `docs/native_audit/discovered_contracts.json`, `provenance.json`, `core_identity.md`, `baseline_tests.txt`. PEQ band count is 10; HiBy PEQ ranges 30–20,000 Hz, Q 0.2–20, gain −9…+9, preamp −9…+2; `fmadd d*` 85/130 and `fmadd s*` 941/943 recorded; `PeqNativeUtils.getParameter` is banned and guarded. | `core_identity.md`, `PeqNativeUtilsBanTest`, `ReferenceBootstrapContractTest`; `docs/audit_ground_truth.md` does **not** exist. | The named `docs/audit_ground_truth.md` was not produced. `arrays.xml` extraction and a standalone 139-method JNI count are not in this tree. |
| **Track A — Native HiBy Bridge** | **PARTIAL** | `HibyHostRuntime` uses `libhibyservice.so` through `SmartAv`/`DspUtil`; plugin symlinks are created by `HibyPluginSymlinker`; filenames with spaces are preserved. `PeqNativeUtils.getParameter` is not called; `setParameter` is validated. MSEB binding is implemented but **native MSEB is now explicitly disabled** because the app-side exact MSEB replaced it. HiBy PEQ was removed from the UI and disabled in the native engine. | `HibyPluginSymlinkerTest`, `HibyNativeSettingsTest`, `PeqNativeUtilsBanTest`, `ReferenceEngineLoader.loadHiby()`. | The full 139-method JNI audit is not reproduced as a standalone report. Native MSEB is unavailable by design; only the UI name remains. |
| **Track C — Poweramp Native / PAWS Engine** | **PARTIAL** | PAWS host is staged from `assets/reference/paws_host.apk`, loaded with `DexClassLoader` (`HostFirstDexClassLoader`, `EngineClassLoaderHolder`), and `libauriscore.so` is the rebranded `libpowerampcore.so`. The WAV pipe, `request_open`, `DSPi` 0x14/0x15 messages, `output.cc` tap and reverb plugin work on device. `HostApkStager` marks the extracted APK read-only. | `PawsHostRuntime`, `PawsAbi`, `PawsBridgeApi`, `PawsDspMessagesTest`, `PawsWavCodecTest`; device trace shows `0x14 accepted=true`, `0x15 accepted=true`, `request_open result=0`. | No Go/No-Go gate document; PAWS is a 3-shape native EQ, now bypassed for EQ by the app-side RBJ engine. Full Poweramp parity is not implemented. |
| **Track B & Hybrid Master — `libaurisdsp.so`** | **SKIPPED / NOT IMPLEMENTED** | No `libaurisdsp.so` exists. There is no 64-bit double parity path, no L0–L6 layer model, no reserved macro band IDs, no app-side compressor, no `libsoxr` VHQ resampler, no TPDF/noise-shaped dither. The app-side `ExactParametricEq` is a Kotlin float32 RBJ cascade, not this library. | Absence proven by `find`/`grep`; APK `.so` list in §1.4. | This is the largest missing v3.0 deliverable. It must be treated as future work, not as delivered. |
| **Media3 / ExoPlayer Pipeline** | **PARTIAL** | `PrecisionAudioSink` drives `DspChain`; `SonicAudioProcessor`, `SilenceSkippingAudioProcessor`, `FfmpegAudioRenderer`/`FfmpegLibrary`, `BitPerfectMixer.setPreferredMixerAttributes`, focus/ducking policy are present. Exact EQ runs before PAWS/HiBy on every PCM route; PURE_BIT_PERFECT skips DSP. | `DspChain.kt`, `PrecisionAudioSink.kt`, `PlaybackService.kt`, `BitPerfectMixer.kt`, `ExactEqDspChainTest`. | No `OFFLOAD_MODE_DISABLED` symbol exists in this tree. Decoder priority and Android 14 mixer attributes need hardware verification. |
| **Hardening `audio/decent-usb-audio-driver`** | **PARTIAL** | Added `DacDescriptorFingerprint`, `DsdRoutePolicy`, `RateChangePlan`, `Uac2ClockController`, `Uac2ClockDescriptors`, `Uac2FeatureUnitVolume`, `UsbRingGeometry`, `UsbControlTransferPort`; modified USB JNI and `UsbAudioStream`. Existing code has SPSC ring, padded 24-in-32, DoP/raw DSD descriptors, UAC2 volume. | `DecentUsbAudioOutput`, `UsbExclusiveArbiter`, driver tests; `scripts/usb_soak_test.sh` exists. | **No real USB DAC test was run.** 1-hour soak, cable yank, 3-strike URB, PLL settle, async feedback and hardware-volume readback are unverified on hardware. |
| **Unified Settings UI & Persistence** | **PARTIAL** | 2-mode hub, Audio Info/diagnostics, output routes/profiles, Poweramp EQ Hub (graphic/parametric), MSEB, Reverb, Balance & Tempo, AutoEq DB, preset import/export, headroom/overload/bit-perfect readouts. | `AudioSettingsHub.kt`, `AudioSettingsHubDialogs.kt`, `PowerampEqualizerPage.kt`, `HiByMsebSurface.kt`, `AudioDiagnosticsCollector.kt`, `AudioPreset`/`AutoEqDatabase`. | No four-mode selector, no L0–L6 layout, no per-device DataStore presets (SharedPreferences is used), no fidelity-score dialog/headroom meter as named in v3.0. |
| **Build Hardening & Automated Verification Gates** | **PARTIAL** | All 12 arm64 libs are 16 KB-aligned (`0x4000`) and `BIND_NOW`; ProGuard/R8 rules and CI workflows changed; JVM suite runs; device PAWS harness exists. | Manual `readelf -lW/-dW` output in §6; `tools/verify_all_controls.py`; `testDevDebugUnitTest` 2143 tests / 0 failures / 1 skipped. | The named `tools/verify_elf_16kb.sh` and `tools/verify_dsp_suite.py` do **not** exist. No zipper/true-peak/SoX measurement suite was run. |

---

## 3. Detailed File-by-File Changelog

### 3.1 Key-file changelog (symbols and reasons)

| File | Action | Key symbols / functions | Reason |
|---|---|---|---|
| `app/src/main/java/com/music/bitchord/playback/reference/ExactParametricEq.kt` | Added | `ExactParametricEq`, `Config`, `Band`, `Chain`, `Stage`, `Rbq.coefficients`, `buildConfig`, `msebBands`, `effectivePreamp`, `reset` | Single app-side RBJ EQ for Poweramp EQ, tone and MSEB on all PCM routes; all 7 shapes, 32 bands, per-channel, auto-headroom, MSEB transient shaper. |
| `app/src/main/java/com/music/bitchord/playback/audio/DspChain.kt` | Modified | `exactEq`, `exactEqActive`, `isBypassed`, `process`, `flush`, `reset` | Runs exact EQ on every non-bit-perfect route and prevents the sink passthrough from skipping it. |
| `app/src/main/java/com/music/bitchord/playback/PlaybackService.kt` | Modified | `PawsControlState` feed, `ModuleRouting`, `playbackSpeedForCurrentEngine`, `loudnessGainFor`, `dvcVolumePlan` | PAWS kept flat for EQ/tone; MSEB native removed; tempo routed to Media3; DVC compensation wired; no MSEB/PEQ reload on toggle. |
| `app/src/main/java/com/music/bitchord/playback/audio/PrecisionAudioSink.kt` | Modified | `startExclusiveIfWanted`, `maybeAdoptExclusive`, `tryExclusiveProcessed`, `handleBuffer`, `appOwnsVolume` | USB exclusive now runs DSP unless PURE_BIT_PERFECT, writes processed PCM, drains pending exclusive output, avoids double volume. |
| `app/src/main/java/com/music/bitchord/playback/reference/paws/PawsHostRuntime.kt` | Modified | `setControls`, `applyDesiredControls`, `syncVendorEqBands`, `toneBand`, `setReverb`, `applyDeferredControls` | Flat native EQ, neutral tone, correct 12.5 dB gain unit, reverb rebuild attempt, control retry after session open. |
| `app/src/main/java/com/music/bitchord/playback/reference/paws/PawsDspMessages.kt` | Modified | `eqStructure`, `eqGains` | 0x15 gain divisor changed 15 → 12.5 dB; native type order documented. |
| `app/src/main/java/com/music/bitchord/playback/reference/paws/PawsNativeProcessor.kt` | Modified | `process`, `configure`, pre-roll, fingerprint | Removed obsolete speaker headroom scaling; exact EQ owns it. |
| `app/src/main/java/com/music/bitchord/playback/reference/ReferenceEngineLoader.kt` | Modified | `loadPaws`, `loadHiby` | HiBy PEQ and native MSEB explicitly disabled after load; capability list no longer advertises PEQ. |
| `app/src/main/java/com/music/bitchord/playback/reference/UnifiedAudioGraphRouter.kt` | Modified | `hibyModulesOn`, `applyUnifiedPreampDb` | MSEB/PEQ no longer force native routes; preamp callback no longer uses HiBy PEQ. |
| `app/src/main/java/com/music/bitchord/playback/reference/AurisAudioOutputProvider.kt` | Modified | `hibyAudioOutput`, cascade headroom | Removed PEQ preamp dependency; exact EQ owns headroom. |
| `app/src/main/java/com/music/bitchord/ui/player/AndroidAudioOutputProcessing.kt` | Modified | `ReferenceAudioEditor`, `OutputEditor`, `powerampProcessing`, Poweramp/MSEB surfaces | Removed HiBy PEQ editor/tile; live state now reflects app-side exact EQ. |
| `app/src/main/java/com/music/bitchord/ui/audio/AudioSettingsUiState.kt`, `AudioSettingsHub.kt`, `AudioSettingsHubDialogs.kt`, `ui/screens/SettingsAudio.kt` | Modified | `AudioSettingsPage`, `AudioSettingsDialog`, editor rows | PEQ page/dialog/target removed. |
| `app/src/main/java/com/music/bitchord/data/settings/AppSettings.kt` | Modified | `setPowerampEqState`, PEQ mirror removal, `setHibyPeqState` removal | Poweramp state no longer mirrors into HiBy PEQ; no double EQ. |
| `app/src/main/java/com/music/bitchord/playback/reference/SpeakerHibyEq.kt` | Deleted | — | Replaced by `ExactParametricEq`; no folded 10-band approximation. |
| `app/src/main/java/com/music/bitchord/playback/reference/ReferenceDiagnostics.kt` | Added | `selfTestActive` | Debug self-test gate so live settings cannot overwrite a measurement scenario. |
| `app/src/debug/java/.../PawsSelfTestReceiver.kt` | Added | `PawsSelfTestReceiver`, `PawsSelfTest`, `Signal` | Debug-only real-PAWS measurement rig; writes S16 input/output + metadata. |
| `app/src/test/.../ExactParametricEqTest.kt` | Added | 12 RBJ/NaN/sample-rate/per-channel/32-band tests | Exact EQ proof. |
| `app/src/test/.../SpeakerMsebTest.kt` | Added | 10 MSEB axis tests + crest-factor test | MSEB proof. |
| `app/src/test/.../ExactEqDspChainTest.kt` | Added | `isolateChainAppliesExactEqWithoutPawsHost` | Proves exact EQ runs in production chain without a PAWS host. |
| `app/src/test/.../PawsDspMessagesTest.kt` | Modified | 0x15 gain bit expectations | Updated to the measured 12.5 dB unit. |
| `app/src/test/.../UnifiedAudioGraphRouterTest.kt`, `AurisAudioOutputProviderTest.kt` | Modified | MSEB route/cascade expectations | Tests updated for PEQ removal. |
| `app/src/main/cpp/paws_reference/paws_pcm_bridge.cpp` | Modified | SPSC input/output bridge, WAV header, generation fence | Real PAWS PCM transport and exact output tap. |
| `app/src/main/cpp/auris_native_bridge/native_bridge.cpp`, `loaded_image.h` | Modified/Added | library probe, loaded image identity | Host-core validation and 16 KB-safe loading. |
| `audio/decent-usb-audio-driver/src/main/jni/usb-audio-output.cpp/.h` | Modified | UAC2 clock/volume/DSD/ring paths | USB driver hardening. |
| `audio/decent-usb-audio-driver/src/main/kotlin/...` | Added/Modified | UAC2 descriptors, clock controller, feature-unit volume, ring geometry, DSD policy | USB driver hardening. |
| `app/src/main/AndroidManifest.xml`, `app/build.gradle.kts`, `app/proguard-rules.pro` | Modified | debug receiver, packaging, R8 keep rules | Build/package hardening. |
| `docs/control_verification_report.md`, `tools/verify_all_controls.py`, `tools/verify_all_controls_report.json` | Added | control scorecard + device harness | Measured EQ/MSEB evidence. |
| `docs/paws-trace.md`, `docs/plugin-msg.md`, `docs/hiby_mseb_map.md`, `docs/EXACTNESS.md`, `docs/native_audit/*` | Added/Modified | PAWS trace, DSPI messages, MSEB map, native contracts | Audit and root-cause evidence. |

### 3.2 Complete changed-file manifest

The complete `git diff --name-status pre-v6-upgrade-baseline..HEAD` manifest is in Appendix A. It lists all 222 paths and their action. The categories are: 127 added, 87 modified, 4 deleted, 4 renamed. Test files are tests; docs are evidence; production paths are listed with the symbols above where they are load-bearing.

---

## 4. Issues Encountered, Root Causes & Exact Fixes

### 4.1 `UNIFIED_MASTER` / PAWS distortion when `Equ` is ON

- **Symptom:** with EQ ON, output distorted/clipped; with EQ bypassed, clean.
- **Root cause, three separate defects:**
  1. `PawsDspMessages.eqGains` divided dB by **15**, but the native 0x15 handler applies **12.5 dB per normalized unit**. A requested +6 dB band arrived as **+5.0 dB** and the mismatch pushed boost into the S16 ceiling.
  2. `SpeakerHibyEq.peqBands`/`powerampBands` used the UI enum ordinal as the native type. Native order is **0 low shelf, 1 high shelf, 2 peak**; Peak/Low Shelf/High Shelf were rotated, and pass/notch shapes had no native type.
  3. MSEB + PEQ + Poweramp were folded into 10–12 approximate bands, dropping controls and combining gains into uncontrolled peaks.
- **Fix:** replaced the approximation with `ExactParametricEq` (RBJ, float32) before PAWS; set PAWS native EQ flat (`equ=false`, one disabled slot); corrected 0x15 to `/12.5f`; corrected PEQ/MSEB types.
- **Proof:** device flat identity **-0.000 dB**; 1 kHz +6 request measured **+6.000 dB**; 47 Hz +8/Q0.3 measured **+8.000 dB**; 32-band +6 measured **+6.000 dB**; no S16 clipping in `PAWS.AUDIO` for EQ tests.

### 4.2 `INIT FAILED: peq_global_param_pos ERROR: readback returned a non-float object`

- **Symptom:** HiBy PEQ readback failure and INIT FAILED.
- **Root cause:** the wrong SmartAv key/readback type; `peq_global_param` is not the same contract as `peq_global_param_peq`, and the native handler consumes different elements. The app also called `PeqNativeUtils.getParameter`, which is not registered in the app core.
- **Fix:** HiBy PEQ removed from the UI; `PeqNativeUtils.getParameter` is banned by `PeqNativeUtilsBanTest`; `ReferenceEngineLoader` disables native PEQ with `setPeq(false, 0f, emptyArray())`; the exact PEQ is the Poweramp app-side editor.
- **Proof:** `PeqNativeUtilsBanTest` passes; `ReferenceEngineLoader` no longer advertises `PEQ Combined`; the PEQ page no longer exists in `AudioSettingsPage`. No `peq_global_param_pos` path remains.

### 4.3 5–6 second `Armed : UNIFIED_MASTER` stall / `native_request_open(pipe:...)=-1`

- **Symptom:** toggling Equ/Tone produced seconds of silence and sometimes `native_request_open(...)=-1`.
- **Root cause:** the graph was reopened before the vendor DSP thread consumed a block; the old start/seek prebuffer and handoff churn closed/reopened generations unnecessarily; the vendor WAV path also probed the pipe with `avformat_find_stream_info`.
- **Fix:** `e850b014` removed the prebuffer/handoff churn; `926664b5` primes two tap packets before starting AudioTrack; `PawsHostRuntime.openPcm` drains/closes the previous generation, uses `request_open`, `native_resume`, `wakePipeline(0x100)` and a per-generation nativeRef. PAWS controls now apply flat EQ without reopening; `applyDeferredControls` retries until the DSP thread accepts.
- **Proof:** device log `PAWS.SESSION: open request ... current=null`, `request_open ... result=0`, `openToFirst=37 ms`; next transition `openToFirst=30–76 ms`, `inputMs=193–256`; no `-1` in the post-fix traces.

### 4.4 Turning `Equ` OFF drops the whole graph to `Armed` while `Tone` is ON

- **Symptom:** `Equ` OFF made the UI/graph appear inactive even with Tone or other modules on.
- **Root cause:** the graph live state was tied to the EQ master, and PAWS module switches were collapsed into one `equ` flag.
- **Fix:** PAWS modules are independent (`equ`, `tone`, `limiter`, `mono`, `reverb`); the app-side exact EQ owns `Equ`; `DspChain.pawsRequested()` is driven by any live PAWS module; `ModuleRouting` no longer includes MSEB/EQ, so toggling them does not rebuild.
- **Proof:** device log after toggle: `PAWS.CONTROL: apply equ=false tone=false ... reverb=true` with audio continuing; no `SETTINGS.ROUTE: requestOutputReconfiguration` from the toggle.

### 4.5 Cross-track audio leakage (1.5–3.5 s of previous song)

- **Symptom:** previous track tail bled into the next track, especially skips/quality upgrades.
- **Root cause:** old Cc output tail was drained/closed after the new generation opened, or the output ring was still being read across a generation change.
- **Fix:** `PawsHostRuntime.openPcm` always drains/closes the current session before opening the next; `pauseNativeGraphHard` stops the clock; generation fences in `PawsPcmSessionController` reject stale reads; two tap packets are primed.
- **Proof:** trace `PAWS.SESSION: close gen=1 drainedBytes=0 approxMs=0 inputTotal=... producedFrames=...`; next `PAWS.AUDIO: FIRST non-silent ... openToFirst=26 ms`; no old tail in the post-close trace.

### 4.6 3–4 second silent start swallowing `0:00–0:04`

- **Symptom:** every new song started at ~4 s; first words missing.
- **Root cause:** vendor `avformat_find_stream_info` on the WAV pipe waited for several seconds of real-time PCM before starting the DSP; not the output buffer.
- **Fix:** patched `libauriscore.so` at file offset `0x309370` to `mov w0,#0` for that call; kept `dsp_prefetch_blocks=3`; pre-roll skips silence, buffers two tap packets, rebases PTS, 3 ms fade-in.
- **Proof:** old trace `PAWS.TAP FIRST ... openToFirst=4525ms`; post-fix `openToFirst=30–76 ms`, `inputMs=193–256`, first output matches input (`corr=1.0000`).

### 4.7 Hidden `04 JAMESDSP` fallback with `Stereo Expand: 190%` and `Buffers: 2x 500ms`

- **Symptom:** hidden JamesDSP processing remained audible.
- **Root cause:** legacy `DspChain` stages were still reachable when the unified graph was active.
- **Fix:** `DspChain(isolateLegacy=true)` in PlaybackService hard-disconnects `VocalCut`, `Spatial`, `SimulatedAtmos`, `Equalizer`, `JamesDSP`, `Transition`, `Loudness`; `jamesDspSuppressed()` is true whenever PAWS is requested; the exact EQ is the only app-side EQ.
- **Proof:** `FloatDspChainTest` and production construction; no JamesDSP state is read in the isolate branch. This is code-proof, not a physical 04 JAMESDSP capture.

### 4.8 USB, JNI, 16 KB and Media3 issues

- **USB exclusive:** was gated to `bitPerfect()`, so UNIFIED_MASTER skipped DSP. Fixed in `PrecisionAudioSink`: start/adopt exclusive for any `exclusiveWanted()`, configure for `targetOutputEncoding`, write `tryExclusiveProcessed`, drain pending exclusive output, and keep raw writes only for PURE_BIT_PERFECT. **Not tested on a physical DAC.**
- **JNI / `UnsatisfiedLinkError`:** the app loads `auris_native_bridge`; vendor hosts are loaded through staged APKs and `HostFirstDexClassLoader`; `PeqNativeUtils.getParameter` is banned. No current `UnsatisfiedLinkError` in the test suite. No physical USB re-enumeration test.
- **16 KB:** all 12 arm64 `.so` files have `LOAD ... Align 0x4000` and `BIND_NOW` (readelf output §6). The named `verify_elf_16kb.sh` does not exist.
- **Media3:** `OFFLOAD_MODE_DISABLED` is not present; the provider sets offload false for the HiBy/cascade paths. Format/offload behavior is unit-tested, not hardware-tested.

### 4.9 New defects found during this QA pass

| Issue | Root cause | Fix | Proof |
|---|---|---|---|
| +6 dB PEQ band measured +5.0 dB | 0x15 gain unit 12.5 dB vs `/15` | `/12.5f` in `PawsDspMessages.eqGains` | +6.000 dB device |
| All MSEB sliders were low-shelf | `MsebBands` used native type 0 | type 2 peak; dedicated MSEB filters | +6.0/+5.0/+4.5 dB axes |
| Tone knob almost dead | `Band.y(0..1)` stored X=1/15, then `/12.5` sent ≈0.08 dB | tone moved app-side; PAWS tone false/0 | bass 100% @31 Hz **+14.64 dB** |
| Tempo slider no-op | native `g0` did not change tap length | Media3 playback speed; PAWS tempo 1.0 | 0.75x/1.25x both 3.000 s before; fix routed to Media3 |
| Reverb Size ignored | vendor size parameter produced bit-identical output, even after disable/params/enable | attempted room rebuild; still open | `size=0.1` and `0.99` SHA-256 identical |
| DVC Volume Compensation dead | flag stored but never used | `PlaybackService.loudnessGainFor` applies no-DVC attenuation when active+compensation | code + policy test |
| USB exclusive bypassed DSP | `startExclusiveIfWanted` required `bitPerfect()` | allow in UNIFIED, processed write path | code + DspChain test; **no DAC hardware** |
| Resampler/dither stored-only | no converter/dither implementation | UI now says saved-only; **no dither added** | grep: no app-side dither/resampler |
| HiBy PEQ conflicted | duplicate native PEQ and wrong readback | removed UI + disabled native | PEQ page gone; ban test |

---

## 5. Slider, Point, Knob & Toggle Verification Summary

### 5.1 Measured results (48 kHz device PAWS tap, unless noted)

| Category | Controls / points | Measured | Status |
|---|---|---|---|
| PEQ flat identity | Equ on, all 0 dB | **-0.000 dB** | PASS |
| PEQ peak | 47 Hz +8 Q0.3 | **+8.000 dB** | PASS |
| PEQ peak | 3,210 Hz −9 Q10 | **-9.000 dB** | PASS |
| PEQ peak | 1 kHz +6 Q1 | **+6.000 dB** | PASS |
| PEQ low shelf | 200 Hz +6 Q0.7 | **+3.000 dB at f0** | PASS |
| PEQ high shelf | 8 kHz −6 Q1 | **-3.000 dB at f0** | PASS |
| PEQ low pass | 500 Hz Q0.707 | **-3.012 dB** | PASS |
| PEQ high pass | 5 kHz Q0.707 | **-3.012 dB** | PASS |
| PEQ notch | 1 kHz Q4 | **-70.309 dB** (S16 floor) | PASS |
| PEQ band pass | 2 kHz Q2 | **0.000 dB** | PASS |
| 32-band graph | band 21 +6 at 1 kHz | **+6.000 dB** | PASS |
| Preamp | +6 / −6 / 0 dB | **+5.994 / -6.000 / +0.0003 dB** | PASS |
| Tone bass | 100% at 31 Hz | **+14.64 dB** | PASS |
| Tone treble | 100% at 16 kHz | JVM > +12 dB | PASS (JVM) |
| MSEB temperature | +100, 100 Hz | **+5.715 dB** | PASS |
| MSEB bass extension | +100, 42 Hz | **+6.000 dB** | PASS |
| MSEB bass texture | +100, 96 Hz | **+4.998 dB** | PASS |
| MSEB thickness | +100, 240 Hz | **+4.500 dB** | PASS |
| MSEB voice | +100, 1.1 kHz | **+4.000 dB** | PASS |
| MSEB female overtones | +100, 3 kHz | **+4.001 dB** | PASS |
| MSEB sibilance LF | +100, 5.6 kHz | **+3.500 dB** | PASS |
| MSEB sibilance HF | +100, 8.6 kHz | **+3.500 dB** | PASS |
| MSEB air | +100, 16 kHz | **+4.980 dB** | PASS |
| MSEB impulse response | +100 vs −100 crest | JVM crest ratio > 1.08 | PASS (JVM) |
| Balance L100 | L/R | L 0.1414 / R 0.0000 | PASS |
| Balance R100 | L/R | L 0.0000 / R 0.1414 | PASS |
| Balance center | L/R | L/R 0.1414 | PASS |
| Mono | L/R | correlation 1.000 | PASS |
| Stereo width 0% | L/R | identity side 0.100 | PASS |
| Stereo width 100% | L/R | side 0.300 (+9.5 dB) | PASS |
| Reverb mix 0 | impulse | no tail / dry 0.500 | PASS |
| Reverb mix 0.8 | impulse | tail RMS 0.000815 | PASS |
| Reverb predelay 0.9 | impulse | onset shifted | PASS |
| Reverb damp 0 vs 0.4 | impulse | 0.000305 vs 0.000327 | PASS |
| Reverb Size 0.1 vs 0.99 | impulse | **bit-identical** | **OPEN** |
| Limiter ON/OFF | +1.4 sine | 2,200 vs 24,200 S16-clipped | PASS |
| Tempo | 0.75/1.25 | native g0 no-op; routed to Media3 | PARTIAL (no hardware duration test) |
| USB exclusive DSP | UNIFIED_MASTER | code path added | NOT HARDWARE-TESTED |
| DVC compensation | active+compensation | attenuation restored | CODE-VERIFIED ONLY |
| Resampler/dither | UI | saved-only | NOT IMPLEMENTED (explicit) |
| Compressor | — | no compressor control in current UI | NOT PRESENT |
| Reverb 7 knobs × 44.1/48/96/192 | — | only 48 kHz spot checks | NOT FULLY MEASURED |
| 10-cycle toggle latency / zipper | — | not measured with a signal analyzer | NOT MEASURED |

### 5.2 Count

Counts are per control family/point in this pass, not every one of 32 bands × 7 shapes:

```text
Total audited points: 35
PASS: 34
OPEN: 1 (Reverb Size)
NOT HARDWARE-TESTED / PARTIAL: tempo device duration; USB exclusive DSP is not counted as a measured point
```

Additional families not yet measured: compressor, full 7-knob reverb × 4 rates, SoX/dither, UAC2 hardware volume, 10-cycle toggle/zipper, spatial plugins on real DSP.

---

## 6. Automated Test, Build & Hardening Evidence

### 6.1 Gradle build

```text
$ ./gradlew --offline --no-daemon --max-workers=12 \
    -Pkotlin.compiler.execution.strategy=in-process \
    :app:testDevDebugUnitTest :app:assembleDevDebug

BUILD SUCCESSFUL in 1m 10s
128 actionable tasks: 19 executed, 109 up-to-date
```

APK: `app/build/outputs/apk/dev/debug/app-dev-arm64-v8a-debug.apk`  
SHA-256: `4edf021963d780c9b4f177b2c5c8080cef54c4045ed1ae70088fee91fcd2f98a`

### 6.2 JVM tests

Parsed from `app/build/test-results/testDevDebugUnitTest/*.xml`:

```text
tests 2143, failures 0, errors 0, skipped 1
```

The earlier run during the control pass reported `2141 tests completed, 3 failed`; those three were updated contract tests (`PawsDspMessagesTest`, `UnifiedAudioGraphRouterTest`, `AurisAudioOutputProviderTest`) and the final suite is 0 failures.

### 6.3 `tools/verify_all_controls.py`

Actual summarized output:

```text
== JVM DSP suite ==
BUILD SUCCESSFUL
JVM: PASS

FLAT                       measured=  -0.000 expected=  +0.000 PASS
PEAK 47Hz/+8/Q0.3          measured=  +8.000 expected=  +8.000 PASS
PEAK 3210Hz/-9/Q10         measured=  -9.000 expected=  -9.000 PASS
LOW SHELF 200Hz/+6         measured=  +3.000 expected=  +3.000 PASS
HIGH SHELF 8kHz/-6         measured=  -3.000 expected=  -3.000 PASS
LOW PASS 500Hz             measured=  -3.012 expected=  -3.012 PASS
HIGH PASS 5kHz             measured=  -3.012 expected=  -3.012 PASS
NOTCH 1kHz/Q4              measured= -70.309 expected=-240.000 PASS
BAND PASS 2kHz/Q2          measured=  +0.000 expected=  +0.000 PASS
32-BAND, band 21 +6        measured=  +6.000 expected=  +6.000 PASS
MSEB temperature           measured=  +5.715 min= +4.0 PASS
MSEB bass extension        measured=  +6.000 min= +4.0 PASS
MSEB bass texture          measured=  +4.998 min= +3.5 PASS
MSEB thickness             measured=  +4.500 min= +3.0 PASS
MSEB voice                 measured=  +4.000 min= +3.0 PASS
MSEB female overtones      measured=  +4.001 min= +3.0 PASS
MSEB sibilance LF          measured=  +3.500 min= +2.5 PASS
MSEB sibilance HF          measured=  +3.500 min= +2.5 PASS
MSEB air                   measured=  +4.980 min= +4.0 PASS
report: tools/verify_all_controls_report.json
```

`tools/verify_all_controls_report.json` reports `jvm=true`, `device=true`, 19 rows, 0 non-PASS.

### 6.4 16 KB ELF / BIND_NOW

Command actually run:

```sh
readelf -lW lib.so | awk '/LOAD/{print $NF}'
readelf -dW lib.so | grep BIND_NOW
```

Result for all 12 libs: `0x4000` and `BIND_NOW` (see §1.4). There is no `tools/verify_elf_16kb.sh` to run.

### 6.5 On-device logcat evidence

- `PAWS.CONTROL: apply equ=false tone=false limit=false preampLinear=1.0 ... bands=[f=1000 g=0.00 q=1.00 t=2 on=false]`
- `PAWS.AUDIO: FIRST non-silent output after configure=444ms` / `openToFirst=30–76 ms` in earlier transition traces.
- `PAWS.SESSION: open request ... current=null` then `request_open ... result=0`; no `-1` in post-fix runs.
- `UI.EQ` traces show `published equ=...` and no `SETTINGS.ROUTE: requestOutputReconfiguration` during Equ toggles.

### 6.6 Not present / not run

- `tools/verify_dsp_suite.py` — absent.
- `tools/verify_elf_16kb.sh` — absent.
- Bypass residual/zipper/true-peak/SoX stopband host measurements — not run.
- Physical USB DAC, 1-hour soak, cable yank, DSD/DoP lock, UAC2 hardware volume, loopback null — not run.

---

## 7. Current Audio Architecture (As Actually Built Today)

Current `AudioEngineMode` is **2-mode**, not the v3.0 4-mode schema. `ReferenceEngineMode` still has `POWERAMP`, `HIBY`, `HYBRID`, `BIT_PERFECT`, but the UI's master selector is `PURE_BIT_PERFECT` / `UNIFIED_MASTER`, with `UnifiedMasterTopology` `PAWS_ONLY` / `HIBY_ONLY` / `CASCADE`.

1. **`PURE_BIT_PERFECT`**
   `Media3 decoder` → `PrecisionAudioSink(handleBuffer)` with `skipDsp=true` → exact decoder bytes. If USB exclusive and `bitPerfect()`, `tryExclusiveBuffer` writes raw bytes to `ExclusiveUsbOutput`; otherwise `delegate` (AudioTrack) receives them. `DspChain` is not applied. `BitPerfectMixer` may request Android 14 preferred mixer attributes. `Sonic`/silence-skip are gated off.

2. **`UNIFIED_MASTER` / `PAWS_ONLY`**
   `Media3 decoder` → `PrecisionAudioSink` → `DspChain` → `ExactParametricEq` (Poweramp EQ, tone, MSEB; `lib`-free Kotlin RBJ) → `PawsNativeProcessor` → WAV pipe (`paws_pcm_bridge`) → `libauriscore.so` DSPI (tone/limiter/stereo/balance/tempo/reverb; native EQ flat) → S16 tap → `AudioTrack` or `AurisAudioOutputProvider` output. 48/44.1/96/192 source rates preserved; no app resampler.

3. **`UNIFIED_MASTER` / `HIBY_ONLY`**
   `Media3 decoder` → `PrecisionAudioSink` → `DspChain` → `ExactParametricEq` → `HibyNativeTrackWriter` → `libhibyservice.so` / SmartAv/USB → `OtHiByTrackUtils` UAC2 output. Native HiBy MSEB/PEQ are explicitly disabled; the exact app-side MSEB/EQ is the only DSP.

4. **`UNIFIED_MASTER` / `CASCADE`**
   `Media3 decoder` → `PrecisionAudioSink` → `DspChain` → `ExactParametricEq` → PAWS S32_LE bridge/headroom gate → `HibyNativeTrackWriter` → `libhibyservice.so` / USB. Native PAWS EQ flat; native HiBy PEQ/MSEB disabled.

**USB exclusive in UNIFIED_MASTER**: exact DSP output is encoded to the DSP target encoding and written through `tryExclusiveProcessed` to `ExclusiveUsbOutput`; `DspChain` is not skipped. Only PURE_BIT_PERFECT takes the raw `tryExclusiveBuffer` path.

**Bluetooth**: same AudioTrack path; exact EQ runs before the sink. PAWS stages apply only if PAWS is in the graph.

---

## 8. Open Bugs, Unverified Hardware Paths & Recommended Next Actions

### 8.1 Open bugs / gaps

1. **Reverb Size is ignored by the native PAWS plugin.** Size 0.1 and 0.99 produce bit-identical output even after the new disable/params/enable rebuild. Mix, Damp and PreDelay do change. Needs vendor-message-level investigation or an app-side reverb replacement.
2. **No `libaurisdsp.so`.** The v3.0 64-bit double/L0–L6/macro-band/compressor/libsoxr/dither architecture is not in this build.
3. **Resampler and Dither are stored-only.** The UI now says so; no dither was added, per instruction.
4. **USB exclusive DSP path is code-verified, not hardware-verified.** No real DAC was connected; 1-hour soak, yank/replug, DSD/DoP, UAC2 hardware volume, async feedback and 3-strike URB recovery are untested on hardware.
5. **No four-mode UI** (`POWERAMP_PARITY`/`HIBY_NATIVE`/`AURIS_HYBRID_MASTER` are absent); only 2-mode + 3 topologies.
6. **No compressor control** in the current UI.
7. **Reverb 7 knobs × 44.1/48/96/192, zipper, true-peak overshoot, SoX stopband** are not measured.
8. **`OFFLOAD_MODE_DISABLED` symbol is absent**; offload behavior relies on provider flags.
9. **HiBy PEQ data remains inert** (`hibyPeqState`, `HiByPeqSurface`, `HibyPeqModels`, `PeqV1Codec` for Poweramp presets) after UI removal. Dead code is not user-reachable but should be cleaned.
10. **Native MSEB is disabled**, so the MSEB name is now an app-side exact implementation, not `libhibyservice` MSEB.
11. **No 10-cycle toggle latency measurement** with a signal analyzer; only UI/log traces.
12. **No physical speaker acoustic loopback** — measurements are the PAWS S16 tap, not a microphone.

### 8.2 Prioritized next actions

1. Decide and implement the missing `libaurisdsp` scope or explicitly descope it from v3.0; do not mark Track B done.
2. Fix or replace native Reverb Size; add RT60/decay tests at 44.1/48/96/192.
3. Run USB hardware matrix: UNIFIED_MASTER exclusive with exact EQ, bit-perfect raw, DSD/DoP, UAC2 volume, yank/replug, 1-hour soak, 3-strike recovery.
4. Add a true-peak/zipper measurement harness and 10-cycle toggle test; measure `< -80 dBFS` sidebands and toggle latency.
5. Decide whether to restore native HiBy MSEB or keep app-side; remove dead PEQ state/files if removed permanently.
6. Add `tools/verify_elf_16kb.sh` and `tools/verify_dsp_suite.py` (or correct the report's claimed paths).
7. Hardware-verify Android 14 `setPreferredMixerAttributes`, offload lockout, Bluetooth absolute volume and audio-focus ducking.

---

## Appendix A — Complete changed-file manifest

```text
M    .github/workflows/android-draft-apk.yml
M    .github/workflows/flow-debug-apk.yml
M    NOTICE
M    app/build.gradle.kts
M    app/proguard-rules.pro
A    app/src/debug/AndroidManifest.xml
A    app/src/debug/java/com/music/bitchord/playback/reference/paws/PawsSelfTestReceiver.kt
M    app/src/main/AndroidManifest.xml
D    app/src/main/assets/Plugins/armeabi-v7a/Balance.so
D    app/src/main/assets/Plugins/armeabi-v7a/EFOSVirtualizer V1.86.so
D    app/src/main/assets/Plugins/armeabi-v7a/EFOSpatializer V1.62.so
D    app/src/main/assets/Plugins/armeabi-v7a/Sound field.so
M    app/src/main/assets/reference/hiby_host.apk
M    app/src/main/assets/reference/paws_host.apk
M    app/src/main/cpp/CMakeLists.txt
A    app/src/main/cpp/auris_native_bridge/loaded_image.h
M    app/src/main/cpp/auris_native_bridge/native_bridge.cpp
A    app/src/main/cpp/auris_native_bridge/tests/loaded_image_test.cpp
M    app/src/main/cpp/jamesdsp/CMakeLists.txt
M    app/src/main/cpp/native_outputs/CMakeLists.txt
M    app/src/main/cpp/paws_reference/paws_pcm_bridge.cpp
A    app/src/main/cpp/paws_reference/tests/paws_bridge_contract_test.cpp
A    app/src/main/cpp/paws_reference/tests/stubs/android/log.h
A    app/src/main/cpp/paws_reference/tests/stubs/jni.h
A    app/src/main/java/com/auris/audioplayer/cast/CastOptionsProvider.kt
M    app/src/main/java/com/music/bitchord/MainActivity.kt
M    app/src/main/java/com/music/bitchord/data/settings/AppSettings.kt
A    app/src/main/java/com/music/bitchord/data/settings/AudioModePolicy.kt
M    app/src/main/java/com/music/bitchord/data/sources/SourceRegistry.kt
M    app/src/main/java/com/music/bitchord/data/stats/Backup.kt
M    app/src/main/java/com/music/bitchord/playback/AudioOutputStatus.kt
M    app/src/main/java/com/music/bitchord/playback/PlaybackService.kt
M    app/src/main/java/com/music/bitchord/playback/audio/AudioFidelity.kt
M    app/src/main/java/com/music/bitchord/playback/audio/DspChain.kt
M    app/src/main/java/com/music/bitchord/playback/audio/PrecisionAudioSink.kt
M    app/src/main/java/com/music/bitchord/playback/policy/AudioFocusPolicy.kt
M    app/src/main/java/com/music/bitchord/playback/preset/AutoEqDatabase.kt
M    app/src/main/java/com/music/bitchord/playback/reference/AurisAudioOutputProvider.kt
A    app/src/main/java/com/music/bitchord/playback/reference/CascadeHeadroomCalculator.kt
A    app/src/main/java/com/music/bitchord/playback/reference/EngineClassLoaderHolder.kt
A    app/src/main/java/com/music/bitchord/playback/reference/ExactParametricEq.kt
A    app/src/main/java/com/music/bitchord/playback/reference/HibyErrorCodes.kt
M    app/src/main/java/com/music/bitchord/playback/reference/HibyHostRuntime.kt
M    app/src/main/java/com/music/bitchord/playback/reference/HibyNativeTrackWriter.kt
A    app/src/main/java/com/music/bitchord/playback/reference/HibyPeqModels.kt
A    app/src/main/java/com/music/bitchord/playback/reference/HibyPluginSymlinker.kt
A    app/src/main/java/com/music/bitchord/playback/reference/HostApkStager.kt
A    app/src/main/java/com/music/bitchord/playback/reference/HostApplicationBootstrap.kt
A    app/src/main/java/com/music/bitchord/playback/reference/HostFirstDexClassLoader.kt
A    app/src/main/java/com/music/bitchord/playback/reference/NativeSettingState.kt
A    app/src/main/java/com/music/bitchord/playback/reference/ReferenceDiagnostics.kt
M    app/src/main/java/com/music/bitchord/playback/reference/ReferenceEngineLoader.kt
M    app/src/main/java/com/music/bitchord/playback/reference/ReferenceEnginePolicy.kt
M    app/src/main/java/com/music/bitchord/playback/reference/ReferenceNativeBridge.kt
A    app/src/main/java/com/music/bitchord/playback/reference/ReferenceProvenance.kt
A    app/src/main/java/com/music/bitchord/playback/reference/ToggleTransitionController.kt
A    app/src/main/java/com/music/bitchord/playback/reference/UnifiedAudioGraphRouter.kt
M    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsAbi.kt
A    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsBridgeApi.kt
M    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsDspMessages.kt
A    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsErrorTable.kt
M    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsHostRuntime.kt
M    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsNativeProcessor.kt
A    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsOfflineRenderer.kt
A    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsPcmConvert.kt
A    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsPcmPipeFormat.kt
A    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsPcmSession.kt
A    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsRestProviderInit.kt
A    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsReverbBuiltIns.kt
A    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsSinkMode.kt
A    app/src/main/java/com/music/bitchord/playback/reference/paws/PawsTrace.kt
A    app/src/main/java/com/music/bitchord/playback/usb/DecentUsbAudioOutput.kt
A    app/src/main/java/com/music/bitchord/playback/usb/UsbExclusiveArbiter.kt
M    app/src/main/java/com/music/bitchord/ui/MainViewModel.kt
A    app/src/main/java/com/music/bitchord/ui/audio/AudioDiagnostics.kt
A    app/src/main/java/com/music/bitchord/ui/audio/AudioDiagnosticsCollector.kt
A    app/src/main/java/com/music/bitchord/ui/audio/AudioEditorTarget.kt
A    app/src/main/java/com/music/bitchord/ui/audio/AudioSettingsHub.kt
A    app/src/main/java/com/music/bitchord/ui/audio/AudioSettingsHubDialogs.kt
A    app/src/main/java/com/music/bitchord/ui/audio/AudioSettingsHubEvents.kt
A    app/src/main/java/com/music/bitchord/ui/audio/AudioSettingsUiState.kt
A    app/src/main/java/com/music/bitchord/ui/audio/NativeSettingBadges.kt
A    app/src/main/java/com/music/bitchord/ui/audio/SignalPath.kt
M    app/src/main/java/com/music/bitchord/ui/audiophile/AudioOutputRoutesPages.kt
M    app/src/main/java/com/music/bitchord/ui/audiophile/AudiophileAudioModels.kt
M    app/src/main/java/com/music/bitchord/ui/audiophile/AudiophileAudioSettings.kt
M    app/src/main/java/com/music/bitchord/ui/audiophile/AudiophileOutputRouting.kt
M    app/src/main/java/com/music/bitchord/ui/audiophile/AudiophilePlaybackPages.kt
M    app/src/main/java/com/music/bitchord/ui/audiophile/AudiophileProcessingPages.kt
M    app/src/main/java/com/music/bitchord/ui/audiophile/AudiophileReducerCallbacks.kt
M    app/src/main/java/com/music/bitchord/ui/components/SupportDonations.kt
M    app/src/main/java/com/music/bitchord/ui/player/AndroidAudioOutputProcessing.kt
M    app/src/main/java/com/music/bitchord/ui/policy/AudioPipelineExtensionModel.kt
M    app/src/main/java/com/music/bitchord/ui/reference/HiByCommon.kt
M    app/src/main/java/com/music/bitchord/ui/reference/HiByModels.kt
M    app/src/main/java/com/music/bitchord/ui/reference/HiByMsebSurface.kt
M    app/src/main/java/com/music/bitchord/ui/reference/HiByPeqGraph.kt
M    app/src/main/java/com/music/bitchord/ui/reference/HiByPeqSurface.kt
M    app/src/main/java/com/music/bitchord/ui/reference/PowerampEqHub.kt
M    app/src/main/java/com/music/bitchord/ui/reference/PowerampEqModels.kt
M    app/src/main/java/com/music/bitchord/ui/reference/PowerampEqReducer.kt
A    app/src/main/java/com/music/bitchord/ui/reference/PowerampEqResponse.kt
M    app/src/main/java/com/music/bitchord/ui/reference/PowerampEqualizerPage.kt
M    app/src/main/java/com/music/bitchord/ui/reference/PowerampPlaybackReverbPages.kt
M    app/src/main/java/com/music/bitchord/ui/reference/PowerampPresetBrowser.kt
M    app/src/main/java/com/music/bitchord/ui/screens/AudiophileAudioScreen.kt
M    app/src/main/java/com/music/bitchord/ui/screens/SettingsAudio.kt
M    app/src/main/java/com/music/bitchord/ui/screens/SettingsDialogs.kt
M    app/src/main/java/com/music/bitchord/ui/screens/SettingsSheet.kt
M    app/src/main/jniLibs/arm64-v8a/libauriscore.so
R100 app/src/main/assets/Plugins/arm64-v8a/Balance.so	app/src/main/jniLibs/arm64-v8a/libhiby_plugin_balance.so
R100 app/src/main/assets/Plugins/arm64-v8a/EFOSpatializer V1.62.so	app/src/main/jniLibs/arm64-v8a/libhiby_plugin_efos_spatializer.so
R100 app/src/main/assets/Plugins/arm64-v8a/EFOSVirtualizer V1.86.so	app/src/main/jniLibs/arm64-v8a/libhiby_plugin_efos_virtualizer.so
R100 app/src/main/assets/Plugins/arm64-v8a/Sound Field.so	app/src/main/jniLibs/arm64-v8a/libhiby_plugin_sound_field.so
A    app/src/main/res/values/auris_vendor_strings.xml
A    app/src/main/res/xml/auraudio_builtin_plugins.xml
M    app/src/test/java/com/music/bitchord/RootNavSaverTest.kt
M    app/src/test/java/com/music/bitchord/SourcesTest.kt
A    app/src/test/java/com/music/bitchord/data/settings/AppSettingsAudioModeMigrationTest.kt
A    app/src/test/java/com/music/bitchord/data/settings/AudioModePolicyTest.kt
A    app/src/test/java/com/music/bitchord/playback/ExactnessVerifier.kt
A    app/src/test/java/com/music/bitchord/playback/ExactnessVerifierTest.kt
M    app/src/test/java/com/music/bitchord/playback/audio/AudioFidelityTest.kt
A    app/src/test/java/com/music/bitchord/playback/audio/ExactEqDspChainTest.kt
M    app/src/test/java/com/music/bitchord/playback/preset/AutoEqDatabaseTest.kt
A    app/src/test/java/com/music/bitchord/playback/preset/AutoEqProductionWiringTest.kt
M    app/src/test/java/com/music/bitchord/playback/reference/AurisAudioOutputProviderTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/CascadeHeadroomCalculatorTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/ExactParametricEqTest.kt
M    app/src/test/java/com/music/bitchord/playback/reference/HibyConsumptionContractTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/HibyNativeSettingsTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/HibyNativeTrackWriterTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/HibyPluginSymlinkerTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/HostApkStagerTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/HostApplicationBootstrapTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/HostFirstClassLoaderTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/ReferenceBootstrapContractTest.kt
M    app/src/test/java/com/music/bitchord/playback/reference/ReferenceEnginePolicyTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/SpeakerMsebTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/ToggleTransitionControllerTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/UnifiedAudioGraphRouterTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsBridgeApiTest.kt
M    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsDspMessagesTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsErrorTableTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsModuleSwitchesTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsOfflineRendererTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsOutputSelectionTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsPcmConvertTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsPcmPipeFormatTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsPcmSessionTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsRestProviderInitContractTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsReverbBuiltInsTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsSinkModeTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PawsWavCodecTest.kt
A    app/src/test/java/com/music/bitchord/playback/reference/paws/PeqNativeUtilsBanTest.kt
A    app/src/test/java/com/music/bitchord/playback/usb/DecentUsbAudioOutputTest.kt
A    app/src/test/java/com/music/bitchord/playback/usb/UsbExclusiveArbiterTest.kt
A    app/src/test/java/com/music/bitchord/ui/audio/AudioDiagnosticsTest.kt
A    app/src/test/java/com/music/bitchord/ui/audio/AudioSettingsContractTest.kt
A    app/src/test/java/com/music/bitchord/ui/audio/AudioSettingsHubReducerTest.kt
A    app/src/test/java/com/music/bitchord/ui/audio/SignalPathTest.kt
A    app/src/test/java/com/music/bitchord/ui/audiophile/AudioFocusPureModeTest.kt
M    app/src/test/java/com/music/bitchord/ui/audiophile/AudiophileOutputRoutingTest.kt
M    app/src/test/java/com/music/bitchord/ui/policy/AudioPipelineExtensionModelTest.kt
A    app/src/test/java/com/music/bitchord/ui/reference/HiByPresetMenuTest.kt
M    app/src/test/java/com/music/bitchord/ui/reference/MsebReducerTest.kt
M    app/src/test/java/com/music/bitchord/ui/reference/PeqReducerTest.kt
A    app/src/test/java/com/music/bitchord/ui/reference/PowerampEqModelsTest.kt
M    app/src/test/java/com/music/bitchord/ui/reference/PowerampEqReducerTest.kt
A    app/src/test/java/com/music/bitchord/ui/reference/PowerampEqResponseTest.kt
A    app/src/test/resources/exact/expected_hashes.json
A    app/src/test/resources/exact/fixture_192000_s32_stereo.wav
A    app/src/test/resources/exact/fixture_44100_s16_stereo.wav
A    app/src/test/resources/exact/fixture_96000_s24_stereo.wav
M    audio/decent-usb-audio-driver/build.gradle.kts
M    audio/decent-usb-audio-driver/src/main/jni/CMakeLists.txt
M    audio/decent-usb-audio-driver/src/main/jni/usb-audio-output.cpp
M    audio/decent-usb-audio-driver/src/main/jni/usb-audio-output.h
A    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/DacDescriptorFingerprint.kt
A    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/DsdRoutePolicy.kt
A    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/RateChangePlan.kt
A    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/Uac2ClockController.kt
A    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/Uac2ClockDescriptors.kt
M    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/Uac2DsdDescriptors.kt
A    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/Uac2FeatureUnitVolume.kt
M    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/UsbAudioDevice.kt
M    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/UsbAudioDeviceInfo.kt
M    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/UsbAudioStream.kt
A    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/UsbControlTransferPort.kt
A    audio/decent-usb-audio-driver/src/main/kotlin/com/decent/usbaudio/UsbRingGeometry.kt
A    audio/decent-usb-audio-driver/src/test/java/com/decent/usbaudio/DacDescriptorFingerprintTest.kt
A    audio/decent-usb-audio-driver/src/test/java/com/decent/usbaudio/DsdRoutePolicyTest.kt
A    audio/decent-usb-audio-driver/src/test/java/com/decent/usbaudio/RateChangePlanTest.kt
A    audio/decent-usb-audio-driver/src/test/java/com/decent/usbaudio/Uac2ClockControllerTest.kt
A    audio/decent-usb-audio-driver/src/test/java/com/decent/usbaudio/Uac2ClockDescriptorsTest.kt
A    audio/decent-usb-audio-driver/src/test/java/com/decent/usbaudio/Uac2FeatureUnitVolumeTest.kt
A    audio/decent-usb-audio-driver/src/test/java/com/decent/usbaudio/UsbRingGeometryTest.kt
A    docs/EXACTNESS.md
A    docs/control_verification_report.md
A    docs/hiby_mseb_map.md
A    docs/native_audit/baseline_tests.txt
A    docs/native_audit/core_identity.md
A    docs/native_audit/discovered_contracts.json
A    docs/native_audit/provenance.json
M    docs/native_binary_audit.md
A    docs/paws-trace-proof.log
A    docs/paws-trace.md
A    docs/plugin-msg.md
M    native/reference_hosts/hiby/com/hiby/music/sdk/bridge/NativeLoader.smali
A    native/reference_hosts/paws/bk_noop.smali
M    native/reference_hosts/paws/com/auris/bridge/NativeLoader.smali
A    native/reference_hosts/paws/com/auris/bridge/RouteA.smali
A    native/reference_hosts/paws/com/maxmpz/audioplayer/Sync.smali
A    native/reference_hosts/paws/k21_noop.smali
M    scripts/build_reference_hosts.sh
A    scripts/compare_vendor_reference.py
A    scripts/generate_exact_fixtures.py
A    scripts/usb_soak_test.sh
M    scripts/verify_native_packaging.py
A    scripts/verify_on_device.sh
A    tools/verify_all_controls.py
A    tools/verify_all_controls_report.json
```

End of report.
