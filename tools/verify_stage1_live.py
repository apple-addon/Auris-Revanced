#!/usr/bin/env python3
"""Stage 1 live-sink checks on the connected phone speaker.

Runs the real PrecisionAudioSink + DefaultAudioSink + AudioTrack through four
live modes, captures the exact Float32 output, and measures Extended Range
headroom, SoX flush leakage and the 10-cycle toggle click/latency envelope.

The debug app must be installed. Set ADB to the adb wrapper (default:
/tmp/opencode/adbdev).
"""
from __future__ import annotations

import json
import os
import secrets
import subprocess
import sys
import time

import numpy as np

ADB = os.environ.get("ADB", "/tmp/opencode/adbdev")
PACKAGE = os.environ.get("AURIS_PACKAGE", "com.dev.bitchord.revanced")
REMOTE = f"/sdcard/Android/data/{PACKAGE}/files/paws_selftest"
LOCAL = os.environ.get("AURIS_PROBE_DIR", "/tmp/opencode/stage1_probe")
SCENARIOS = (
    ("live_bypass", 44_100),
    ("live_48", 48_000),
    ("live_96", 96_000),
    ("live_skip", 48_000),
    ("live_extended", 44_100),
    ("toggle10", 44_100),
)


def adb(*args: str, timeout: int = 45) -> subprocess.CompletedProcess:
    return subprocess.run(
        [ADB, *args],
        text=True,
        capture_output=True,
        timeout=timeout,
    )


def pull(remote: str, local: str) -> None:
    result = adb("pull", remote, local, timeout=90)
    if result.returncode != 0:
        raise RuntimeError(f"pull {remote}: {result.stderr.strip()}")


def run_scenario(scenario: str) -> tuple[dict, np.ndarray]:
    token = f"{time.time_ns()}-{secrets.randbelow(100000)}"
    adb("shell", "rm", "-f", f"{REMOTE}/done.txt")
    adb("shell", "am", "force-stop", PACKAGE)
    adb(
        "shell", "am", "broadcast", "--include-stopped-packages",
        "-a", "com.music.bitchord.PAWS_SELFTEST", "-p", PACKAGE,
        "--es", "scenario", scenario, "--es", "token", token,
        timeout=20,
    )
    deadline = time.time() + 75
    done = ""
    while time.time() < deadline:
        time.sleep(1.0)
        result = adb("shell", "cat", f"{REMOTE}/done.txt", timeout=15)
        done = result.stdout.strip().splitlines()[0] if result.stdout.strip() else ""
        if done.startswith(f"{scenario} {token} "):
            break
    else:
        raise RuntimeError(f"{scenario}: timed out waiting for done.txt ({done!r})")

    os.makedirs(LOCAL, exist_ok=True)
    pull(f"{REMOTE}/{scenario}_sink.raw", os.path.join(LOCAL, f"{scenario}_sink.raw"))
    pull(f"{REMOTE}/{scenario}.json", os.path.join(LOCAL, f"{scenario}.json"))
    with open(os.path.join(LOCAL, f"{scenario}.json"), encoding="utf-8") as handle:
        metadata = json.load(handle)
    raw = np.fromfile(os.path.join(LOCAL, f"{scenario}_sink.raw"), dtype="<f4")
    return metadata, raw


def check(name: str, ok: bool, detail: str, rows: list[dict]) -> None:
    rows.append({"test": name, "status": "PASS" if ok else "FAIL", "detail": detail})
    print(f"{name:44s} {'PASS' if ok else 'FAIL'}  {detail}")


def main() -> int:
    rows: list[dict] = []
    failures = 0
    try:
        for scenario, expected_rate in SCENARIOS:
            metadata, raw = run_scenario(scenario)
            finite = bool(np.all(np.isfinite(raw))) if raw.size else False
            peak = float(np.max(np.abs(raw))) if raw.size else 0.0
            rate = metadata.get("outputSampleRate", 0)
            encoding = metadata.get("outputEncoding", -1)
            underruns = metadata.get("underruns", -1)
            sink_error = metadata.get("sinkError", "")
            check(
                f"{scenario} AudioTrack",
                rate == expected_rate and encoding == 4 and
                metadata.get("offload") is False and
                metadata.get("tunneling") is False and underruns == 0 and
                not sink_error,
                f"rate={rate} encoding={encoding} offload={metadata.get('offload')} "
                f"underruns={underruns} error={sink_error or 'none'}",
                rows,
            )
            if scenario in ("live_bypass", "live_48", "live_96"):
                check(
                    f"{scenario} processed output",
                    finite and peak <= 1.0 and peak > 0.01,
                    f"finite={finite} peak={peak:.4f} frames={raw.size // 2}",
                    rows,
                )
            if scenario == "live_skip":
                fs = rate
                mono = raw.reshape(-1, 2)[:, 0]
                after = mono[int(1.0 * fs):]
                leak = float(np.max(np.abs(after))) if after.size else 1.0
                check(
                    "Live SoX skip zero leak",
                    finite and leak < 1e-6,
                    f"postFlushPeak={leak:.1e} after={after.size} samples",
                    rows,
                )
            if scenario == "live_extended":
                pre = float(metadata.get("effectivePreAttenDb", 0.0))
                true_peak = float(metadata.get("limiterTruePeak", 99.0))
                check(
                    "Extended range headroom",
                    abs(pre + 45.5) < 0.1 and true_peak <= 0.978 and
                    finite and peak <= 1.0,
                    f"preAtten={pre:.1f} dB truePeak={true_peak:.4f} peak={peak:.4f}",
                    rows,
                )
            if scenario == "toggle10":
                toggles = metadata.get("toggles", [])
                transitions = metadata.get("transitionMs", [])
                mono = raw.reshape(-1, 2)[:, 0] if raw.size > 1 else raw
                steps = np.abs(np.diff(mono)) if mono.size > 1 else np.array([1.0])
                max_step = float(np.max(steps[rate // 10:])) if steps.size > rate // 10 else 1.0
                check(
                    "10-cycle toggle latency",
                    len(toggles) == 10 and len(transitions) == 10 and
                    max(transitions) < 30,
                    f"cycles={len(toggles)} max={max(transitions) if transitions else -1} ms "
                    f"marks={transitions}",
                    rows,
                )
                check(
                    "10-cycle toggle clicks",
                    finite and max_step < 0.1 and underruns == 0,
                    f"maxStep={max_step:.4f} underruns={underruns}",
                    rows,
                )
    except Exception as error:  # noqa: BLE001 - CLI surface
        print(f"device probe failed: {error}")
        return 2
    failures = sum(1 for row in rows if row["status"] != "PASS")
    print(f"\n{len(rows) - failures}/{len(rows)} PASS")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
