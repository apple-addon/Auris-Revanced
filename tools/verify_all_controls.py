#!/usr/bin/env python3
"""Device check: what the USB DAC receives under every major setting.

Needs the devDebug build installed (its AudioLab receiver), a USB DAC on the
phone, numpy and ffmpeg. Test files are quiet noise (-50 dBFS) with known
samples; the bytes the app hands the DAC are captured on the phone and
compared with the file:

  * untouched paths (Hybrid with nothing on, Bit Perfect, dither chosen,
    EQ on under Bit Perfect) must be bit-identical, at the song's own depth;
  * EQ, tone, balance, mono, width, reverb, compressor, limiter, sound
    character and software volume must really change the sound, and a 16-bit
    song they change goes out at 24 bits;
  * a 16-bit song whose EQ is switched on mid-song moves to 24 bits then and
    there, and stays exact at 24 when it is switched off again; the next song
    starts at its own depth.

The listener's queue, EQ, volume, mode and the settings it touches are saved
first and put back at the end.

Usage:
    ADB_SERVER_SOCKET=tcp:127.0.0.1:5057 python3 tools/verify_all_controls.py --serial SERIAL
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shlex
import signal
import subprocess
import sys
import tempfile
import time

import numpy as np

PACKAGE = "app.appix.music"
ACTION = "com.music.bitchord.AUDIO_LAB"
# Inside the app's own folder: HyperOS does not let an app read what adb has put into Android/data.
REMOTE_IN = f"/data/user/0/{PACKAGE}/files/lab_in"
ADB = os.environ.get("ADB", "/root/android-sdk/platform-tools/adb")


class Lab:
    def __init__(self, serial: str, mixer: bool = False):
        self.serial = serial
        self.mixer = mixer

    def adb(self, *args: str, timeout: int = 60) -> subprocess.CompletedProcess:
        return subprocess.run([ADB, "-s", self.serial, *args], timeout=timeout,
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT)

    def send(self, cmd: str, **extras) -> dict:
        """One AUDIO_LAB broadcast; the phone itself waits for the reply, so one trip over the line."""
        parts = ["am", "broadcast", "-a", ACTION, "-p", PACKAGE, "--es", "cmd", cmd]
        for k, v in extras.items():
            if isinstance(v, bool):
                parts += ["--ez", k, "true" if v else "false"]
            elif isinstance(v, int):
                parts += ["--el" if k in ("capBytes", "posMs", "bytes", "waitMs") else "--ei", k, str(v)]
            else:
                parts += ["--es", k, str(v)]
        line = " ".join(shlex.quote(p) for p in parts)
        out = self.adb("shell", f"logcat -c; {line} >/dev/null; for i in $(seq 80); do "
                       f"r=$(logcat -d -s AUDIO_LAB:I | grep -E 'AUDIO_LAB: ({cmd}|error) ' | tail -1); "
                       "[ -n \"$r\" ] && break; sleep 0.1; done; echo \"$r\"").stdout.decode(errors="replace")
        m = re.search(r"AUDIO_LAB: (\w+) (\{.*\})\s*$", out.strip())
        if not m or m.group(1) != cmd:
            raise RuntimeError(f"no reply to {cmd}: {out[-300:]}")
        return json.loads(m.group(2))

    def put(self, path: str, name: str) -> None:
        """A test file into the app's folder, unless it is there in the same size."""
        size = str(os.path.getsize(path))
        if self.adb("shell", f"run-as {PACKAGE} stat -c %s files/lab_in/{name} 2>/dev/null").stdout.decode().strip() == size:
            return
        tmp = f"/data/local/tmp/appix_{name}"
        self.adb("push", path, tmp, timeout=300)
        self.adb("shell", f"chmod 644 {tmp}; run-as {PACKAGE} sh -c 'mkdir -p files/lab_in; cat > files/lab_in/{name}' < {tmp}; rm -f {tmp}", timeout=120)

    def set(self, **settings) -> None:
        self.send("set", json=json.dumps(settings))

    def capture(self, uri: str, tag: str, cap_bytes: int, wait_s: float) -> tuple[bytes, dict]:
        if self.mixer:  # nothing exclusive to arm: listen in once the song runs
            self.send("play", uri=uri, posMs=500)
            time.sleep(1.2)
            meta = self.send("capture", tag=tag, bytes=cap_bytes, waitMs=1500)
            self.send("pause")
            return self.adb("exec-out", "run-as", PACKAGE, "cat", f"files/lab/cap_{tag}.bin", timeout=60).stdout, meta
        self.send("play", uri=uri, capBytes=cap_bytes, posMs=500)
        time.sleep(wait_s)
        meta = self.send("take", tag=tag)
        self.send("pause")
        data = self.adb("exec-out", "run-as", PACKAGE, "cat", f"files/lab/cap_{tag}.bin", timeout=60).stdout
        return data, meta


def decode(data: bytes, bits: int) -> np.ndarray:
    if bits == 16:
        x = np.frombuffer(data[: len(data) // 4 * 4], "<i2").astype(np.int64)
    elif bits == 24:
        b = np.frombuffer(data[: len(data) // 6 * 6], np.uint8).reshape(-1, 3).astype(np.int64)
        x = b[:, 0] | (b[:, 1] << 8) | (b[:, 2] << 16)
        x = np.where(x >= 1 << 23, x - (1 << 24), x)
    else:
        x = np.frombuffer(data[: len(data) // 8 * 8], "<i4").astype(np.int64)
    return x.reshape(-1, 2)


def align(src: np.ndarray, cap: np.ndarray, window: int = 64) -> int | None:
    """Offset (src index minus cap index) of an exact match, probed mid-capture.

    The middle, not the start: playback opens with a short fade-in, which is
    meant to differ from the file.
    """
    i0 = len(cap) // 2
    probe = cap[i0:i0 + window]
    if len(probe) < window or not np.any(probe):
        return None
    for j in np.flatnonzero((src[:, 0] == probe[0, 0]) & (src[:, 1] == probe[0, 1])):
        if j + window <= len(src) and np.array_equal(src[j:j + window], probe):
            return int(j) - i0
    return None


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--serial", required=True)
    ap.add_argument("--files", default=None, help="directory with the generated test files")
    ap.add_argument("--only", choices=("all", "mid"), default="all",
                    help="mid: only the mid-song EQ on/off cases and the next song")
    ap.add_argument("--mixer", action="store_true",
                    help="no USB DAC: read the sound before Android's own output (Bluetooth, speaker, cable)")
    ap.add_argument("--driver", default=None, help="with --mixer: AUDIO_TRACK, AAUDIO, HI_RES or OPENSL_ES")
    args = ap.parse_args()
    signal.signal(signal.SIGTERM, signal.default_int_handler)  # a stop still puts the settings back
    lab = Lab(args.serial, args.mixer)
    work = args.files or tempfile.mkdtemp(prefix="auris_lab_")
    files = make_files(work)
    for name in files:
        for ext in (".wav", ".flac", ".m4a"):
            path = os.path.join(work, name + ext)
            if os.path.exists(path):
                lab.put(path, name + ext)

    before = lab.send("status")
    queue = lab.send("saveQueue")
    lab.set(eqSnapshot=True)
    if args.driver:
        lab.set(outputDriver=args.driver)
    print("saved:", json.dumps({k: before.get(k) for k in
          ("engine", "playerVolume", "rs.type", "rs.dither", "adv.usbSoftwareVolumeEnabled", "eq")}), queue)

    results: list[tuple[str, bool, str]] = []

    def mid_song():
        """EQ switched on and off during one 16-bit song: 16, then 24, then still 24 and exact."""
        bits, rate, src = files["l16_44"]
        lab.set(eqFlat=True, eqEnabled=False, playerVolume=1.0, engine="UNIFIED_MASTER", **{"rs.dither": "NONE"})
        time.sleep(0.4)
        lab.send("play", uri=f"file://{REMOTE_IN}/l16_44.m4a", posMs=500)
        t0 = time.time()
        time.sleep(3)
        stages = [
            ("Mid-song: unchanged", {}, 16, "exact"),
            ("Mid-song: EQ switched on", dict(eqEnabled=True, eqBandAt=[1000, 6]), 24, "changed"),
            ("Mid-song: EQ switched off again", dict(eqFlat=True, eqEnabled=False), 24, "exact"),
        ]
        for label, settings, want, expect in stages:
            if settings:
                lab.set(**settings)
                time.sleep(3)
            tag = re.sub(r"\W", "_", label)
            meta = lab.send("capture", bytes=rate * 2 * 4, waitMs=1500, tag=tag)
            data = lab.adb("exec-out", "run-as", PACKAGE, "cat", f"files/lab/cap_{tag}.bin", timeout=60).stdout
            wire = int(meta.get("wireBits") or 0)
            if wire not in (16, 24, 32) or not data:
                results.append((label, False, f"no capture (wire={wire}) meta={meta}"))
                print(f"FAIL {label} (t={time.time() - t0:.1f}s): wire={wire} bytes={len(data)} "
                      f"captured={meta.get('capturedBytes')} alive={meta.get('streamAlive')} error={meta.get('error')}", flush=True)
                continue
            cap = decode(data, wire)
            expected = src << (wire - bits)
            off = align(expected, cap)
            detail = f"file {bits}-bit -> DAC {wire}-bit"
            if expect == "exact":
                ok = off is not None
                if ok:
                    i0 = len(cap) // 2
                    n = min(len(cap) - i0, len(expected) - (i0 + off))
                    ok = n > rate // 4 and np.array_equal(cap[i0:i0 + n], expected[i0 + off:i0 + off + n])
                    detail += f", {n} frames bit-identical" if ok else ", samples differ"
                else:
                    detail += ", not bit-identical"
            else:
                ok = off is None
                detail += ", sound changed" if ok else ", sound NOT changed"
            ok = ok and (wire == want or args.mixer)
            results.append((label, bool(ok), detail))
            print(("PASS " if ok else "FAIL ") + label + ": " + detail + f" (t={time.time() - t0:.1f}s)", flush=True)
        lab.send("pause")

    def check(case: str, uri_name: str, ext: str, expect: str, **settings):
        src_bits, rate, src = files[uri_name]
        # A pass or notch band shapes the sound even at 0 dB: start from peaks only.
        lab.set(eqBands=[[f, 0, 1.0, "PEAK"] for f in (60, 250, 1000, 4000, 12000)])
        lab.set(eqFlat=True, playerVolume=1.0, engine="UNIFIED_MASTER", **{"rs.dither": "NONE", "bp.followTrackSampleRate": False})
        if settings:
            lab.set(**settings)
        time.sleep(0.4)
        uri = f"file://{REMOTE_IN}/{uri_name}{ext}"
        data, meta = lab.capture(uri, re.sub(r"\W", "_", case), cap_bytes=rate * 2 * 4 * 2, wait_s=3.5)
        wire = int(meta.get("wireBits") or 0)
        rate_out = int(meta.get("rateHz") or 0)
        if wire not in (16, 24, 32) or not data:
            results.append((case, False, f"no capture (wire={wire}, bytes={len(data)}) meta={meta}"))
            print("FAIL " + case + ": " + results[-1][2], flush=True)
            return
        cap = decode(data, wire)
        shift = wire - src_bits
        expected = src << shift if shift >= 0 else src >> -shift
        off = align(expected, cap)
        detail = f"file {src_bits}-bit {rate} Hz -> {meta.get('output') or 'DAC'} {wire}-bit {rate_out} Hz"
        ok = True
        if expect == "exact":
            ok = (wire == src_bits or args.mixer) and rate_out == rate and off is not None
            if ok:
                # Everything from the probe to the end of the capture (or file).
                i0 = len(cap) // 2
                n = min(len(cap) - i0, len(expected) - (i0 + off))
                seg = cap[i0:i0 + n]
                ok = n > rate // 4 and np.array_equal(seg, expected[i0 + off:i0 + off + n])
                detail += f", {n} frames bit-identical" if ok else ", samples differ"
            else:
                detail += ", not bit-identical"
        else:
            changed = off is None
            if expect == "changed16to24":
                ok = changed and (wire == 24 if src_bits == 16 else wire == src_bits)
            elif expect == "changed":
                ok = changed and wire >= src_bits
            elif expect == "mono":
                ok = changed and np.max(np.abs(cap[:, 0] - cap[:, 1])) <= 2
            elif expect == "left":
                l, r = np.sqrt(np.mean(cap[:, 0] ** 2.0)), np.sqrt(np.mean(cap[:, 1] ** 2.0))
                ok = changed and l > 4 * max(r, 1e-9)
                detail += f", L/R rms {l:.0f}/{r:.0f}"
            detail += ", sound changed" if changed else ", sound NOT changed"
        results.append((case, bool(ok), detail))
        print(("PASS " if ok else "FAIL ") + case + ": " + detail, flush=True)

    try:
        if args.only == "all":
            # Lossless, untouched: the DAC gets the file's own depth, bit for bit.
            for name, ext in [("w16_44", ".wav"), ("w24_44", ".wav"), ("w24_96", ".wav"), *([] if args.mixer else [("w32_96", ".wav")]),
                              ("w16_44", ".flac"), ("w24_96", ".flac"), ("w16_44", ".m4a"), ("w24_96", ".m4a")]:
                check(f"Hybrid nothing on {name}{ext}", name, ext, "exact")
            # Android's own output carries 24 bits exactly, no more.
            for name, ext in [("w16_44", ".m4a"), ("w24_96", ".flac")] + ([] if args.mixer else [("w32_96", ".wav")]):
                check(f"Bit Perfect {name}{ext}", name, ext, "exact", engine="PURE_BIT_PERFECT")
            check("Bit Perfect ignores EQ w16_44.m4a", "w16_44", ".m4a", "exact",
                  engine="PURE_BIT_PERFECT", eqEnabled=True, eqBandAt=[1000, 6])
            check("Dither chosen, nothing on w16_44.m4a", "w16_44", ".m4a", "exact", **{"rs.dither": "TRIANGULAR"})
            # Every control that changes the sound must change it.
            for case, settings in [
                ("EQ band +6 dB", dict(eqEnabled=True, eqBandAt=[1000, 6])),
                ("EQ preamp -3 dB", dict(eqEnabled=True, eqPreamp=-3)),
                ("Tone bass", {"eq.toneEnabled": True, "eq.bassGain": 0.5}),
                ("Stereo width", {"eq.stereoWidth": 0.5}),
                ("Reverb", {"eq.rev.enabled": True, "eq.rev.mix": 0.3}),
                ("Compressor", {"eq.comp.enabled": True, "eq.comp.thresholdDb": -60}),
                ("Sound character", {"mseb.enabled": True, "mseb.value": [0, 5]}),
                ("Software volume 50%", dict(playerVolume=0.5, **{"adv.usbSoftwareVolumeEnabled": True})),
            ]:
                check(f"{case} w16_44.m4a", "w16_44", ".m4a", "changed16to24", **settings)
            check("EQ band +6 dB w24_96.flac", "w24_96", ".flac", "changed16to24", eqEnabled=True, eqBandAt=[1000, 6])
            check("Mono w16_44.wav", "w16_44", ".wav", "mono", **{"eq.monoEnabled": True})
            check("Balance full left w16_44.wav", "w16_44", ".wav", "left", **{"eq.balance": -1.0})
        mid_song()
        check("Next song after a mid-song switch starts at its own depth w16_44.wav", "w16_44", ".wav", "exact")
    finally:
        if args.driver:
            lab.set(outputDriver=before["outputDriver"])
        lab.set(eqRestore=True, engine=before["engine"], playerVolume=before["playerVolume"],
                **{"rs.dither": before["rs.dither"],
                   "adv.usbSoftwareVolumeEnabled": before["adv.usbSoftwareVolumeEnabled"]})
        print("restored queue:", lab.send("restoreQueue"))
        after = lab.send("status")
        print("after:", json.dumps({k: after.get(k) for k in
              ("engine", "playerVolume", "rs.type", "rs.dither", "adv.usbSoftwareVolumeEnabled", "eq")}))

    failed = [r for r in results if not r[1]]
    print(f"\n{len(results) - len(failed)}/{len(results)} passed")
    return 1 if failed else 0


def make_files(work: str) -> dict[str, tuple[int, int, np.ndarray]]:
    """Quiet stereo noise (-50 dBFS) with random low bits, as WAV, FLAC and ALAC."""
    rng = np.random.default_rng(1234)
    out = {}
    for name, bits, rate, secs in [("w16_44", 16, 44100, 24), ("w24_44", 24, 44100, 24), ("w24_96", 24, 96000, 24),
                                   ("w32_96", 32, 96000, 24), ("l16_44", 16, 44100, 90)]:
        full = 2 ** (bits - 1) - 1
        x = np.clip((rng.standard_normal((rate * secs, 2)) * 10 ** (-50 / 20) * full * 0.3).astype(np.int64), -full, full)
        if bits == 16:
            body = x.astype("<i2").tobytes()
        elif bits == 24:
            body = x.astype("<i4").view(np.uint8).reshape(-1, 4)[:, :3].tobytes()
        else:
            body = x.astype("<i4").tobytes()
        block = 2 * bits // 8
        import struct
        header = (b"RIFF" + struct.pack("<I", 36 + len(body)) + b"WAVEfmt " +
                  struct.pack("<IHHIIHH", 16, 1, 2, rate, rate * block, block, bits) +
                  b"data" + struct.pack("<I", len(body)))
        wav = os.path.join(work, name + ".wav")
        with open(wav, "wb") as f:
            f.write(header + body)
        if bits <= 24 and name != "w24_44":
            subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", wav, "-c:a", "flac",
                            os.path.join(work, name + ".flac")], check=True)
            subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", wav, "-c:a", "alac",
                            os.path.join(work, name + ".m4a")], check=True)
        out[name] = (bits, rate, x)
    return out


if __name__ == "__main__":
    sys.exit(main())
