#!/usr/bin/env python3
"""Host-native verification for the exact libaurisdsp C++ sources.

The CLI is built from the same aurisdsp_core.cpp used by libaurisdsp.so.
Set AURISDSP_CLI to the host binary, or point AURISDSP_HOST_BUILD at its build dir.
"""
from __future__ import annotations

import json
import math
import os
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CLI = os.environ.get(
    "AURISDSP_CLI",
    "/tmp/opencode/aurisdsp_host/build/aurisdsp_cli",
)

def run(*args: str) -> dict:
    result = subprocess.run([CLI, *args], text=True, capture_output=True, timeout=120)
    if result.returncode != 0:
        raise RuntimeError(f"{args}: {result.stderr.strip()}")
    return json.loads(result.stdout)

def check(name: str, ok: bool, detail: str, rows: list[dict]) -> None:
    rows.append({"test": name, "status": "PASS" if ok else "FAIL", "detail": detail})
    print(f"{name:44s} {'PASS' if ok else 'FAIL'}  {detail}")

def main() -> int:
    rows: list[dict] = []
    if not os.path.isfile(CLI):
        print(f"missing host CLI: {CLI}\nBuild tools/aurisdsp_cli.cpp against app/src/main/cpp/aurisdsp/aurisdsp_core.cpp")
        return 2

    flat = run("flat", "48000")
    check("Flat float identity", abs(flat["residualDb"]) < 1e-6, f"residual={flat['residualDb']:.9f} dB", rows)

    shapes = {0: "peak", 1: "low_shelf", 2: "high_shelf", 3: "low_pass", 4: "high_pass", 5: "band_pass", 6: "notch"}
    for shape, label in shapes.items():
        result = run("peak", "48000", "1000", "0", "0.707", str(shape))
        if shape == 6:
            ok = result["gainDb"] < -110
        elif shape in (3, 4):
            ok = abs(result["gainDb"] + 3.0103) < 0.08
        elif shape == 5:
            ok = abs(result["gainDb"]) < 0.05
        else:
            ok = abs(result["gainDb"]) < 0.05
        check(f"Filter shape {label}", ok, f"gain={result['gainDb']:.4f} dB", rows)

    for rate in (44100, 48000, 96000, 192000):
        result = run("peak", str(rate), "1000", "6", "1", "0")
        check(f"Peak 1 kHz @ {rate} Hz", abs(result["gainDb"] - 6.0) < 0.02,
              f"gain={result['gainDb']:.4f} dB", rows)

    reverb_small = run("reverb", "48000", "0.1")
    reverb_large = run("reverb", "48000", "0.99")
    ratio = reverb_large["lastAbove40DbSeconds"] / max(reverb_small["lastAbove40DbSeconds"], 1e-9)
    check("Reverb Size 0.1 vs 0.99", ratio > 5.0,
          f"decay {reverb_small['lastAbove40DbSeconds']:.3f}s -> {reverb_large['lastAbove40DbSeconds']:.3f}s", rows)

    comp_off = run("compressor", "48000", "0")
    comp_on = run("compressor", "48000", "1")
    reduction = 20 * math.log10(comp_off["rms"] / max(comp_on["rms"], 1e-12))
    check("Compressor gain reduction", 8.0 < reduction < 20.0, f"{reduction:.2f} dB", rows)

    lim_off = run("limiter", "48000", "0")
    lim_on = run("limiter", "48000", "1")
    check("Limiter peak", lim_off["peak"] > 3.5 and lim_on["peak"] <= 1.001,
          f"{lim_off['peak']:.3f} -> {lim_on['peak']:.3f}", rows)
    check("True-peak ceiling", lim_on.get("truePeak", 99.0) <= 0.978,
          f"truePeak={lim_on.get('truePeak', 99):.4f}", rows)

    stress = run("stress", "48000")
    check("100 dB 60 s stress", stress["finite"] == 1 and stress["truePeak"] <= 1.0,
          f"finite={stress['finite']:.0f} truePeak={stress['truePeak']:.3f}", rows)

    same = run("resample", "48000", "48000")
    up = run("resample", "44100", "48000")
    check("SoX 48->48 exact frames", same["outFrames"] == 48000, f"frames={same['outFrames']}", rows)
    check("SoX 44.1->48", up["outFrames"] >= 47990, f"frames={up['outFrames']}", rows)

    dither_off = run("dither", "48000", "0")
    dither_on = run("dither", "48000", "2")
    check("Dither 16-bit", dither_on["rmsLsb"] > 0.0, f"rms={dither_on['rmsLsb']:.3f} LSB", rows)

    zipper = run("zipper", "48000")
    check("Zipper sweep stable", zipper["peak"] < 1.0, f"peak={zipper['peak']:.3f}", rows)

    failures = sum(1 for row in rows if row["status"] != "PASS")
    print(f"\n{len(rows) - failures}/{len(rows)} PASS")
    print("NOTE: SoX stopband FFT, dither spectral shape and full 7-knob x 4-rate reverb matrix are still outside this CLI.")
    return 1 if failures else 0

if __name__ == "__main__":
    sys.exit(main())
