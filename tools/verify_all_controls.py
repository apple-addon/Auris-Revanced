#!/usr/bin/env python3
"""End-to-end verification for the exact speaker/USB/HiBy EQ and MSEB.

Two layers:
  1. the JVM DSP suite (pure RBJ maths, all shapes, 32 bands, 44.1..192 kHz);
  2. a device run through the real PAWS graph, using the debug-only
     PawsSelfTestReceiver and the S16 tap.

Usage:
    python3 tools/verify_all_controls.py
    python3 tools/verify_all_controls.py --no-device
    ADB=/path/to/adb python3 tools/verify_all_controls.py

The device layer needs numpy. The JVM layer needs the same offline Gradle
environment this repository already uses.
"""

from __future__ import annotations

import argparse
import json
import math
import os
import shutil
import subprocess
import sys
import tempfile
import time
import uuid

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ADB = os.environ.get("ADB", "/tmp/opencode/adbdev")
PACKAGE = "com.dev.bitchord.revanced"
ACTION = "com.music.bitchord.PAWS_SELFTEST"
REMOTE_DIR = f"/sdcard/Android/data/{PACKAGE}/files/paws_selftest"
SAMPLE_RATE = 48_000


def run(cmd: list[str], timeout: int | None = None, check: bool = False) -> subprocess.CompletedProcess:
    return subprocess.run(cmd, cwd=ROOT, text=True, timeout=timeout, check=check,
                          stdout=subprocess.PIPE, stderr=subprocess.STDOUT)


def jvm_suite() -> bool:
    env = os.environ.copy()
    gradlew = os.path.join(ROOT, "gradlew")
    print("== JVM DSP suite ==")
    result = run([
        gradlew, "--offline", "--no-daemon", "--max-workers=12",
        "-Pkotlin.compiler.execution.strategy=in-process",
        ":app:testDevDebugUnitTest",
        "--tests", "com.music.bitchord.playback.reference.ExactParametricEqTest",
        "--tests", "com.music.bitchord.playback.reference.SpeakerMsebTest",
        "--tests", "com.music.bitchord.playback.reference.paws.PawsDspMessagesTest",
    ], timeout=1_800, check=False)
    print(result.stdout[-4_000:])
    return result.returncode == 0


def adb(*args: str, timeout: int = 30) -> subprocess.CompletedProcess:
    return run([ADB, *args], timeout=timeout)


def device_ready() -> bool:
    try:
        return "device" in adb("get-state", timeout=10).stdout
    except Exception:
        return False


def broadcast(scenario: str, token: str, extras: list[str]) -> None:
    args = [
        "shell", "am", "broadcast", "--include-stopped-packages",
        "-a", ACTION, "-p", PACKAGE,
        "--es", "scenario", scenario, "--es", "token", token,
    ] + extras
    try:
        adb(*args, timeout=3)
    except subprocess.TimeoutExpired:
        # am waits for goAsync; the measurement deliberately outlives it.
        pass


def wait_done(scenario: str, token: str, timeout: int = 45) -> bool:
    for _ in range(timeout):
        time.sleep(1)
        try:
            text = adb("shell", "cat", f"{REMOTE_DIR}/done.txt", timeout=10).stdout.strip()
        except Exception:
            continue
        if text.startswith(f"{scenario} {token} "):
            return True
    return False


def pull(scenario: str, destination: str) -> dict:
    for name in (f"{scenario}_in.raw", f"{scenario}_out.raw", f"{scenario}.json"):
        try:
            adb("pull", f"{REMOTE_DIR}/{name}", destination, timeout=60)
        except Exception:
            pass
    with open(os.path.join(destination, f"{scenario}.json"), encoding="utf-8") as handle:
        return json.load(handle)


def rbj_response(shape: str, frequency: float, gain_db: float, q: float) -> float:
    a = 10 ** (gain_db / 40.0)
    w0 = 2.0 * math.pi * frequency / SAMPLE_RATE
    c = math.cos(w0)
    s = math.sin(w0)
    alpha = s / (2.0 * q)
    t = 2.0 * math.sqrt(a) * alpha
    if shape == "peak":
        b = [1 + alpha * a, -2 * c, 1 - alpha * a]
        den = [1 + alpha / a, -2 * c, 1 - alpha / a]
    elif shape == "low_shelf":
        b = [a * ((a + 1) - (a - 1) * c + t), 2 * a * ((a - 1) - (a + 1) * c),
             a * ((a + 1) - (a - 1) * c - t)]
        den = [(a + 1) + (a - 1) * c + t, -2 * ((a - 1) + (a + 1) * c),
               (a + 1) + (a - 1) * c - t]
    elif shape == "high_shelf":
        b = [a * ((a + 1) + (a - 1) * c + t), -2 * a * ((a - 1) + (a + 1) * c),
             a * ((a + 1) + (a - 1) * c - t)]
        den = [(a + 1) - (a - 1) * c + t, 2 * ((a - 1) - (a + 1) * c),
               (a + 1) - (a - 1) * c - t]
    elif shape == "low_pass":
        b = [(1 - c) / 2, 1 - c, (1 - c) / 2]
        den = [1 + alpha, -2 * c, 1 - alpha]
    elif shape == "high_pass":
        b = [(1 + c) / 2, -(1 + c), (1 + c) / 2]
        den = [1 + alpha, -2 * c, 1 - alpha]
    elif shape == "notch":
        b = [1, -2 * c, 1]
        den = [1 + alpha, -2 * c, 1 - alpha]
    elif shape == "band_pass":
        b = [alpha, 0, -alpha]
        den = [1 + alpha, -2 * c, 1 - alpha]
    else:
        raise ValueError(shape)
    z = complex(math.cos(-w0), math.sin(-w0))
    response = (b[0] + b[1] * z + b[2] * z * z) / (den[0] + den[1] * z + den[2] * z * z)
    trim = 1.0 if shape in ("peak", "low_shelf", "high_shelf") else 10 ** (gain_db / 20.0)
    return 20.0 * math.log10(max(abs(response) * trim, 1e-12))


def analyze_gain(
    directory: str,
    scenario: str,
    tone_hz: float,
    app_preamp: float,
    output_encoding: str = "s16le",
) -> float:
    import numpy as np  # noqa: PLC0415

    source = np.fromfile(os.path.join(directory, f"{scenario}_in.raw"), dtype="<i2").astype(float) / 32768
    dtype = "<f4" if output_encoding == "float32le" else "<i2"
    divisor = 1.0 if output_encoding == "float32le" else 32768.0
    output = np.fromfile(os.path.join(directory, f"{scenario}_out.raw"), dtype=dtype).astype(float) / divisor
    count = min(len(source), len(output))
    source = source[:count].reshape(-1, 2)[:, 0]
    output = output[:count].reshape(-1, 2)[:, 0]
    start = int(0.6 * SAMPLE_RATE)
    end = int(2.1 * SAMPLE_RATE)
    source_rms = math.sqrt(float(np.mean(source[start:end] ** 2)))
    output_rms = math.sqrt(float(np.mean(output[start:end] ** 2)))
    total = 20.0 * math.log10(max(output_rms, 1e-12) / max(source_rms, 1e-12))
    return total - 20.0 * math.log10(max(app_preamp, 1e-12))


def device_suite() -> tuple[bool, list[dict]]:
    if not device_ready():
        print("device: not connected; skipping device layer")
        return True, []
    import numpy as np  # noqa: F401, PLC0415  (fail early with a clear message)

    cases = [
        ("flat", "poweramp_band", ["--ei", "band", "4", "--ei", "bands", "10",
                                   "--ef", "gain", "0", "--ef", "q", "1",
                                   "--es", "shape", "peak", "--ef", "freq", "1000"],
         "peak", 1000.0, 0.0, 1.0, "FLAT"),
        ("peak47", "poweramp_band", ["--ei", "band", "4", "--ei", "bands", "10",
                                     "--ef", "gain", "8", "--ef", "q", "0.3",
                                     "--es", "shape", "peak", "--ef", "freq", "47"],
         "peak", 47.0, 8.0, 0.3, "PEAK 47Hz/+8/Q0.3"),
        ("peak3210", "poweramp_band", ["--ei", "band", "4", "--ei", "bands", "10",
                                       "--ef", "gain", "-9", "--ef", "q", "10",
                                       "--es", "shape", "peak", "--ef", "freq", "3210"],
         "peak", 3210.0, -9.0, 10.0, "PEAK 3210Hz/-9/Q10"),
        ("shelf200", "poweramp_band", ["--ei", "band", "4", "--ei", "bands", "10",
                                       "--ef", "gain", "6", "--ef", "q", "0.7",
                                       "--es", "shape", "low_shelf", "--ef", "freq", "200"],
         "low_shelf", 200.0, 6.0, 0.7, "LOW SHELF 200Hz/+6"),
        ("shelf8000", "poweramp_band", ["--ei", "band", "4", "--ei", "bands", "10",
                                        "--ef", "gain", "-6", "--ef", "q", "1",
                                        "--es", "shape", "high_shelf", "--ef", "freq", "8000"],
         "high_shelf", 8000.0, -6.0, 1.0, "HIGH SHELF 8kHz/-6"),
        ("lp500", "poweramp_band", ["--ei", "band", "4", "--ei", "bands", "10",
                                    "--ef", "gain", "0", "--ef", "q", "0.707",
                                    "--es", "shape", "low_pass", "--ef", "freq", "500"],
         "low_pass", 500.0, 0.0, 0.707, "LOW PASS 500Hz"),
        ("hp5000", "poweramp_band", ["--ei", "band", "4", "--ei", "bands", "10",
                                     "--ef", "gain", "0", "--ef", "q", "0.707",
                                     "--es", "shape", "high_pass", "--ef", "freq", "5000"],
         "high_pass", 5000.0, 0.0, 0.707, "HIGH PASS 5kHz"),
        ("notch1k", "poweramp_band", ["--ei", "band", "4", "--ei", "bands", "10",
                                      "--ef", "gain", "0", "--ef", "q", "4",
                                      "--es", "shape", "notch", "--ef", "freq", "1000"],
         "notch", 1000.0, 0.0, 4.0, "NOTCH 1kHz/Q4"),
        ("bp2k", "poweramp_band", ["--ei", "band", "4", "--ei", "bands", "10",
                                   "--ef", "gain", "0", "--ef", "q", "2",
                                   "--es", "shape", "band_pass", "--ef", "freq", "2000"],
         "band_pass", 2000.0, 0.0, 2.0, "BAND PASS 2kHz/Q2"),
        ("bands32", "poweramp_band", ["--ei", "band", "20", "--ei", "bands", "32",
                                      "--ef", "gain", "6", "--ef", "q", "1",
                                      "--es", "shape", "peak", "--ef", "freq", "1000"],
         "peak", 1000.0, 6.0, 1.0, "32-BAND, band 21 +6"),
    ]
    for count in (5, 8, 12, 15, 16, 24, 31, 64):
        cases.append((
            f"count{count}",
            "poweramp_band",
            ["--ei", "band", str(count // 2), "--ei", "bands", str(count),
             "--ef", "gain", "6", "--ef", "q", "1",
             "--es", "shape", "peak", "--ef", "freq", "1000"],
            "peak", 1000.0, 6.0, 1.0, f"{count}-BAND, band {count // 2 + 1} +6",
        ))

    rows: list[dict] = []
    failures = 0
    for name, scenario, extras, shape, tone, gain, q, label in cases:
        token = f"{int(time.time() * 1000)}-{uuid.uuid4().hex[:8]}"
        adb("shell", "rm", "-f", f"{REMOTE_DIR}/done.txt")
        adb("shell", "am", "force-stop", PACKAGE)
        broadcast(scenario, token, ["--ez", "direct", "true", *extras])
        if not wait_done(scenario, token):
            # The first broadcast can race a still-dying process after
            # force-stop on a slow device; retry once with the same token.
            adb("shell", "am", "force-stop", PACKAGE)
            broadcast(scenario, token, ["--ez", "direct", "true", *extras])
        if not wait_done(scenario, token):
            rows.append({"control": label, "status": "FAIL", "detail": "device timeout"})
            failures += 1
            continue
        directory = tempfile.mkdtemp(prefix="auris_eq_")
        try:
            meta = pull(scenario, directory)
            measured = analyze_gain(
                directory, scenario, tone, meta["appPreamp"], meta.get("outputEncoding", "s16le")
            )
            expected = rbj_response(shape, tone, gain, q)
            if shape == "notch":
                pass_ok = measured < -50.0
            else:
                pass_ok = abs(measured - expected) <= 0.12
            rows.append({
                "control": label,
                "shape": shape,
                "toneHz": tone,
                "requestedGainDb": gain,
                "q": q,
                "measuredDb": round(measured, 3),
                "expectedDb": round(expected, 3),
                "status": "PASS" if pass_ok else "FAIL",
            })
            failures += 0 if pass_ok else 1
            print(f"{label:26s} measured={measured:+8.3f} expected={expected:+8.3f} "
                  f"{'PASS' if pass_ok else 'FAIL'}")
        finally:
            shutil.rmtree(directory, ignore_errors=True)

    # MSEB: each axis must move its own region, not the whole spectrum.
    mseb_cases = [
        ("MSEB temperature", 0, 100.0, +4.0),
        ("MSEB bass extension", 1, 42.0, +4.0),
        ("MSEB bass texture", 2, 96.0, +3.5),
        ("MSEB thickness", 3, 240.0, +3.0),
        ("MSEB voice", 4, 1100.0, +3.0),
        ("MSEB female overtones", 5, 3000.0, +3.0),
        ("MSEB sibilance LF", 6, 5600.0, +2.5),
        ("MSEB sibilance HF", 7, 8600.0, +2.5),
        ("MSEB air", 9, 16000.0, +4.0),
    ]
    for label, index, tone, minimum in mseb_cases:
        token = f"{int(time.time() * 1000)}-{uuid.uuid4().hex[:8]}"
        adb("shell", "rm", "-f", f"{REMOTE_DIR}/done.txt")
        adb("shell", "am", "force-stop", PACKAGE)
        extras = [
            "--ei", "index", str(index), "--ei", "value", "100",
            "--ef", "freq", str(tone),
        ]
        broadcast("mseb_slider", token, ["--ez", "direct", "true", *extras])
        if not wait_done("mseb_slider", token):
            adb("shell", "am", "force-stop", PACKAGE)
            broadcast("mseb_slider", token, ["--ez", "direct", "true", *extras])
        if not wait_done("mseb_slider", token):
            rows.append({"control": label, "status": "FAIL", "detail": "device timeout"})
            failures += 1
            continue
        directory = tempfile.mkdtemp(prefix="auris_mseb_")
        try:
            meta = pull("mseb_slider", directory)
            measured = analyze_gain(
                directory, "mseb_slider", tone, meta["appPreamp"], meta.get("outputEncoding", "s16le")
            )
            pass_ok = measured >= minimum
            rows.append({
                "control": label,
                "axis": index,
                "toneHz": tone,
                "measuredDb": round(measured, 3),
                "minimumDb": minimum,
                "status": "PASS" if pass_ok else "FAIL",
            })
            failures += 0 if pass_ok else 1
            print(f"{label:26s} measured={measured:+8.3f} min={minimum:+5.1f} "
                  f"{'PASS' if pass_ok else 'FAIL'}")
        finally:
            shutil.rmtree(directory, ignore_errors=True)

    return failures == 0, rows


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--no-device", action="store_true")
    parser.add_argument("--no-jvm", action="store_true")
    parser.add_argument("--report", default=os.path.join(ROOT, "tools", "verify_all_controls_report.json"))
    args = parser.parse_args()

    ok_jvm = True
    if not args.no_jvm:
        ok_jvm = jvm_suite()
        print("JVM:", "PASS" if ok_jvm else "FAIL")

    ok_device = True
    rows = []
    if not args.no_device:
        try:
            ok_device, rows = device_suite()
        except Exception as error:  # numpy missing, adb missing, etc.
            print(f"device layer unavailable: {error}")
            ok_device = False

    with open(args.report, "w", encoding="utf-8") as handle:
        json.dump({"jvm": ok_jvm, "device": ok_device, "rows": rows}, handle, indent=2)
    print(f"report: {args.report}")
    return 0 if ok_jvm and ok_device else 1


if __name__ == "__main__":
    sys.exit(main())
