# PAWS core identity verdict

## Inputs

| Item | Auris vendor-original core | Decoded PAWS reference core |
|---|---|---|
| Path | `app/src/main/jniLibs/arm64-v8a/libauriscore.so` | `paws_v2_decoded/lib/arm64-v8a/libpowerampcore.so` |
| Reference revision | `2da3a15fd3bc05c0af7ee30f3371c9a199305afe` | `1159d1e89e1f4ae6ad29ee264948d707d375f19a` |
| SHA-256 | `b48e094d1f2adb371e3d461b62fe75bfc21656a1157c29126ceebaa7ac5d1524` | `0f7b78c47aa315a5f0d4712c849d296e01cd4d599ef811799f84b59638542dc9` |
| Size | 4,664,344 bytes | 4,674,456 bytes |
| ELF | ELF64 little-endian AArch64 | ELF64 little-endian AArch64 |
| SONAME | `libauriscore.so` | `libpowerampcore.so` |
| Defined dynamic function names | 17 | 17 |
| `fmadd d*` instructions | 85 | 130 |
| `fmadd s*` instructions | 941 | 943 |

## Embedded-host compatibility patch

Device tests on API 36 reached JNI_OnLoad through the host `Sync` shim and
application-context bootstrap, but the exact vendor core aborted at
`atexpoutput_init` because its unused `output.at` AudioEffect initialization is
not available in the embedded host process. A one-instruction branch patch only
ignores that initializer's failure; the real decoder, Pipeline2, DSP and
`output.cc` tap are unchanged.

- Vendor original SHA-256: `b48e094d1f2adb371e3d461b62fe75bfc21656a1157c29126ceebaa7ac5d1524`
- Patched runtime SHA-256: `adb518b7e83e01ee5365be49bb1eb43aa3364d3ee2d0d18af4058127da2469a6`
- VA/file offset: `0x21b894`
- Original bytes: `80 00 00 34` (`cbz w0, 0x21b8a4`)
- Patched bytes: `04 00 00 14` (`b 0x21b8a4`)
- `native_get_samples` VA remains `0x31b488`; no section or VA shift.

Both cores declare `DT_BIND_NOW` and `DF_1_NOW`. Their `DT_NEEDED` lists contain the
same system/library roles. No shared object in the Auris package or decoded PAWS
`lib/` tree declares `DT_NEEDED: libpowerampcore.so`.

The defined dynamic function-name sets match exactly: 17 common names, zero
Auris-only names, and zero Poweramp-only names. The broader `readelf --dyn-syms |
grep FUNC` counts (484 and 496) include undefined imports and are not export-set
counts; they must not be used as proof that a second core is required.

The decoded PAWS Java loader calls `System.loadLibrary("powerampcore")` in
`smali/com/maxmpz/app/base/BaseApplication.smali`. That is a load request by the
original application, not an ELF dependency requiring both binaries in Auris.

## Decision

**Rule B applies: ship only `libauriscore.so`.** No ELF dependency or missing
exported function establishes a requirement for `libpowerampcore.so`. Shipping
both would add an unneeded second core and risk duplicate native registration.

Rule A does not apply because the hashes differ. The matching export names also
do not prove that the two binaries have identical DSP behavior or compatible
private virtual addresses. Auris native addresses must be resolved only against
the vendor-original or verified patched runtime SHA-256 recorded above. The
`fmadd d*` count proves that double-precision
instructions exist; it does **not** identify a Pipeline2 FP64 configuration bit.

## ARM64 tap identity

The existing static JNI audit `docs/native_audit/auriscore-jni-arm64.json`
registers:

- class: `com/auris/audioplayer/output/cc/CcPluginService`
- method: `native_get_samples(J[B)I`
- function offset: `0x31b488`
- registration call site: `0x31b280`

The runtime resolver must anchor this offset at `dladdr(JNI_OnLoad).dli_fbase`,
reject every other core hash, and remain disabled on unverified ABIs. Static
registration confirms the offset, not post-DSP routing or audible PCM flow;
those remain device-gated checks.

## Supplementary rebranded PAWS v2 tree

`/root/apks/paws_auris_v2` is useful for `com.auris.*` smali call-site evidence,
but it is not the non-rebranded source and is not binary-identical to Auris. Its
ARM64 `libauriscore.so` SHA-256 is
`2591f8f662ebd19c1184df6b4f678aecdce0165b5427ec63533ec8718c0152d6`.
A separate static audit finds `CcPluginService.native_get_samples(J[B)I` at
`0x31a8f4`, not Auris's `0x31b488`. Its audit also reconstructs 145 registered
methods versus 130 in the packaged Auris core. These differences independently
confirm that offsets and registration tables must never be copied between core
hashes.

The actual non-rebranded `/root/apks/paws_v2_decoded` tree is byte-for-byte
identical (all 11,222 files) to the required shallow clone at revision
`1159d1e89e1f4ae6ad29ee264948d707d375f19a`.
