# PAWS plugin message and ccoutput contracts

Verified against the packaged core:

- `app/src/main/jniLibs/arm64-v8a/libauriscore.so`
- SHA-256 `adb518b7e83e01ee5365be49bb1eb43aa3364d3ee2d0d18af4058127da2469a6`
- ELF image base = `JNI_OnLoad` `dladdr` base. All VAs below are file VAs and
  equal runtime `base + VA`.

## 1. `ccoutput_init` gate

- Function VA: `0x31b210`.
- Prototype: `int ccoutput_init(JNIEnv *env)`.
  - Prologue stores `x0` in `x19`; `ldr x8,[x0]; ldr x8,[x8,#0x30]` is
    `JNIEnv->FindClass`, so `x0` is a `JNIEnv*`, not a data context.
  - Returns `0` on success, `-1` on failure.
- Gate load: `0x31b288..0x31b298`

```text
adrp x8, #0x98f000
ldr  x8, [x8, #0x60]      ; global pointer at 0x98f060
ldrb w8, [x8, #0x355]     ; gate byte
cmp  w8, #3
b.ne 0x31b360             ; skip registration, return 0
```

- Registration call: `0x31b35c` -> `internal_register(desc 0x47a0f8)`.
- `0x98f060` lives in the third `PT_LOAD`: `vaddr 0x477fd8..0x9e9f60`,
  flags `RW` (`p_flags = 6`). It is a runtime heap pointer, not a static
  struct; a disk patch at `0x98f060 + 0x355` is invalid.
- The gate value is produced by the APK signature verifier (`0x2d8a4c`);
  a re-signed build gets a `rand()` buffer (`0x2d91a0`). Writing only byte
  `+0x355 = 3` in the existing writable allocation is the Route A gate.

## 2. `native_route_msg_intarr` size contract

- JNI function VA: `0x2e5f78`.
- Length check:

```text
0x2e5fe0: ldrsw x8, [x23, #0x1c]   ; msg[7] = payload bytes
0x2e5fe4: add   x4, x8, #0x20      ; 32-byte plugin message header
0x2e5fe8: cmp   x4, x21            ; actual array length * 4
0x2e5fec: b.ne  0x2e6054           ; "size missmatch PA_SIZEOF_PLUGIN_MSG"
0x2e6054: log at 0x57b50
```

Therefore every plugin message must satisfy:

```text
byte_total_len == 32 + msg[7]
```

For a full 10-band `0x15` EQ gain message: `msg[7] = 10 * 8 = 80`, total
`112` bytes = `28` int32 values. The 0x15 handler derives the band count
from `payloadBytes / 8`; there is no separate band-count header int.
This is `DspiLayoutMode::CASE_A_DROP_M8`.

### 0x15 message layout (verified by the size check)

| Index | Value | Role |
|---|---|---|
| 0 | plugin id | routing |
| 1..3 | 0 | reserved |
| 4 | `0xF1F2F3F4` | plugin message tag |
| 5 | `0x15` | EQ gain-pair command |
| 6 | 0 | reserved |
| 7 | `bandCount * 8` | payload bytes |
| 8..27 | `(bandIndex, gainFloatBits)` pairs | payload (10 bands) |

The previous builder inserted `bandCount` at index 8 and shifted the payload
to index 9, producing 116 bytes and the device log:

```text
native_route_msg_intarr() size missmatch PA_SIZEOF_PLUGIN_MSG=112 vs byte_total_len=116
```

`PawsDspMessages.eqGains` now emits exactly 28 ints.

## 3. Device evidence

```text
PawsPluginDump: id=8 uniq=com.auris.audioplayer/plugin.dspi ...
Pipeline2: Failed to queue plugin msg ... msg=[8,0,0,0,0xf1f2f3f4,0x15,0,0x50,0xa,...]
pipeline.c: native_route_msg_intarr() size missmatch ... 112 vs 116
```

After the builder fix the message must be 28 ints and the mismatch log must
disappear before any EQ control is enabled.
