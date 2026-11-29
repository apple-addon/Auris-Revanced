# HiBy MSEB exact native map

Source: `hibs_rebranded` revision
`f0b1f469a9e67df072c455f2064c0e4a03dcd5b8`, ARM64
`libhibyservice.so` SHA-256
`dce9a1a682dfc76b682a69eb75226019cbe2d1a827bad038b0a4c8ca81b931fe`.
This is a static contract map. Runtime acceptance still requires native readback
and PCM/output evidence.

## Two control surfaces — do not mix their keys

| Surface | Dimension keys | Setters | Readback |
|---|---|---|---|
| `DspUtil` module API | **Unprefixed**, for example `master_temp` | `SetDspInfoInt(index, key, value)` / `SetDspInfoFloat(index, key, value)` | `GetDspInfoInt` / `GetDspInfoFloat` |
| `SmartAv` attribute API | **Prefixed**, for example `mseb_master_temp` | `native_setIntAttr(prefixedKey, value)` | Corresponding SmartAv getter |

`SmartAv.native_setIntAttr` recognizes and strips the five-byte `mseb_` prefix
before forwarding the dimension name. `DspUtil` instead consumes the native
module descriptor directly. Supplying `mseb_*` names to `DspUtil` is therefore
not justified by the SmartAv array and is a current Auris integration bug.

The native module name used with `DspUtil.OnDspAdd` is exactly `MSEB`. `OnDspAdd`
returns the native module index or `-1`; a setter's `void` return is not proof of
acceptance.

## Ten dimensions in native order

Every dimension is an integer in **−100..+100**, step **1**.

| Index | DspUtil key | SmartAv key | Official dimension | Endpoint labels |
|---:|---|---|---|---|
| 0 | `master_temp` | `mseb_master_temp` | Overall temperature | Cool / Bright ↔ Warm / Dark |
| 1 | `bass0` | `mseb_bass0` | Bass extension | Light ↔ Deep |
| 2 | `bass1` | `mseb_bass1` | Bass texture | Fast ↔ Thumpy |
| 3 | `thickness` | `mseb_thickness` | Note thickness | Crisp ↔ Thick |
| 4 | `vocal` | `mseb_vocal` | Voice | Recessed / Crisp ↔ Forward / Radio Edit |
| 5 | `female` | `mseb_female` | Female overtones | Detoxed ↔ Intoxicating |
| 6 | `male_vocal` | `mseb_male_vocal` | Sibilance LF | Soft ↔ Crisp |
| 7 | `female_vocal` | `mseb_female_vocal` | Sibilance HF | Soft ↔ Crisp |
| 8 | `instruments` | `mseb_instruments` | Impulse response | Slow / Musical ↔ Fast / Hard |
| 9 | `air` | `mseb_air` | Air | Soft ↔ Crisp |

Non-obvious names are intentional: `female` is Female overtones, `male_vocal`
is Sibilance LF, `female_vocal` is Sibilance HF, and `instruments` is Impulse
response. Do not rename these based on their English key substrings.

## Preamp, slide range, and master state

- Preamp is separate from the ten dimensions.
- DspUtil key: `preamp` (no `mseb_` prefix).
- Setter: `SetDspInfoFloat(index, "preamp", value)`.
- Native range: **−45.0..+45.0 dB**, step **0.1 dB**.
- Readback: `GetDspInfoFloat`.

Slide-rod range is UI/preset state, not an eleventh DSP dimension:

| Preference value | UI clamp range | Resource |
|---:|---:|---|
| 0 or 3 | ±100 | `mesb_range_high` |
| 1 | ±20 | `mesb_range_slow` |
| 2 | ±40 | `mesb_range_middle` |

Changing range clamps existing values; it does not rescale them. Consequently a
simple Normal/Excessive-only model would omit the real ±20 and ±40 states.

The exact standalone DspUtil master-enable key was not established by this
audit. `MSEB` module creation is proven, but a master switch must not be wired to
an invented key. It requires a verified enable/readback path or an honest
unavailable state.

## Evidence

- Native MSEB descriptor: `lib/arm64-v8a/libhibyservice.so@0x87450`.
- Prefixed SmartAv array:
  `smali_classes4/com/auraudio/music/tools/PeakingMixerTools.smali:65-126`.
- Same array in the MSEB presenter:
  `smali_classes3/com/auraudio/music/Presenter/MsebSettingActivityPresenter.smali:107-177`.
- UI order: `res/layout/activity_sliding_row.xml:28-127`.
- English labels: `res/values/strings.xml:1824-1857`.
- DspUtil JNI declarations:
  `smali_classes3/com/hiby/music/sdk/util/DspUtil.smali:452-485`.
- Native integer setter: `libhibyservice.so@0x17db88-0x17dc24`.
- Native float setter: `libhibyservice.so@0x17dc50-0x17dd14`.
- SmartAv prefix handling: `libhibyservice.so@0x1687f8-0x168808` and
  `0x168a80-0x168aa8`.
- Range mapping:
  `smali_classes3/com/auraudio/music/Activity/Activity3/MsebSettingActivity.smali:1702-1855`.
- Range clamping:
  `smali_classes3/com/auraudio/music/Presenter/MsebSettingActivityPresenter.smali:5206-5337`.

All paths above are relative to
`/tmp/apks_ref/hibs_rebranded/hibs_rebranded/` unless stated otherwise.
