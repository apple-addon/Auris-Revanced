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

Vendor `qq0.y(IIII)` (0x11171) builds `array = payloadInts + 8` and sets
`msg[7] = payloadInts * 4`. The `0x15` payload is
`[bandCount, (bandIndex, gainFloatBits) * N]`, so `msg[7] = (2N + 1) * 4`
and the total is `32 + msg[7]`. For 10 bands: `msg[7] = 84`, total `116`
bytes = `29` int32 values. Dropping the count int (112 bytes) makes the
DSPI read the first band index as the count and misaligns every pair.

### 0x15 message layout (verified by `float_dspi_handle_msg`)

| Index | Value | Role |
|---|---|---|
| 0 | plugin id | routing |
| 1..3 | 0 | reserved |
| 4 | `0xF1F2F3F4` | plugin message tag |
| 5 | `0x15` | EQ gain-pair command |
| 6 | 0 | reserved |
| 7 | `(2N + 1) * 4` | payload bytes |
| 8 | `bandCount` | pair count |
| 9.. | `(bandIndex, gainFloatBits)` pairs | payload |

`PawsDspMessages.eqGains` emits exactly `9 + 2N` ints and sets
`msg[7] = (2N + 1) * 4`. The native handler reads the count from `msg[8]`
and requires `msg[7] >= 4 + bandCount * 8` where the multiplier is the
signature-blob byte at `[[0x98f060]+0x269]` (must be `1`).

### 0x14 message layout (verified by `float_dspi_handle_msg`)

| Index | Value | Role |
|---|---|---|
| 0 | plugin id | routing |
| 1..3 | 0 | reserved |
| 4 | `0xF1F2F3F4` | plugin message tag |
| 5 | `0x14` | EQ band-structure command |
| 6 | 0 | reserved |
| 7 | `8 + N * 20` | payload bytes |
| 8 | flags | `1` (dsp_border_gain) `| 2` (parametric) |
| 9 | `bandCount` | band records |
| 10.. | 20-byte records | type, Hz, Q, enabled, channels, 0, 0, index |

Native validation: `type < 6` (0..5), Q in `0..12`, frequency in the
supported range, `data_size >= 8 + N * 20`. Type 6 (Band pass in the UI) is
clamped to 5 before serialization; otherwise the whole structure is dropped.
`Band.channels` is 0 (linked/both), not 3.

### Signature-blob DSPI config bytes

`[[0x98f060]+0x...]` is the verifier allocation. Besides the `+0x355 = 3`
gate, the native DSPI reads three bytes from it. A re-signed APK leaves
random certificate bytes there, so the host must force them after
`ccoutput_init`:

| Offset | Required | Effect when wrong |
|---|---|---|
| `+0x256` | `0` | every `0x15` gain message returns `-1` before parsing |
| `+0x269` | `1` | `0x15` size check uses `bandCount * byte` (garbage) |
| `+0x22b` | `1` | filter build multiplies the filter type by garbage |

Device evidence before the fix:

```text
float-dspi-support.c: check_msg_min_data_length msg_id=21 bad data_size=44 min_length<=8924
msg_handler.c: bad handle_msg call for=com.auris.audioplayer/plugin.dspi(8) ret=-1 msg_id=21
```

After forcing `+0x256=0 +0x269=1 +0x22b=1` both `0x14` and `0x15` are
accepted, and `PAWS.AUDIO` output RMS tracks the input with flat bands.

## 3. Device evidence

```text
PawsPluginDump: id=8 uniq=com.auris.audioplayer/plugin.dspi ...
Pipeline2: Failed to queue plugin msg ... msg=[8,0,0,0,0xf1f2f3f4,0x15,0,0x50,0xa,...]
pipeline.c: native_route_msg_intarr() size missmatch ... 112 vs 116
```

After the builder fix the message must be 28 ints and the mismatch log must
disappear before any EQ control is enabled.
