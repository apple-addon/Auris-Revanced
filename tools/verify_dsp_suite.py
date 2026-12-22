#!/usr/bin/env python3
"""Host-native verification for the exact libaurisdsp C++ sources.

The CLI is built from the same aurisdsp_core.cpp used by libaurisdsp.so.
Set AURISDSP_CLI to the host binary, or point AURISDSP_HOST_BUILD at its build dir.
"""
from __future__ import annotations

import json
import math
import os
import shutil
import subprocess
import sys
import tempfile

import numpy as np

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CLI = os.environ.get(
    "AURISDSP_CLI",
    "/tmp/opencode/aurisdsp_host/build/aurisdsp_cli",
)
SCRATCH = tempfile.mkdtemp(prefix="aurisdsp_verify_", dir="/tmp/opencode")


def run(*args: str) -> dict:
    result = subprocess.run([CLI, *args], text=True, capture_output=True, timeout=180)
    if result.returncode != 0:
        raise RuntimeError(f"{args}: {result.stderr.strip()}")
    return json.loads(result.stdout)


def check(name: str, ok: bool, detail: str, rows: list[dict]) -> None:
    rows.append({"test": name, "status": "PASS" if ok else "FAIL", "detail": detail})
    print(f"{name:44s} {'PASS' if ok else 'FAIL'}  {detail}")


def read_raw(name: str, dtype: str, channels: int = 2) -> np.ndarray:
    path = os.path.join(SCRATCH, name)
    data = np.fromfile(path, dtype=dtype)
    return data.reshape(-1, channels)


def read_json(path: str) -> float:
    with open(path, "rb") as handle:
        return float(np.frombuffer(handle.read(8), dtype="<f8")[0])


def spectrum(samples: np.ndarray, fs: int):
    window = np.blackman(len(samples))
    bins = np.fft.rfft(samples * window)
    freqs = np.fft.rfftfreq(len(samples), 1.0 / fs)
    db = 20.0 * np.log10(np.abs(bins) / np.sum(window) * 2.0 + 1e-30)
    return freqs, db


def band_power(samples: np.ndarray, fs: int, low: float, high: float) -> float:
    freqs, db = spectrum(samples, fs)
    mask = (freqs >= low) & (freqs <= high)
    return float(np.mean(10.0 ** (db[mask] / 10.0)))


def tail_centroid(samples: np.ndarray, fs: int) -> float:
    start = fs // 10
    if samples.ndim > 1:
        samples = samples[:, 0]
    segment = samples[start:start + fs]
    freqs, db = spectrum(segment, fs)
    power = 10.0 ** (db / 10.0)
    return float(np.sum(freqs * power) / max(np.sum(power), 1e-30))


def tail_correlation(samples: np.ndarray, fs: int) -> float:
    start = fs // 10
    segment = samples[start:start + fs]
    left = segment[:, 0] - segment[:, 0].mean()
    right = segment[:, 1] - segment[:, 1].mean()
    return float(np.corrcoef(left, right)[0, 1])


def onset_ms(samples: np.ndarray, fs: int) -> float:
    mono = np.abs(samples[:, 0])
    threshold = mono.max() * 0.01
    indexes = np.flatnonzero(mono > threshold)
    return float(indexes[0] / fs * 1000.0) if len(indexes) else 0.0


def reverb_raw(
    rate: int,
    name: str,
    *,
    size: float = 0.5,
    damp: float = 0.2,
    tone: float = 0.8,
    gain: float = 0.5,
    predelay: float = 0.0,
    stereo: float = 0.0,
    wet: float = 1.0,
) -> tuple[dict, np.ndarray]:
    path = os.path.join(SCRATCH, name)
    result = run(
        "reverb", str(rate), f"{size:g}", f"{damp:g}", f"{tone:g}",
        f"{gain:g}", f"{predelay:g}", f"{stereo:g}", f"{wet:g}", path,
    )
    return result, read_raw(name, "<f8")


def test_sox(rows: list[dict]) -> None:
    raw = os.path.join(SCRATCH, "sox_44_48.raw")
    flush = os.path.join(SCRATCH, "sox_44_48_flush.bin")
    result = run("sox", "44100", "48000", "970", "0", raw, flush)
    up = read_raw("sox_44_48.raw", "<f4")
    fs = 48000
    segment = up[fs // 2:fs // 2 + fs * 2, 0]
    freqs, db = spectrum(segment, fs)
    carrier = float(db[np.argmin(np.abs(freqs - 19000.0))])
    stopband = float(db[(freqs >= 20000.0) & (freqs <= 23900.0)].max())
    rejection = carrier - stopband
    check(
        "SoX VHQ 44.1->48 stopband",
        result["outFrames"] >= 143990 and rejection >= 120.0,
        f"rejection={rejection:.1f} dB, frames={result['outFrames']:.0f}",
        rows,
    )
    check(
        "SoX flush tail",
        result["postFlushPeak"] == 0.0 and read_json(flush) == 0.0,
        f"postFlushPeak={result['postFlushPeak']:.1e}",
        rows,
    )

    same_raw = os.path.join(SCRATCH, "sox_48_48.raw")
    same_flush = os.path.join(SCRATCH, "sox_48_48_flush.bin")
    same = run("sox", "48000", "48000", "970", "0", same_raw, same_flush)
    exact = read_raw("sox_48_48.raw", "<f4")
    source = 10 ** (-3.0 / 20.0) * np.sin(
        2.0 * np.pi * 19000.0 * np.arange(48000 * 3) / 48000.0
    )
    source = np.repeat(source.astype(np.float32), 2).reshape(-1, 2)
    residual = float(np.max(np.abs(exact - source))) if exact.shape == source.shape else 1.0
    check(
        "SoX 48->48 zero LSB residual",
        residual == 0.0,
        f"maxResidual={residual:.1e}, frames={same['outFrames']:.0f}",
        rows,
    )


def test_dither(rows: list[dict]) -> None:
    paths = {}
    for mode, label in ((0, "none"), (1, "tpdf"), (2, "shaped")):
        paths[mode] = os.path.join(SCRATCH, f"dither_{label}.raw")
        run("quantize", "48000", str(mode), paths[mode])
    fs = 48000
    signals = {}
    for mode, path in paths.items():
        data = np.fromfile(path, dtype="<i2").astype(float) / 32768.0
        signals[mode] = data.reshape(-1, 2)[:, 0][fs // 2:fs // 2 + fs * 2]

    def analysis(signal: np.ndarray) -> tuple[float, float, float]:
        freqs, db = spectrum(signal, fs)
        outside = db[(np.abs(freqs - 1000.0) > 20.0) & (freqs < 20000.0)]
        low = float(np.mean(10.0 ** (db[(freqs > 1200.0) & (freqs < 5000.0)] / 10.0)))
        high = float(np.mean(10.0 ** (db[freqs > 14000.0] / 10.0)))
        return float(outside.max()), 10.0 * math.log10(low), 10.0 * math.log10(high)

    none_peak, none_low, _ = analysis(signals[0])
    tpdf_peak, tpdf_low, tpdf_high = analysis(signals[1])
    shaped_peak, shaped_low, shaped_high = analysis(signals[2])
    low_drop = tpdf_low - shaped_low
    high_gain = shaped_high - tpdf_high
    check(
        "Dither TPDF removes harmonics",
        tpdf_peak <= none_peak - 10.0,
        f"none={none_peak:.1f} dBFS, tpdf={tpdf_peak:.1f} dBFS",
        rows,
    )
    check(
        "Dither shaped 1-5 kHz floor",
        low_drop >= 8.0,
        f"TPDF {tpdf_low:.1f} dB -> shaped {shaped_low:.1f} dB ({low_drop:.1f} dB)",
        rows,
    )
    check(
        "Dither shaped 14 kHz+ shift",
        high_gain >= 6.0,
        f"TPDF {tpdf_high:.1f} dB -> shaped {shaped_high:.1f} dB (+{high_gain:.1f} dB)",
        rows,
    )
    float_result = run("floatbits", "48000", os.path.join(SCRATCH, "floatbits.raw"))
    check(
        "Float32 path zero dither",
        float_result["residual"] == 0.0,
        f"maxResidual={float_result['residual']:.1e}",
        rows,
    )


def test_reverb_matrix(rows: list[dict]) -> None:
    rates = (44100, 48000, 96000, 192000)
    rt60s = []
    for rate in rates:
        result, _ = reverb_raw(rate, f"rt60_base_{rate}", size=0.5)
        rt60s.append(result["rt60"])
    mean = sum(rt60s) / len(rt60s)
    worst = max(abs(value - mean) / mean for value in rt60s)
    table = ", ".join(f"{rate / 1000:g}k={value:.3f}s" for rate, value in zip(rates, rt60s))
    check(
        "Reverb RT60 7x4 matrix",
        worst <= 0.05,
        f"{table} (worst {worst * 100:.1f}%)",
        rows,
    )

    for rate in rates:
        size_small, _ = reverb_raw(rate, f"size_small_{rate}", size=0.1)
        size_large, _ = reverb_raw(rate, f"size_large_{rate}", size=0.5)
        check(
            f"Reverb Size @ {rate}",
            size_large["rt60"] > size_small["rt60"] * 1.5,
            f"{size_small['rt60']:.3f}s -> {size_large['rt60']:.3f}s",
            rows,
        )

        damp_low, damp_low_raw = reverb_raw(rate, f"damp_low_{rate}", damp=0.0)
        damp_high, damp_high_raw = reverb_raw(rate, f"damp_high_{rate}", damp=0.6)
        def hf_lf(data):
            tail = data[int(rate * 0.4):int(rate * 0.9), 0]
            return 10.0 * math.log10(
                band_power(tail, rate, 2000.0, 10000.0) /
                band_power(tail, rate, 100.0, 500.0)
            )
        hf_low = hf_lf(damp_low_raw)
        hf_high = hf_lf(damp_high_raw)
        check(
            f"Reverb Damp @ {rate}",
            hf_high < hf_low - 3.0,
            f"HF/LF {hf_low:.1f} dB -> {hf_high:.1f} dB",
            rows,
        )

        _, tone_dark = reverb_raw(rate, f"tone_dark_{rate}", tone=0.1)
        _, tone_bright = reverb_raw(rate, f"tone_bright_{rate}", tone=0.9)
        dark = tail_centroid(tone_dark, rate)
        bright = tail_centroid(tone_bright, rate)
        check(
            f"Reverb Tone @ {rate}",
            abs(bright - dark) / max(dark, 1.0) > 0.2,
            f"centroid {dark:.0f} Hz -> {bright:.0f} Hz",
            rows,
        )

        _, stereo_zero = reverb_raw(rate, f"stereo_zero_{rate}", stereo=0.0)
        _, stereo_wide = reverb_raw(rate, f"stereo_wide_{rate}", stereo=1.0)
        corr_zero = tail_correlation(stereo_zero, rate)
        corr_wide = tail_correlation(stereo_wide, rate)
        check(
            f"Reverb Stereo @ {rate}",
            corr_zero > 0.99 and corr_wide < 0.9,
            f"correlation {corr_zero:.3f} -> {corr_wide:.3f}",
            rows,
        )

        _, gain_low = reverb_raw(rate, f"gain_low_{rate}", gain=0.2)
        _, gain_high = reverb_raw(rate, f"gain_high_{rate}", gain=0.8)
        tail_low = 20.0 * math.log10(np.sqrt(np.mean(gain_low[rate // 10:, 0] ** 2)))
        tail_high = 20.0 * math.log10(np.sqrt(np.mean(gain_high[rate // 10:, 0] ** 2)))
        check(
            f"Reverb Gain @ {rate}",
            tail_high > tail_low + 4.0,
            f"tail {tail_low:.1f} dB -> {tail_high:.1f} dB",
            rows,
        )

        _, wet_zero = reverb_raw(rate, f"wet_zero_{rate}", wet=0.0)
        check(
            f"Reverb Wet=0 @ {rate}",
            float(np.max(np.abs(wet_zero[rate // 10:]))) < 1e-9,
            f"tailPeak={float(np.max(np.abs(wet_zero[rate // 10:]))):.1e}",
            rows,
        )

        _, dry_zero = reverb_raw(rate, f"dry_zero_{rate}", wet=1.0)
        check(
            f"Reverb Dry=0 @ {rate}",
            abs(float(dry_zero[0, 0])) < 1e-6,
            f"firstSample={abs(float(dry_zero[0, 0])):.1e}",
            rows,
        )

        _, predelay_zero = reverb_raw(rate, f"predelay_zero_{rate}", predelay=0.0, stereo=1.0)
        _, predelay_half = reverb_raw(rate, f"predelay_half_{rate}", predelay=1.0, stereo=1.0)
        onset_zero = onset_ms(predelay_zero, rate)
        onset_half = onset_ms(predelay_half, rate)
        check(
            f"Reverb PreDelay @ {rate}",
            onset_half > onset_zero + 20.0,
            f"onset {onset_zero:.1f} ms -> {onset_half:.1f} ms",
            rows,
        )


def test_zipper(rows: list[dict]) -> None:
    path = os.path.join(SCRATCH, "zipper.raw")
    result = run("zipper", "48000", path)
    data = read_raw("zipper.raw", "<f8")[:, 0]
    fs = 48000
    segment = data[fs // 2:fs // 2 + fs * 2]
    freqs, db = spectrum(segment, fs)
    mask = (freqs > 30.0) & (freqs < 20000.0) & (np.abs(freqs - 1000.0) > 50.0)
    sideband = float(db[mask].max())
    check(
        "Zipper sidebands",
        sideband < -80.0 and np.all(np.isfinite(data)),
        f"sideband={sideband:.1f} dBFS, peak={result['peak']:.3f}",
        rows,
    )


def main() -> int:
    rows: list[dict] = []
    if not os.path.isfile(CLI):
        print(
            f"missing host CLI: {CLI}\n"
            "Build tools/aurisdsp_cli.cpp against app/src/main/cpp/aurisdsp/aurisdsp_core.cpp"
        )
        return 2

    try:
        flat = run("flat", "48000")
        check("Flat float identity", abs(flat["residualDb"]) < 1e-6,
              f"residual={flat['residualDb']:.9f} dB", rows)

        shapes = {0: "peak", 1: "low_shelf", 2: "high_shelf", 3: "low_pass",
                  4: "high_pass", 5: "band_pass", 6: "notch"}
        for shape, label in shapes.items():
            result = run("peak", "48000", "1000", "0", "0.707", str(shape))
            if shape == 6:
                ok = result["gainDb"] < -110
            elif shape in (3, 4):
                ok = abs(result["gainDb"] + 3.0103) < 0.08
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
              f"decay {reverb_small['lastAbove40DbSeconds']:.3f}s -> "
              f"{reverb_large['lastAbove40DbSeconds']:.3f}s", rows)

        comp_off = run("compressor", "48000", "0")
        comp_on = run("compressor", "48000", "1")
        reduction = 20 * math.log10(comp_off["rms"] / max(comp_on["rms"], 1e-12))
        check("Compressor gain reduction", 8.0 < reduction < 20.0,
              f"{reduction:.2f} dB", rows)

        lim_off = run("limiter", "48000", "0")
        lim_on = run("limiter", "48000", "1")
        check("Limiter peak", lim_off["peak"] > 3.5 and lim_on["peak"] <= 1.001,
              f"{lim_off['peak']:.3f} -> {lim_on['peak']:.3f}", rows)
        check("True-peak ceiling", lim_on.get("truePeak", 99.0) <= 0.978,
              f"truePeak={lim_on.get('truePeak', 99):.4f}", rows)

        startup = run("startup", "48000")
        check(
            "Startup headroom before first sample",
            startup["firstPeak"] <= 1.0,
            f"first128Peak={startup['firstPeak']:.3f}",
            rows,
        )

        stress = run("stress", "48000")
        check("100 dB 60 s stress", stress["finite"] == 1 and stress["truePeak"] <= 1.0,
              f"finite={stress['finite']:.0f} truePeak={stress['truePeak']:.3f}", rows)

        test_sox(rows)
        test_dither(rows)
        test_reverb_matrix(rows)
        test_zipper(rows)
    finally:
        shutil.rmtree(SCRATCH, ignore_errors=True)

    failures = sum(1 for row in rows if row["status"] != "PASS")
    print(f"\n{len(rows) - failures}/{len(rows)} PASS")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
