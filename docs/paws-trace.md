# PAWS trace capture

Every PAWS/UI/routing decision now goes through one tag so a single logcat
capture is enough to reconstruct what happened, in order:

```sh
adb logcat -c
adb logcat -v time \
  -s AurisTrace:I PAWS_PCM:I Pipeline2:E ccoutput.c:V \
     msg_handler.c:E float-dspi-support.c:E DspChain:D \
  > paws-trace.log
```

`AurisTrace` lines are ordered by a process-wide sequence and carry a
monotonic millisecond stamp:

```text
+12345ms #678 PAWS.CONTROL: apply equ=true tone=true ...
```

## Areas

| Area | Emitted by | Contains |
|---|---|---|
| `UI.TAP` | equalizer chips | exact chip and new value |
| `UI.EQ` | `AppSettings.setPowerampEqState` | old→new equ/tone/limit/parametric/preamp, every band, caller stack, mirror decision |
| `SETTINGS.ROUTE` | `PlaybackService.observeSettings` | routing emission, load mode, rebuild decision |
| `SETTINGS.PAWS` | PAWS controls collector | full `PowerampEqState` snapshot and `setControls` result |
| `ROUTE` | `UnifiedAudioGraphRouter` | module topology, load mode, route changes with module booleans |
| `ENGINE` | `ReferenceEngineLoader` | load/reload/ready/bypass and load result |
| `PAWS.INIT` | `PawsHostRuntime.initialize` | device, gate, ccoutput_init, DSPI config bytes, output config, pipeline thread |
| `PAWS.CONTROL` | `PawsHostRuntime` | every control update, full bands, apply duration |
| `PAWS.EQ` | `PawsHostRuntime` | `P.X` vendor array, `0x14`/`0x15` counts, sizes, hex, acceptance |
| `PAWS.SESSION` | both session owners | open/close generation, owner, drain bytes, state |
| `PAWS.INPUT` | host + processor | first write, bytes/s, ring stalls |
| `PAWS.TAP` | host + processor | first packet, packet cadence, empty reads/silence |
| `PAWS.AUDIO` | `PawsNativeProcessor` | per-second in/out peak + RMS, clip samples, silent blocks, pending bytes |
| `PAWS.NATIVE` | host + JNI | request_open, resume, post_cmd, pause_hard, generation lifecycle |
| `HIBY` | HiBy collector | state, apply/skip decision, readback failures |

## Verified timelines

Flat EQ, 48 kHz stereo, output.cc, 1800 ms vendor buffer:

```text
PAWS.SESSION: opened generation=1
PAWS.INPUT:   FIRST write gen=1 ... openToFirst=93ms
PAWS.AUDIO:   ... outPeak=0 outRms=0 ...      # 4-5 s of silence
PAWS.TAP:     FIRST packet ... openToFirst=4525ms
PAWS.AUDIO:   FIRST non-silent ... 4539ms
```

The old 4-5 s was not the output buffer. It was the vendor WAV path calling
`avformat_find_stream_info` on the PCM pipe; with a real-time pipe that probe
waited for several seconds of stream before letting the DSP start. The packaged
runtime now replaces that call at `0x309370` with `mov w0,#0` (the pipe always
carries a complete WAV header), and the stock vendor dex writes
`dsp_prefetch_blocks=3`. The result on device:

```text
# cold start
PAWS.INPUT:   FIRST write gen=1 ... openToFirst=499ms
PAWS.TAP:     FIRST packet gen=1 ... openToFirst=671ms inputMs=120

# track change / seek
PAWS.INPUT:   FIRST write gen=5 ... openToFirst=12ms
PAWS.TAP:     FIRST packet gen=5 ... openToFirst=71ms inputMs=113

# seek back / fast-forward
PAWS.TAP:     FIRST packet gen=7 ... openToFirst=59ms inputMs=120
PAWS.TAP:     FIRST packet gen=13 ... openToFirst=67ms inputMs=120
PAWS.PROCESSOR: warmup fingerprint corr=1.0000 input=... output=...
```

`corr=1.0000` with identical first samples proves the first audible block is
the first PCM fed after the seek, not a later part of the track. The first
packet now arrives after ~100 ms of input; the old 3-4 s skip is gone.

EQ toggle (flat bands), no engine reload:

```text
UI.TAP:       Equ chip -> true
UI.EQ:        set equ false->true ... caller=PowerampProcessingSwitches
SETTINGS.PAWS: poweramp state equ=true ...
PAWS.CONTROL: apply equ=true ...
PAWS.EQ:      0x14 accepted=true
PAWS.EQ:      0x15 accepted=true
PAWS.CONTROL: applied in 3ms
```

The next tap packet follows in <1 s and no `PAWS.SESSION: open request`
appears between the tap and the control apply.

Track change (pause/drain before the next generation), no old tail:

```text
PAWS.NATIVE:  native_pause_hard result=0
PAWS.SESSION: close gen=1 drainedBytes=0
PAWS.NATIVE:  close generation=1
... generation churn ...
PAWS.INPUT:   FIRST write gen=5 ... openToFirst=13ms
PAWS.AUDIO:   outPeak=0 outRms=0 ...          # no previous-track audio
PAWS.TAP:     FIRST packet gen=5 ... 71ms inputMs=113
```

## Distortion check

`PAWS.AUDIO` reports decoded post-DSP peak/RMS against the input block for
the same wall-clock second. With EQ bypassed and flat bands the two RMS
values track each other; a +10 dB band boost raises output RMS and can reach
the S16 ceiling, which is expected boost clipping and needs preamp/limiter,
not a wire-format bug. The earlier wire-format bugs showed up before audio:
`0x15` was rejected with `msg_id=21` and/or `0x14` used `channels=3`.
